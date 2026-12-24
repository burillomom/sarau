use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use base64::engine::general_purpose::STANDARD as BASE64_STANDARD;
use base64::Engine as _;
use rand::distributions::Alphanumeric;
use rand::Rng;
use reqwest::Client;
use sarau_core::{DownloadJob, DownloadJobStatus, DownloadsState, OpenSubsonicClient};
use serde::{Deserialize, Serialize};
use tracing::{debug, info, warn};

use crate::artist_meta::{fetch_expected_track_count, normalize_album_title};
use crate::coordinator::now_ms;
use crate::store::{fold_search_text, SessionStore};

const NO_START_TIMEOUT: Duration = Duration::from_secs(40);
const STALL_TIMEOUT: Duration = Duration::from_secs(55);
const NAVIDROME_WAIT_TIMEOUT: Duration = Duration::from_secs(600);
const MAX_CANDIDATES: usize = 12;

#[derive(Debug, Clone)]
pub struct SlskdConfig {
    pub base_url: String,
    pub api_key: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct DownloadRequest {
    pub artist: String,
    pub album: String,
    #[serde(default)]
    pub year: Option<u32>,
    #[serde(default)]
    pub mbid: Option<String>,
    #[serde(default)]
    pub cover_url: Option<String>,
}

struct JobControl {
    cancel: Arc<AtomicBool>,
    skip_source: Arc<AtomicBool>,
}

struct ManagedJob {
    job: DownloadJob,
    control: JobControl,
}

#[derive(Clone)]
pub struct SlskdManager {
    config: Option<SlskdConfig>,
    http: Client,
    store: SessionStore,
    subsonic: OpenSubsonicClient,
    jobs: Arc<Mutex<HashMap<String, ManagedJob>>>,
}

impl SlskdManager {
    pub fn new(
        url: Option<String>,
        api_key: Option<String>,
        store: SessionStore,
        subsonic: OpenSubsonicClient,
    ) -> Self {
        let config = match (url, api_key) {
            (Some(u), Some(k)) if !u.trim().is_empty() && !k.trim().is_empty() => {
                info!(slskd_url = %u, "slskd auto-downloader enabled");
                Some(SlskdConfig {
                    base_url: u.trim().trim_end_matches('/').to_owned(),
                    api_key: k.trim().to_owned(),
                })
            }
            _ => None,
        };

        let http = Client::builder()
            .timeout(Duration::from_secs(15))
            .build()
            .expect("failed to build slskd http client");

        let mut initial = HashMap::new();
        let now = now_ms();
        for mut job in store.load_download_jobs() {
            if job.status == DownloadJobStatus::Searching
                || job.status == DownloadJobStatus::Downloading
            {
                job.status = DownloadJobStatus::Failed;
                job.status_detail = "Interrompido ao reiniciar o Hub".into();
                job.error = Some("Hub reiniciado durante o download".into());
                job.updated_at_ms = now;
                store.save_download_job(&job);
            }
            initial.insert(
                job.id.clone(),
                ManagedJob {
                    job,
                    control: JobControl {
                        cancel: Arc::new(AtomicBool::new(false)),
                        skip_source: Arc::new(AtomicBool::new(false)),
                    },
                },
            );
        }

        Self {
            config,
            http,
            store,
            subsonic,
            jobs: Arc::new(Mutex::new(initial)),
        }
    }

    pub fn is_enabled(&self) -> bool {
        self.config.is_some()
    }

    /// Re-attaches Navidrome polling watchers for jobs that persisted in `Processing`
    /// across a Hub restart, so they don't remain stuck indefinitely.
    pub fn resume_processing_jobs(self: &Arc<Self>) {
        if tokio::runtime::Handle::try_current().is_err() {
            return;
        }
        let pending: Vec<(String, DownloadJob, Arc<AtomicBool>)> = {
            let guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
            guard
                .iter()
                .filter(|(_, m)| m.job.status == DownloadJobStatus::Processing)
                .map(|(id, m)| (id.clone(), m.job.clone(), m.control.cancel.clone()))
                .collect()
        };
        for (id, job, cancel) in pending {
            let mgr = Arc::clone(self);
            let downloaded_tracks = job.completed_tracks.max(job.total_tracks).max(1);
            info!(
                job_id = %id,
                artist = %job.artist,
                album = %job.album,
                "resuming processing download watcher after restart"
            );
            tokio::spawn(async move {
                mgr.wait_for_navidrome(id, job, downloaded_tracks, cancel)
                    .await;
            });
        }
    }

    pub fn state(&self) -> DownloadsState {
        let guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
        let mut list: Vec<DownloadJob> = guard.values().map(|m| m.job.clone()).collect();
        list.sort_by_key(|a| std::cmp::Reverse(a.created_at_ms));
        let active_count = list.iter().filter(|j| j.status.is_active()).count();
        DownloadsState {
            enabled: self.config.is_some(),
            active_count,
            jobs: list,
        }
    }

    pub fn enqueue(self: &Arc<Self>, req: DownloadRequest) -> Result<DownloadJob, String> {
        if self.config.is_none() {
            return Err("slskd não configurado neste Hub".into());
        }
        let artist = req.artist.trim().to_owned();
        let album = req.album.trim().to_owned();
        if artist.is_empty() || album.is_empty() {
            return Err("artist e album são obrigatórios".into());
        }

        let norm_artist = normalize_album_title(&artist);
        let norm_album = normalize_album_title(&album);

        let (job, control) = {
            let mut guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
            if let Some(existing) = guard.values().find(|m| {
                m.job.status.is_active()
                    && normalize_album_title(&m.job.artist) == norm_artist
                    && normalize_album_title(&m.job.album) == norm_album
            }) {
                return Ok(existing.job.clone());
            }

            let now = now_ms();
            let id: String = rand::thread_rng()
                .sample_iter(&Alphanumeric)
                .take(12)
                .map(char::from)
                .collect();
            let job = DownloadJob {
                id: id.clone(),
                artist,
                album,
                year: req.year,
                mbid: req.mbid.filter(|s| !s.trim().is_empty()),
                cover_url: req.cover_url.filter(|s| !s.trim().is_empty()),
                status: DownloadJobStatus::Searching,
                status_detail: "Procurando FLAC 16/44 no Soulseek...".into(),
                quality_label: None,
                current_peer: None,
                attempt: 0,
                total_candidates: 0,
                completed_tracks: 0,
                total_tracks: 0,
                percent: 0,
                navidrome_album_id: None,
                error: None,
                created_at_ms: now,
                updated_at_ms: now,
            };
            let cancel = Arc::new(AtomicBool::new(false));
            let skip_source = Arc::new(AtomicBool::new(false));
            guard.insert(
                id,
                ManagedJob {
                    job: job.clone(),
                    control: JobControl {
                        cancel: cancel.clone(),
                        skip_source: skip_source.clone(),
                    },
                },
            );
            self.store.save_download_job(&job);
            (job, (cancel, skip_source))
        };

        let mgr = self.clone();
        let job_id = job.id.clone();
        tokio::spawn(async move {
            mgr.run_job(job_id, control.0, control.1).await;
        });

        Ok(job)
    }

    pub fn skip_source(&self, id: &str) -> Result<DownloadJob, String> {
        let mut guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
        let entry = guard
            .get_mut(id)
            .ok_or_else(|| "Download não encontrado".to_owned())?;
        if entry.job.status != DownloadJobStatus::Downloading {
            return Err("Este download não está ativo para troca de fonte".into());
        }
        entry.control.skip_source.store(true, Ordering::SeqCst);
        entry.job.status_detail = "Trocando para a próxima fonte...".into();
        entry.job.updated_at_ms = now_ms();
        Ok(entry.job.clone())
    }

    pub fn cancel(&self, id: &str) -> Result<DownloadJob, String> {
        let mut guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
        let entry = guard
            .get_mut(id)
            .ok_or_else(|| "Download não encontrado".to_owned())?;
        entry.control.cancel.store(true, Ordering::SeqCst);
        if entry.job.status.is_active() {
            entry.job.status = DownloadJobStatus::Cancelled;
            entry.job.status_detail = "Cancelado".into();
            entry.job.updated_at_ms = now_ms();
            self.store.save_download_job(&entry.job);
        }
        Ok(entry.job.clone())
    }

    pub fn retry(self: &Arc<Self>, id: &str) -> Result<DownloadJob, String> {
        let req = {
            let guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
            let entry = guard
                .get(id)
                .ok_or_else(|| "Download não encontrado".to_owned())?;
            DownloadRequest {
                artist: entry.job.artist.clone(),
                album: entry.job.album.clone(),
                year: entry.job.year,
                mbid: entry.job.mbid.clone(),
                cover_url: entry.job.cover_url.clone(),
            }
        };
        self.enqueue(req)
    }

    pub fn clear_finished(&self) -> usize {
        let ids: Vec<String> = {
            let mut guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
            let to_remove: Vec<String> = guard
                .iter()
                .filter(|(_, m)| m.job.status.is_finished())
                .map(|(k, _)| k.clone())
                .collect();
            for id in &to_remove {
                guard.remove(id);
            }
            to_remove
        };
        self.store.delete_download_jobs(&ids);
        ids.len()
    }

    fn update_job(&self, id: &str, f: impl FnOnce(&mut DownloadJob)) {
        let mut guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
        if let Some(entry) = guard.get_mut(id) {
            f(&mut entry.job);
            entry.job.updated_at_ms = now_ms();
            self.store.save_download_job(&entry.job);
        }
    }

    fn get_job(&self, id: &str) -> Option<DownloadJob> {
        self.jobs
            .lock()
            .expect("slskd jobs mutex poisoned")
            .get(id)
            .map(|m| m.job.clone())
    }

    fn has_other_downloading_jobs(&self, exclude_id: &str) -> bool {
        let guard = self.jobs.lock().expect("slskd jobs mutex poisoned");
        guard.values().any(|m| {
            m.job.id != exclude_id
                && matches!(
                    m.job.status,
                    DownloadJobStatus::Searching | DownloadJobStatus::Downloading
                )
        })
    }

    async fn run_job(&self, id: String, cancel: Arc<AtomicBool>, skip_source: Arc<AtomicBool>) {
        let Some(cfg) = self.config.clone() else {
            return;
        };
        let Some(job) = self.get_job(&id) else {
            return;
        };

        let expected_tracks = match job.mbid.as_deref() {
            Some(mbid) if !mbid.trim().is_empty() => fetch_expected_track_count(mbid).await,
            _ => None,
        };

        if cancel.load(Ordering::SeqCst) {
            return;
        }

        let clean_artist = strip_parens(&job.artist);
        let clean_album = strip_release_suffix_for_search(&job.album);
        let match_artist = if clean_artist.is_empty() {
            job.artist.as_str()
        } else {
            clean_artist.as_str()
        };
        let match_album = if clean_album.is_empty() {
            job.album.as_str()
        } else {
            clean_album.as_str()
        };
        let is_self_titled = !match_artist.is_empty()
            && fold_search_text(match_artist) == fold_search_text(match_album);
        let mut queries = if is_self_titled {
            if let Some(y) = job.year {
                vec![format!("{match_artist} {y}"), match_artist.to_owned()]
            } else {
                vec![match_artist.to_owned()]
            }
        } else {
            let q1 = format!("{match_artist} {match_album}").trim().to_owned();
            let mut list = vec![q1.clone()];
            if match_album.len() >= 4 && match_album.to_lowercase() != q1.to_lowercase() {
                list.push(match_album.to_owned());
            }
            list
        };
        // Add ASCII-folded fallback queries for accented titles/artists (e.g. "Nenhum De Nós" -> "nenhum de nos")
        let folded_extras: Vec<String> = queries
            .iter()
            .filter(|q| !q.is_ascii())
            .map(|q| fold_search_text(q))
            .filter(|f| {
                !f.is_empty()
                    && !queries
                        .iter()
                        .any(|existing| existing.eq_ignore_ascii_case(f))
            })
            .collect();
        for f in folded_extras {
            if !queries
                .iter()
                .any(|existing| existing.eq_ignore_ascii_case(&f))
            {
                queries.push(f);
            }
        }

        let mut candidates = Vec::new();
        let mut total_responses = 0usize;
        let mut tried_queries: Vec<String> = Vec::new();
        for (q_idx, q) in queries.iter().enumerate() {
            if cancel.load(Ordering::SeqCst) {
                return;
            }
            tried_queries.push(q.to_lowercase());
            self.update_job(&id, |j| {
                j.status = DownloadJobStatus::Searching;
                j.status_detail = if q_idx == 0 {
                    format!("Buscando \"{q}\" no Soulseek...")
                } else {
                    format!("Ampliando busca: \"{q}\"...")
                };
            });

            match self.search_slskd(&cfg, q, &cancel).await {
                Ok(responses) => {
                    total_responses += responses.len();
                    candidates = rank_album_candidates(
                        &responses,
                        match_artist,
                        match_album,
                        expected_tracks,
                        job.year,
                    );
                    info!(
                        job = %id,
                        query = %q,
                        responses = responses.len(),
                        candidates = candidates.len(),
                        expected = ?expected_tracks,
                        "slskd search ranked candidates"
                    );
                    if !candidates.is_empty() {
                        break;
                    }
                }
                Err(err) => {
                    warn!(query = %q, error = %err, "slskd search failed");
                }
            }
        }

        // DMCA-filter bypass fallback: if album-title queries returned 0 responses
        // (e.g. Soulseek ExcludedSearchPhrases blocks the exact album title),
        // retry using artist + year / artist only and rank folders by album name.
        if candidates.is_empty()
            && total_responses == 0
            && !is_self_titled
            && !match_artist.is_empty()
        {
            let mut fallback_queries = Vec::new();
            if let Some(y) = job.year {
                fallback_queries.push(format!("{match_artist} {y}"));
            }
            fallback_queries.push(match_artist.to_owned());
            if !match_artist.is_ascii() {
                let folded = fold_search_text(match_artist);
                if !folded.is_empty() {
                    fallback_queries.push(folded);
                }
            }
            for fq in fallback_queries {
                if cancel.load(Ordering::SeqCst) {
                    return;
                }
                if tried_queries.iter().any(|t| t == &fq.to_lowercase()) {
                    continue;
                }
                tried_queries.push(fq.to_lowercase());
                self.update_job(&id, |j| {
                    j.status = DownloadJobStatus::Searching;
                    j.status_detail = format!("Contornando filtro do Soulseek: \"{fq}\"...");
                });
                match self.search_slskd(&cfg, &fq, &cancel).await {
                    Ok(responses) => {
                        candidates = rank_album_candidates(
                            &responses,
                            match_artist,
                            match_album,
                            expected_tracks,
                            job.year,
                        );
                        info!(
                            job = %id,
                            query = %fq,
                            responses = responses.len(),
                            candidates = candidates.len(),
                            expected = ?expected_tracks,
                            "slskd fallback search ranked candidates"
                        );
                        if !candidates.is_empty() {
                            break;
                        }
                    }
                    Err(err) => {
                        warn!(query = %fq, error = %err, "slskd fallback search failed");
                    }
                }
            }
        }

        if cancel.load(Ordering::SeqCst) {
            return;
        }

        if candidates.is_empty() {
            self.update_job(&id, |j| {
                j.status = DownloadJobStatus::Failed;
                j.status_detail = "Nenhuma fonte completa em FLAC ou MP3 320 encontrada".into();
                j.error = Some("Sem fontes elegíveis no Soulseek".into());
            });
            return;
        }

        let total_candidates = candidates.len() as u32;
        self.update_job(&id, |j| {
            j.total_candidates = total_candidates;
        });

        let mut succeeded = false;
        let mut downloaded_tracks = 0u32;
        let mut last_reason = String::new();

        for (idx, cand) in candidates.iter().enumerate() {
            if cancel.load(Ordering::SeqCst) {
                return;
            }
            skip_source.store(false, Ordering::SeqCst);

            let attempt = (idx + 1) as u32;
            let track_count = cand.files.len() as u32;
            self.update_job(&id, |j| {
                j.status = DownloadJobStatus::Downloading;
                j.attempt = attempt;
                j.quality_label = Some(cand.tier.label().to_owned());
                j.current_peer = Some(cand.username.clone());
                j.completed_tracks = 0;
                j.total_tracks = track_count;
                j.percent = 0;
                j.status_detail = format!(
                    "Enviando {} faixas ({}) de {} ({}/{})",
                    track_count,
                    cand.tier.label(),
                    cand.username,
                    attempt,
                    total_candidates
                );
            });

            if let Err(err) = self.enqueue_files(&cfg, &cand.username, &cand.files).await {
                last_reason = format!("Falha ao enfileirar em {}: {err}", cand.username);
                debug!(job = %id, peer = %cand.username, error = %err, "slskd enqueue failed");
                continue;
            }

            match self
                .monitor_candidate(&id, &cfg, cand, &cancel, &skip_source)
                .await
            {
                MonitorOutcome::Succeeded => {
                    succeeded = true;
                    downloaded_tracks = track_count;
                    break;
                }
                MonitorOutcome::Cancelled => {
                    self.cleanup_candidate_transfers(&cfg, cand).await;
                    return;
                }
                MonitorOutcome::Failed(reason) => {
                    info!(job = %id, peer = %cand.username, reason = %reason, "switching slskd source");
                    last_reason = reason.clone();
                    self.cleanup_candidate_transfers(&cfg, cand).await;
                    if idx + 1 < candidates.len() {
                        let next_tier = candidates[idx + 1].tier.label();
                        self.update_job(&id, |j| {
                            j.status_detail =
                                format!("{reason} — trocando para próxima fonte ({next_tier})...");
                        });
                    }
                }
            }
        }

        if !succeeded {
            self.update_job(&id, |j| {
                j.status = DownloadJobStatus::Failed;
                j.status_detail = if last_reason.is_empty() {
                    "Todas as fontes falharam".into()
                } else {
                    format!("Todas as fontes falharam ({last_reason})")
                };
                j.error = Some(last_reason);
            });
            return;
        }

        // Wait for watch_beets.sh -> beets -> organize_library -> Navidrome scan.
        self.update_job(&id, |j| {
            j.status = DownloadJobStatus::Processing;
            j.completed_tracks = j.total_tracks;
            j.percent = 100;
            j.status_detail =
                "Download concluído · Beets organizando tags e Navidrome escaneando...".into();
        });

        self.wait_for_navidrome(id, job, downloaded_tracks, cancel)
            .await;
    }

    async fn wait_for_navidrome(
        &self,
        id: String,
        job: DownloadJob,
        downloaded_tracks: u32,
        cancel: Arc<AtomicBool>,
    ) {
        let mut wait_start = Instant::now();
        let target_album = normalize_album_title(&job.album);
        let target_artist = normalize_album_title(&job.artist);
        let min_navidrome_tracks = downloaded_tracks.saturating_sub(1).max(1);
        let mut found_album_id: Option<String> = None;
        let mut was_waiting_batch = false;

        while wait_start.elapsed() < NAVIDROME_WAIT_TIMEOUT {
            if cancel.load(Ordering::SeqCst) {
                return;
            }
            if self.has_other_downloading_jobs(&id) {
                // watch_beets.sh waits until all active downloads finish before importing.
                wait_start = Instant::now();
                if !was_waiting_batch {
                    was_waiting_batch = true;
                    self.update_job(&id, |j| {
                        j.status_detail =
                            "Baixado · aguardando outros downloads terminarem para o Beets importar..."
                                .into();
                    });
                }
            } else if was_waiting_batch {
                was_waiting_batch = false;
                self.update_job(&id, |j| {
                    j.status_detail =
                        "Download concluído · Beets organizando tags e Navidrome escaneando..."
                            .into();
                });
            }
            if let Ok(res) = self.subsonic.search(&job.album).await {
                if let Some(alb) = res.albums.into_iter().find(|a| {
                    a.song_count >= min_navidrome_tracks
                        && normalize_album_title(&a.name) == target_album
                        && (target_artist.is_empty()
                            || normalize_album_title(&a.artist).contains(&target_artist)
                            || target_artist.contains(&normalize_album_title(&a.artist)))
                }) {
                    found_album_id = Some(alb.id);
                    break;
                }
                if downloaded_tracks <= 2 {
                    if let Some(alb_id) = res.tracks.into_iter().find_map(|t| {
                        let artist_norm = normalize_album_title(&t.artist);
                        let artist_ok = target_artist.is_empty()
                            || artist_norm.contains(&target_artist)
                            || target_artist.contains(&artist_norm);
                        if artist_ok && normalize_album_title(&t.title) == target_album {
                            t.album_id
                        } else {
                            None
                        }
                    }) {
                        found_album_id = Some(alb_id);
                        break;
                    }
                }
            }
            tokio::time::sleep(Duration::from_secs(15)).await;
        }

        self.update_job(&id, |j| {
            j.status = DownloadJobStatus::Completed;
            j.percent = 100;
            j.navidrome_album_id = found_album_id.clone();
            j.status_detail = if found_album_id.is_some() {
                "Pronto na sua biblioteca!".into()
            } else {
                "Baixado no slskd · o Beets/Navidrome finaliza em instantes".into()
            };
        });
    }

    async fn search_slskd(
        &self,
        cfg: &SlskdConfig,
        query: &str,
        cancel: &AtomicBool,
    ) -> Result<Vec<SlskdSearchResponse>, String> {
        let start_url = format!("{}/api/v0/searches", cfg.base_url);
        let resp = self
            .http
            .post(&start_url)
            .header("X-API-Key", &cfg.api_key)
            .json(&serde_json::json!({
                "searchText": query,
                "searchTimeout": 9000,
                "filterResponses": true
            }))
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if !resp.status().is_success() {
            return Err(format!("slskd search HTTP {}", resp.status()));
        }
        let created: SlskdSearchMeta = resp.json().await.map_err(|e| e.to_string())?;
        let search_id = created.id;

        let poll_start = Instant::now();
        let meta_url = format!("{}/api/v0/searches/{search_id}", cfg.base_url);
        let mut completed = false;
        let mut response_count = 0u64;
        // slskd returns [] from /responses while isComplete is false, so always wait for completion.
        while poll_start.elapsed() < Duration::from_secs(18) {
            if cancel.load(Ordering::SeqCst) {
                let _ = self
                    .http
                    .delete(&meta_url)
                    .header("X-API-Key", &cfg.api_key)
                    .send()
                    .await;
                return Ok(Vec::new());
            }
            tokio::time::sleep(Duration::from_millis(1000)).await;
            if let Ok(r) = self
                .http
                .get(&meta_url)
                .header("X-API-Key", &cfg.api_key)
                .send()
                .await
            {
                if let Ok(meta) = r.json::<SlskdSearchMeta>().await {
                    response_count = meta.response_count;
                    if meta.is_complete {
                        completed = true;
                        break;
                    }
                }
            }
        }

        if !completed {
            // Stop the search so slskd flushes collected responses before we read /responses.
            let _ = self
                .http
                .put(&meta_url)
                .header("X-API-Key", &cfg.api_key)
                .send()
                .await;
            tokio::time::sleep(Duration::from_millis(500)).await;
        }

        let resp_url = format!("{}/api/v0/searches/{search_id}/responses", cfg.base_url);
        let responses = match self
            .http
            .get(&resp_url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await
        {
            Ok(r) if r.status().is_success() => r
                .json::<Vec<SlskdSearchResponse>>()
                .await
                .unwrap_or_default(),
            _ => Vec::new(),
        };

        debug!(
            query = %query,
            completed,
            response_count,
            fetched = responses.len(),
            "slskd search finished"
        );

        // Best-effort cleanup of completed search on slskd.
        let _ = self
            .http
            .delete(&meta_url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await;

        Ok(responses)
    }

    async fn enqueue_files(
        &self,
        cfg: &SlskdConfig,
        username: &str,
        files: &[SlskdSearchFile],
    ) -> Result<(), String> {
        let encoded_user: String =
            url::form_urlencoded::byte_serialize(username.as_bytes()).collect();
        let url = format!("{}/api/v0/transfers/downloads/{encoded_user}", cfg.base_url);
        let payload: Vec<SlskdEnqueueItem<'_>> = files
            .iter()
            .map(|f| SlskdEnqueueItem {
                filename: &f.filename,
                size: f.size,
            })
            .collect();
        let resp = self
            .http
            .post(&url)
            .header("X-API-Key", &cfg.api_key)
            .json(&payload)
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if !resp.status().is_success() {
            return Err(format!("HTTP {}", resp.status()));
        }
        Ok(())
    }

    async fn monitor_candidate(
        &self,
        job_id: &str,
        cfg: &SlskdConfig,
        cand: &RankedCandidate,
        cancel: &AtomicBool,
        skip_source: &AtomicBool,
    ) -> MonitorOutcome {
        let expected_count = cand.files.len() as u32;
        let expected_names: std::collections::HashSet<&str> =
            cand.files.iter().map(|f| f.filename.as_str()).collect();
        let total_expected_bytes: u64 = cand.files.iter().map(|f| f.size).sum();

        let enqueued_at = Instant::now();
        let mut last_progress_at = Instant::now();
        let mut last_bytes = 0u64;
        let url = format!("{}/api/v0/transfers/downloads", cfg.base_url);

        loop {
            if cancel.load(Ordering::SeqCst) {
                return MonitorOutcome::Cancelled;
            }
            if skip_source.load(Ordering::SeqCst) {
                return MonitorOutcome::Failed("Fonte ignorada manualmente".into());
            }

            tokio::time::sleep(Duration::from_secs(3)).await;

            if cancel.load(Ordering::SeqCst) {
                return MonitorOutcome::Cancelled;
            }
            if skip_source.load(Ordering::SeqCst) {
                return MonitorOutcome::Failed("Fonte ignorada manualmente".into());
            }

            let users = match self
                .http
                .get(&url)
                .header("X-API-Key", &cfg.api_key)
                .send()
                .await
            {
                Ok(r) if r.status().is_success() => r
                    .json::<Vec<SlskdUserTransfers>>()
                    .await
                    .unwrap_or_default(),
                _ => continue,
            };

            let mut completed_ok = 0u32;
            let mut failed_state: Option<String> = None;
            let mut transferred = 0u64;
            let mut total_size = 0u64;
            let mut seen_files = 0u32;

            for user in users {
                if user.username != cand.username {
                    continue;
                }
                for dir in user.directories {
                    for file in dir.files {
                        if !expected_names.contains(file.filename.as_str()) {
                            continue;
                        }
                        seen_files += 1;
                        transferred = transferred.saturating_add(file.bytes_transferred);
                        total_size = total_size.saturating_add(file.size);
                        let state = file.state.as_str();
                        if state.starts_with("Completed") {
                            if state.contains("Succeeded") {
                                completed_ok += 1;
                            } else {
                                failed_state = Some(state.to_owned());
                            }
                        } else if state.contains("Errored")
                            || state.contains("Rejected")
                            || state.contains("Cancelled")
                            || state.contains("TimedOut")
                            || state.contains("Aborted")
                        {
                            failed_state = Some(state.to_owned());
                        }
                    }
                }
            }

            if let Some(st) = failed_state {
                return MonitorOutcome::Failed(format!("Transferência falhou ({st})"));
            }

            if completed_ok == expected_count && expected_count > 0 {
                return MonitorOutcome::Succeeded;
            }

            let denom = if total_size > 0 {
                total_size
            } else {
                total_expected_bytes
            };
            let pct = transferred
                .saturating_mul(100)
                .checked_div(denom)
                .unwrap_or(0)
                .min(99) as u8;

            if transferred > last_bytes {
                last_bytes = transferred;
                last_progress_at = Instant::now();
            }

            self.update_job(job_id, |j| {
                j.completed_tracks = completed_ok;
                j.total_tracks = expected_count;
                j.percent = pct;
                j.status_detail = format!(
                    "Baixando {}/{} faixas ({}) · {}% · {}",
                    completed_ok,
                    expected_count,
                    cand.tier.label(),
                    pct,
                    cand.username
                );
            });

            if last_bytes == 0 && enqueued_at.elapsed() >= NO_START_TIMEOUT {
                return MonitorOutcome::Failed(if seen_files == 0 {
                    "Peer não aceitou a fila".into()
                } else {
                    "Sem início após 40s".into()
                });
            }
            if last_bytes > 0 && last_progress_at.elapsed() >= STALL_TIMEOUT {
                return MonitorOutcome::Failed("Download travado sem progresso".into());
            }
        }
    }

    async fn cleanup_candidate_transfers(&self, cfg: &SlskdConfig, cand: &RankedCandidate) {
        let url = format!("{}/api/v0/transfers/downloads", cfg.base_url);
        if let Ok(resp) = self
            .http
            .get(&url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await
        {
            if let Ok(users) = resp.json::<Vec<SlskdUserTransfers>>().await {
                let expected_names: std::collections::HashSet<&str> =
                    cand.files.iter().map(|f| f.filename.as_str()).collect();
                let encoded_user: String =
                    url::form_urlencoded::byte_serialize(cand.username.as_bytes()).collect();

                for user in users {
                    if user.username != cand.username {
                        continue;
                    }
                    for dir in user.directories {
                        for file in dir.files {
                            if !expected_names.contains(file.filename.as_str()) {
                                continue;
                            }
                            let del_url = format!(
                                "{}/api/v0/transfers/downloads/{encoded_user}/{}?remove=true",
                                cfg.base_url, file.id
                            );
                            let _ = self
                                .http
                                .delete(&del_url)
                                .header("X-API-Key", &cfg.api_key)
                                .send()
                                .await;
                        }
                    }
                }
            }
        }

        // Also delete partial files left on disk so watch_beets never imports an incomplete album.
        let Some(leaf) = remote_leaf_dir(&cand.directory) else {
            return;
        };
        let target_basenames: std::collections::HashSet<String> = cand
            .files
            .iter()
            .filter_map(|f| remote_basename(&f.filename).map(|b| b.to_ascii_lowercase()))
            .collect();
        if target_basenames.is_empty() {
            return;
        }
        let encoded_leaf = encode_slskd_file_path(leaf);

        for root in ["downloads", "incomplete"] {
            let dir_url = format!(
                "{}/api/v0/files/{root}/directories/{encoded_leaf}",
                cfg.base_url
            );
            let resp = match self
                .http
                .get(&dir_url)
                .header("X-API-Key", &cfg.api_key)
                .send()
                .await
            {
                Ok(r) if r.status().is_success() => r,
                _ => continue,
            };
            let Ok(listing) = resp.json::<SlskdFileDir>().await else {
                continue;
            };

            let mut remaining_audio = 0usize;
            let mut blocked = false;
            for entry in &listing.files {
                let is_target = target_basenames.contains(&entry.name.to_ascii_lowercase());
                let is_audio = is_any_audio_ext(&file_extension(&entry.name));
                if !is_target {
                    if is_audio {
                        remaining_audio += 1;
                    }
                    continue;
                }
                if blocked {
                    if is_audio {
                        remaining_audio += 1;
                    }
                    continue;
                }
                let rel = format!("{leaf}/{}", entry.name);
                let encoded_rel = encode_slskd_file_path(&rel);
                let file_url = format!("{}/api/v0/files/{root}/files/{encoded_rel}", cfg.base_url);
                match self
                    .http
                    .delete(&file_url)
                    .header("X-API-Key", &cfg.api_key)
                    .send()
                    .await
                {
                    Ok(r) if r.status().is_success() || r.status().as_u16() == 404 => {
                        debug!(root = %root, file = %rel, "deleted partial slskd file");
                    }
                    Ok(r) if matches!(r.status().as_u16(), 403 | 405) => {
                        warn!(
                            root = %root,
                            status = %r.status(),
                            "slskd rejected partial file deletion; enable SLSKD_REMOTE_FILE_MANAGEMENT=true"
                        );
                        blocked = true;
                        if is_audio {
                            remaining_audio += 1;
                        }
                    }
                    Ok(r) => {
                        debug!(root = %root, file = %rel, status = %r.status(), "failed to delete partial slskd file");
                        if is_audio {
                            remaining_audio += 1;
                        }
                    }
                    Err(err) => {
                        debug!(root = %root, file = %rel, error = %err, "failed to delete partial slskd file");
                        if is_audio {
                            remaining_audio += 1;
                        }
                    }
                }
            }

            if !blocked && remaining_audio == 0 {
                let _ = self
                    .http
                    .delete(&dir_url)
                    .header("X-API-Key", &cfg.api_key)
                    .send()
                    .await;
            }
        }
    }
}

enum MonitorOutcome {
    Succeeded,
    Failed(String),
    Cancelled,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub enum QualityTier {
    Flac1644,
    FlacHiRes,
    Mp3320,
}

impl QualityTier {
    pub fn label(self) -> &'static str {
        match self {
            Self::Flac1644 => "FLAC 16/44",
            Self::FlacHiRes => "FLAC 24→16",
            Self::Mp3320 => "MP3 320",
        }
    }
}

#[derive(Debug, Clone)]
pub struct RankedCandidate {
    pub username: String,
    pub directory: String,
    pub tier: QualityTier,
    pub files: Vec<SlskdSearchFile>,
    pub exact_1644: bool,
    pub is_dedicated_folder: bool,
    pub year_match: bool,
    pub has_free_slot: bool,
    pub queue_length: u64,
    pub upload_speed: u64,
}

#[derive(Debug, Serialize)]
struct SlskdEnqueueItem<'a> {
    filename: &'a str,
    size: u64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SlskdSearchMeta {
    id: String,
    #[serde(default)]
    is_complete: bool,
    #[serde(default)]
    response_count: u64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SlskdSearchResponse {
    pub username: String,
    #[serde(default)]
    pub has_free_upload_slot: bool,
    #[serde(default)]
    pub queue_length: u64,
    #[serde(default)]
    pub upload_speed: u64,
    #[serde(default)]
    pub files: Vec<SlskdSearchFile>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SlskdSearchFile {
    pub filename: String,
    #[serde(default)]
    pub size: u64,
    #[serde(default)]
    pub bit_depth: Option<u32>,
    #[serde(default)]
    pub sample_rate: Option<u32>,
    #[serde(default)]
    pub bit_rate: Option<u32>,
    #[serde(default)]
    pub is_locked: bool,
}

#[derive(Debug, Deserialize)]
struct SlskdUserTransfers {
    username: String,
    #[serde(default)]
    directories: Vec<SlskdTransferDir>,
}

#[derive(Debug, Deserialize)]
struct SlskdTransferDir {
    #[serde(default)]
    files: Vec<SlskdTransferFile>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct SlskdTransferFile {
    id: String,
    filename: String,
    #[serde(default)]
    size: u64,
    #[serde(default)]
    bytes_transferred: u64,
    #[serde(default)]
    state: String,
}

#[derive(Debug, Deserialize)]
struct SlskdFileDir {
    #[serde(default)]
    files: Vec<SlskdFileEntry>,
}

#[derive(Debug, Deserialize)]
struct SlskdFileEntry {
    name: String,
}

fn parent_directory(filename: &str) -> &str {
    match filename.rfind(['\\', '/']) {
        Some(pos) => &filename[..pos],
        None => "",
    }
}

fn remote_leaf_dir(directory: &str) -> Option<&str> {
    directory
        .split(['\\', '/'])
        .map(str::trim)
        .rfind(|s| !s.is_empty())
}

fn remote_basename(filename: &str) -> Option<&str> {
    filename
        .split(['\\', '/'])
        .map(str::trim)
        .rfind(|s| !s.is_empty())
}

fn encode_slskd_file_path(rel_path: &str) -> String {
    let b64 = BASE64_STANDARD.encode(rel_path.as_bytes());
    url::form_urlencoded::byte_serialize(b64.as_bytes()).collect()
}

fn is_any_audio_ext(ext: &str) -> bool {
    matches!(ext, "flac" | "mp3" | "m4a" | "ogg" | "opus" | "wav")
}

fn file_extension(filename: &str) -> String {
    filename
        .rsplit('.')
        .next()
        .map(|s| s.trim().to_ascii_lowercase())
        .unwrap_or_default()
}

fn is_audio_ext(ext: &str) -> bool {
    matches!(ext, "flac" | "mp3")
}

fn strip_parens(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    let mut depth = 0usize;
    for ch in raw.chars() {
        match ch {
            '(' | '[' => depth += 1,
            ')' | ']' => depth = depth.saturating_sub(1),
            _ if depth == 0 => out.push(ch),
            _ => {}
        }
    }
    out.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn strip_release_suffix_for_search(raw: &str) -> String {
    let base = strip_parens(raw);
    let trimmed = base.trim();
    for sep in [" - ", " — ", " – "] {
        if let Some((head, tail)) = trimmed.rsplit_once(sep) {
            let head_trimmed = head.trim();
            if head_trimmed.is_empty() {
                continue;
            }
            let tail_lower = tail.trim().to_ascii_lowercase();
            if tail_lower == "ep" || tail_lower == "single" {
                return head_trimmed.to_owned();
            }
        }
    }
    trimmed.to_owned()
}

fn significant_words(raw: &str) -> Vec<String> {
    const STOP: &[&str] = &[
        "the", "and", "for", "from", "with", "that", "dos", "das", "com", "para", "uma",
    ];
    fold_search_text(raw)
        .split_whitespace()
        .filter(|w| w.len() >= 2 && !STOP.contains(w))
        .map(str::to_owned)
        .collect()
}

fn is_disc_or_format_subfolder(norm: &str) -> bool {
    matches!(
        norm,
        "cd" | "cd1"
            | "cd2"
            | "cd3"
            | "cd4"
            | "cd5"
            | "cd6"
            | "cd7"
            | "cd8"
            | "cd9"
            | "cd 1"
            | "cd 2"
            | "cd 3"
            | "cd 4"
            | "cd 5"
            | "cd 6"
            | "cd 7"
            | "cd 8"
            | "cd 9"
            | "disc"
            | "disc1"
            | "disc2"
            | "disc3"
            | "disc4"
            | "disc5"
            | "disc6"
            | "disc7"
            | "disc8"
            | "disc9"
            | "disc 1"
            | "disc 2"
            | "disc 3"
            | "disc 4"
            | "disc 5"
            | "disc 6"
            | "disc 7"
            | "disc 8"
            | "disc 9"
            | "flac"
            | "mp3"
            | "320"
            | "16 44"
            | "16bit"
            | "web"
            | "audio"
            | "tracks"
    )
}

fn effective_album_folder(directory: &str) -> &str {
    let segs: Vec<&str> = directory
        .split(['\\', '/'])
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .collect();
    if segs.is_empty() {
        return directory;
    }
    let last = segs[segs.len() - 1];
    if segs.len() >= 2 && is_disc_or_format_subfolder(&fold_search_text(last)) {
        segs[segs.len() - 2]
    } else {
        last
    }
}

fn extract_years(text: &str) -> Vec<u32> {
    text.split_whitespace()
        .filter(|tok| tok.len() == 4 && tok.bytes().all(|b| b.is_ascii_digit()))
        .filter_map(|tok| tok.parse::<u32>().ok())
        .filter(|y| (1900..=2099).contains(y))
        .collect()
}

fn has_unwanted_variant(candidate_norm: &str, requested_norm: &str) -> bool {
    const SINGLE_TOKENS: &[&str] = &[
        "live",
        "unplugged",
        "acustico",
        "acoustic",
        "instrumental",
        "instrumentals",
        "karaoke",
        "acapella",
        "tribute",
        "bootleg",
        "demo",
        "demos",
        "remix",
        "remixes",
        "remixed",
        "reimagined",
        "orchestral",
        "symphonic",
        "commentary",
        "interview",
        "interviews",
        "clean",
        "censored",
        "chopped",
        "screwed",
        "slowed",
        "nightcore",
        "8bit",
        "midi",
    ];
    const PHRASES: &[&str] = &[
        "ao vivo",
        "a cappella",
        "8 bit",
        "radio edit",
        "bbc session",
        "bbc sessions",
    ];

    let cand_words: std::collections::HashSet<&str> = candidate_norm.split_whitespace().collect();
    let req_words: std::collections::HashSet<&str> = requested_norm.split_whitespace().collect();
    for tok in SINGLE_TOKENS {
        if cand_words.contains(tok) && !req_words.contains(tok) {
            return true;
        }
    }

    let padded_cand = format!(" {candidate_norm} ");
    let padded_req = format!(" {requested_norm} ");
    for phrase in PHRASES {
        let needle = format!(" {phrase} ");
        if padded_cand.contains(&needle) && !padded_req.contains(&needle) {
            return true;
        }
    }

    false
}

fn path_matches_album(
    directory: &str,
    artist: &str,
    album: &str,
    expected_year: Option<u32>,
) -> bool {
    const SELF_TITLED_NOISE: &[&str] = &[
        "flac",
        "mp3",
        "320",
        "kbps",
        "cd",
        "cd1",
        "cd2",
        "disc",
        "web",
        "vinyl",
        "lp",
        "16",
        "44",
        "16bit",
        "24bit",
        "44khz",
        "44100",
        "48khz",
        "deluxe",
        "edition",
        "remaster",
        "remastered",
        "expanded",
        "special",
        "bonus",
        "self",
        "titled",
        "st",
        "album",
        "ep",
        "single",
        "japan",
        "jp",
        "us",
        "uk",
        "eu",
        "reissue",
        "anniversary",
        "explicit",
        "clean",
        "original",
        "version",
        "ripped",
        "lossless",
        "khz",
        "bit",
        "hi",
        "res",
        "complete",
        "discography",
        "br",
        "brasil",
        "brazil",
        "nacional",
        "remasterizado",
        "edicao",
        "primeiro",
        "disco",
    ];

    let norm_dir = fold_search_text(directory);
    let norm_leaf = fold_search_text(effective_album_folder(directory));
    let requested_norm = format!("{} {}", fold_search_text(artist), fold_search_text(album));
    if has_unwanted_variant(&norm_leaf, &requested_norm)
        || has_unwanted_variant(&norm_dir, &requested_norm)
    {
        return false;
    }
    let album_words = significant_words(album);
    let artist_words = significant_words(artist);
    let self_titled = !album_words.is_empty() && album_words == artist_words;

    if album_words.is_empty() {
        return !artist_words.is_empty() && artist_words.iter().any(|w| norm_dir.contains(w));
    }
    let album_hits = album_words
        .iter()
        .filter(|w| norm_leaf.contains(w.as_str()))
        .count();
    let min_album_hits = if album_words.len() >= 3 { 2 } else { 1 };
    if album_hits < min_album_hits {
        return false;
    }
    if album_words.len() == 1 && !artist_words.is_empty() && !norm_dir.contains(&artist_words[0]) {
        return artist_words.iter().any(|w| norm_dir.contains(w.as_str()));
    }

    if self_titled {
        for tok in norm_leaf.split_whitespace() {
            if tok.len() <= 1 || tok.bytes().all(|b| b.is_ascii_digit()) {
                continue;
            }
            if artist_words.iter().any(|w| w == tok) || SELF_TITLED_NOISE.contains(&tok) {
                continue;
            }
            return false;
        }
        if let Some(exp_year) = expected_year {
            let years = extract_years(&norm_leaf);
            if !years.is_empty() && years.iter().all(|&y| y.abs_diff(exp_year) > 1) {
                return false;
            }
        }
    }

    true
}

/// Groups slskd responses into album folders and ranks them strictly by:
/// Tier 1: FLAC 16/44 (excludes known 24-bit / >44.1kHz hi-res)
/// Tier 2: MP3 320 (fallback only when no Tier 1 succeeds)
pub fn rank_album_candidates(
    responses: &[SlskdSearchResponse],
    artist: &str,
    album: &str,
    mb_expected_tracks: Option<u32>,
    expected_year: Option<u32>,
) -> Vec<RankedCandidate> {
    let mut grouped: HashMap<(String, String), (RankedCandidateInfo, Vec<SlskdSearchFile>)> =
        HashMap::new();

    struct RankedCandidateInfo {
        directory: String,
        is_dedicated_folder: bool,
        has_free_slot: bool,
        queue_length: u64,
        upload_speed: u64,
    }

    let allow_loose_single = mb_expected_tracks == Some(1);
    let artist_words = significant_words(artist);
    let album_words = significant_words(album);
    let requested_norm = format!("{} {}", fold_search_text(artist), fold_search_text(album));

    for resp in responses {
        for file in &resp.files {
            if file.is_locked {
                continue;
            }
            let ext = file_extension(&file.filename);
            if !is_audio_ext(&ext) {
                continue;
            }
            let dir = parent_directory(&file.filename);
            let (map_key, is_dedicated_folder) =
                if path_matches_album(dir, artist, album, expected_year) {
                    ((resp.username.clone(), dir.to_owned()), true)
                } else if allow_loose_single && !album_words.is_empty() {
                    let norm_dir = fold_search_text(dir);
                    if has_unwanted_variant(&norm_dir, &requested_norm) {
                        continue;
                    }
                    let artist_ok = artist_words.is_empty()
                        || artist_words.iter().any(|w| norm_dir.contains(w.as_str()));
                    if !artist_ok {
                        continue;
                    }
                    let Some(base) = remote_basename(&file.filename) else {
                        continue;
                    };
                    let stem = base.rsplit_once('.').map(|(s, _)| s).unwrap_or(base);
                    let norm_stem = fold_search_text(stem);
                    if has_unwanted_variant(&norm_stem, &requested_norm) {
                        continue;
                    }
                    let hits = album_words
                        .iter()
                        .filter(|w| norm_stem.contains(w.as_str()))
                        .count();
                    let min_hits = if album_words.len() >= 3 {
                        2
                    } else {
                        album_words.len()
                    };
                    if hits < min_hits {
                        continue;
                    }
                    (
                        (
                            resp.username.clone(),
                            format!("__single__::{}", file.filename),
                        ),
                        false,
                    )
                } else {
                    continue;
                };
            let entry = grouped.entry(map_key).or_insert_with(|| {
                (
                    RankedCandidateInfo {
                        directory: dir.to_owned(),
                        is_dedicated_folder,
                        has_free_slot: resp.has_free_upload_slot,
                        queue_length: resp.queue_length,
                        upload_speed: resp.upload_speed,
                    },
                    Vec::new(),
                )
            });
            entry.1.push(file.clone());
        }
    }

    // Determine expected track count: MusicBrainz if available, else modal folder size >= 3.
    let expected = mb_expected_tracks.filter(|&c| c > 0).or_else(|| {
        let mut freq: HashMap<u32, usize> = HashMap::new();
        for (_, files) in grouped.values() {
            let len = files.len() as u32;
            if len >= 3 {
                *freq.entry(len).or_insert(0) += 1;
            }
        }
        freq.into_iter()
            .max_by_key(|&(count, f)| (f, count))
            .map(|(count, _)| count)
    });

    let min_tracks = match expected {
        Some(exp) if exp >= 4 => exp.saturating_sub(1),
        Some(exp) => exp.max(1),
        None => 3,
    };

    let build_ranked = |min_t: u32, prefer_modal_size: bool| -> Vec<RankedCandidate> {
        let mut out = Vec::new();
        for ((username, _key), (info, files_ref)) in &grouped {
            let mut files = files_ref.clone();
            let directory = info.directory.clone();
            if (files.len() as u32) < min_t {
                continue;
            }
            if expected.is_some_and(|exp| exp <= 2) && info.is_dedicated_folder && files.len() > 6 {
                continue;
            }
            let variant_tracks = files
                .iter()
                .filter(|f| {
                    remote_basename(&f.filename).is_some_and(|b| {
                        has_unwanted_variant(&fold_search_text(b), &requested_norm)
                    })
                })
                .count();
            if variant_tracks * 2 >= files.len() {
                continue;
            }
            files.sort_by(|a, b| a.filename.cmp(&b.filename));

            let all_flac = files.iter().all(|f| file_extension(&f.filename) == "flac");
            let all_mp3 = files.iter().all(|f| file_extension(&f.filename) == "mp3");

            let (tier, exact_1644) = if all_flac {
                let is_known_hires = files.iter().any(|f| {
                    f.bit_depth.is_some_and(|d| d > 16) || f.sample_rate.is_some_and(|r| r > 44100)
                });
                if is_known_hires {
                    (QualityTier::FlacHiRes, false)
                } else {
                    let exact = files
                        .iter()
                        .all(|f| f.bit_depth == Some(16) && f.sample_rate == Some(44100));
                    (QualityTier::Flac1644, exact)
                }
            } else if all_mp3 {
                let dir_says_320 = directory.to_ascii_lowercase().contains("320");
                let is_320 = files.iter().all(|f| match f.bit_rate {
                    Some(br) => br >= 310,
                    None => dir_says_320,
                });
                if !is_320 {
                    continue;
                }
                (QualityTier::Mp3320, false)
            } else {
                continue;
            };

            let year_match = expected_year.is_some_and(|y| {
                extract_years(&fold_search_text(effective_album_folder(&directory)))
                    .iter()
                    .any(|&fy| fy.abs_diff(y) <= 1)
            });

            out.push(RankedCandidate {
                username: username.clone(),
                directory,
                tier,
                files,
                exact_1644,
                is_dedicated_folder: info.is_dedicated_folder,
                year_match,
                has_free_slot: info.has_free_slot,
                queue_length: info.queue_length,
                upload_speed: info.upload_speed,
            });
        }

        let modal_len = if prefer_modal_size {
            let mut freq: HashMap<usize, usize> = HashMap::new();
            for c in &out {
                *freq.entry(c.files.len()).or_insert(0) += 1;
            }
            freq.into_iter()
                .max_by_key(|&(len, f)| (f, len))
                .map(|(len, _)| len)
        } else {
            None
        };

        out.sort_by(|a, b| {
            let modal_cmp = match modal_len {
                Some(ml) => (a.files.len() != ml).cmp(&(b.files.len() != ml)),
                None => std::cmp::Ordering::Equal,
            };
            modal_cmp
                .then_with(|| a.tier.cmp(&b.tier))
                .then_with(|| b.exact_1644.cmp(&a.exact_1644))
                .then_with(|| {
                    if prefer_modal_size {
                        std::cmp::Ordering::Equal
                    } else {
                        match expected {
                            Some(exp) => {
                                let da = (a.files.len() as i32 - exp as i32).abs();
                                let db = (b.files.len() as i32 - exp as i32).abs();
                                da.cmp(&db)
                            }
                            None => b.files.len().cmp(&a.files.len()),
                        }
                    }
                })
                .then_with(|| b.is_dedicated_folder.cmp(&a.is_dedicated_folder))
                .then_with(|| b.year_match.cmp(&a.year_match))
                .then_with(|| b.has_free_slot.cmp(&a.has_free_slot))
                .then_with(|| a.queue_length.cmp(&b.queue_length))
                .then_with(|| b.upload_speed.cmp(&a.upload_speed))
        });

        out.truncate(MAX_CANDIDATES);
        out
    };

    let mut ranked = build_ranked(min_tracks, false);
    if ranked.is_empty() {
        if let Some(exp) = expected {
            if exp >= 6 {
                let relaxed_min = (exp * 60 / 100).max(6);
                if relaxed_min < min_tracks {
                    ranked = build_ranked(relaxed_min, true);
                }
            }
        }
    }
    ranked
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_files(
        dir: &str,
        count: usize,
        ext: &str,
        bit_depth: Option<u32>,
        sample_rate: Option<u32>,
        bit_rate: Option<u32>,
    ) -> Vec<SlskdSearchFile> {
        (1..=count)
            .map(|i| SlskdSearchFile {
                filename: format!("{dir}\\{i:02} - Track {i}.{ext}"),
                size: 20_000_000,
                bit_depth,
                sample_rate,
                bit_rate,
                is_locked: false,
            })
            .collect()
    }

    #[test]
    fn ranks_flac_1644_before_hires_and_mp3_320_and_filters_lowbr_and_partial() {
        let responses = vec![
            // Hi-res 24/96 FLAC -> accepted as Tier 2 (auto-converted to 16/44 on import)
            SlskdSearchResponse {
                username: "hires_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 5_000_000,
                files: make_files(
                    "Music\\Incubus\\Morning View",
                    13,
                    "flac",
                    Some(24),
                    Some(96000),
                    None,
                ),
            },
            // Low-bitrate MP3 128 -> excluded
            SlskdSearchResponse {
                username: "lowbr_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 5_000_000,
                files: make_files(
                    "Music\\Incubus\\Morning View",
                    13,
                    "mp3",
                    None,
                    None,
                    Some(128),
                ),
            },
            // Incomplete partial FLAC (2 tracks out of 13) -> excluded
            SlskdSearchResponse {
                username: "partial_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Music\\Incubus\\Morning View",
                    2,
                    "flac",
                    Some(16),
                    Some(44100),
                    None,
                ),
            },
            // Missing 3 tracks (10 out of 13) -> excluded under strict threshold
            SlskdSearchResponse {
                username: "missing_three_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Music\\Incubus\\Morning View",
                    10,
                    "flac",
                    Some(16),
                    Some(44100),
                    None,
                ),
            },
            // MP3 320 fallback -> Tier 2
            SlskdSearchResponse {
                username: "mp3_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Music\\Incubus\\Morning View [320]",
                    13,
                    "mp3",
                    None,
                    None,
                    Some(320),
                ),
            },
            // FLAC 16/44 with queue -> Tier 1, lower than free slot
            SlskdSearchResponse {
                username: "queued_flac".into(),
                has_free_upload_slot: false,
                queue_length: 12,
                upload_speed: 2_000_000,
                files: make_files(
                    "Shared\\Incubus\\Morning View (2001)",
                    13,
                    "flac",
                    Some(16),
                    Some(44100),
                    None,
                ),
            },
            // FLAC 16/44 with free slot -> #1 winner!
            SlskdSearchResponse {
                username: "fast_flac".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 8_000_000,
                files: make_files(
                    "Shared\\Incubus\\Morning View (2001)",
                    13,
                    "flac",
                    Some(16),
                    Some(44100),
                    None,
                ),
            },
        ];

        let ranked =
            rank_album_candidates(&responses, "Incubus", "Morning View", Some(13), Some(2001));
        assert_eq!(ranked.len(), 4);
        assert_eq!(ranked[0].username, "fast_flac");
        assert_eq!(ranked[0].tier, QualityTier::Flac1644);
        assert!(ranked[0].exact_1644);
        assert_eq!(ranked[1].username, "queued_flac");
        assert_eq!(ranked[1].tier, QualityTier::Flac1644);
        assert_eq!(ranked[2].username, "hires_peer");
        assert_eq!(ranked[2].tier, QualityTier::FlacHiRes);
        assert_eq!(ranked[3].username, "mp3_peer");
        assert_eq!(ranked[3].tier, QualityTier::Mp3320);
    }

    #[test]
    fn strip_parens_matches_remastered_album_titles() {
        let clean = strip_parens("Transa (2012 Remaster)");
        assert_eq!(clean, "Transa");
        let responses = vec![SlskdSearchResponse {
            username: "mpb_peer".into(),
            has_free_upload_slot: true,
            queue_length: 0,
            upload_speed: 5_000_000,
            files: make_files(
                "Music\\Caetano Veloso\\Transa (1972)",
                7,
                "flac",
                Some(16),
                Some(44100),
                None,
            ),
        }];
        let ranked =
            rank_album_candidates(&responses, "Caetano Veloso", &clean, Some(7), Some(1972));
        assert_eq!(ranked.len(), 1);
        assert_eq!(ranked[0].username, "mpb_peer");
    }

    #[test]
    fn self_titled_rejects_other_albums_and_wrong_years() {
        assert!(!path_matches_album(
            "Music\\Evanescence\\Sanctuary (2026)",
            "Evanescence",
            "Evanescence",
            Some(2011)
        ));
        assert!(!path_matches_album(
            "Music\\Evanescence\\2003 - Fallen",
            "Evanescence",
            "Evanescence",
            Some(2011)
        ));
        assert!(!path_matches_album(
            "Music\\Evanescence\\Evanescence (2003)",
            "Evanescence",
            "Evanescence",
            Some(2011)
        ));
        assert!(path_matches_album(
            "Music\\Evanescence\\2011 - Evanescence [FLAC]",
            "Evanescence",
            "Evanescence",
            Some(2011)
        ));
        assert!(path_matches_album(
            "Music\\Evanescence\\Evanescence (Deluxe Edition)\\CD 1",
            "Evanescence",
            "Evanescence",
            Some(2011)
        ));
    }

    #[test]
    fn rejects_live_acoustic_instrumental_unless_requested() {
        assert!(!path_matches_album(
            "Music\\Linkin Park\\2012 - Minutes to Midnight_ Live Around the World",
            "Linkin Park",
            "Minutes to Midnight",
            Some(2007)
        ));
        assert!(!path_matches_album(
            "Music\\Linkin Park\\Live\\Minutes to Midnight",
            "Linkin Park",
            "Minutes to Midnight",
            Some(2007)
        ));
        assert!(path_matches_album(
            "Music\\Linkin Park\\2007 - Minutes to Midnight [FLAC]",
            "Linkin Park",
            "Minutes to Midnight",
            Some(2007)
        ));
        // Whole-word check: "Alive" and "Deliverance" must not be rejected as "live"
        assert!(path_matches_album(
            "Music\\Daft Punk\\2007 - Alive 2007",
            "Daft Punk",
            "Alive 2007",
            Some(2007)
        ));
        assert!(path_matches_album(
            "Music\\Opeth\\2002 - Deliverance",
            "Opeth",
            "Deliverance",
            Some(2002)
        ));
        // Allowed when explicitly requested
        assert!(path_matches_album(
            "Music\\Nirvana\\1994 - MTV Unplugged in New York",
            "Nirvana",
            "MTV Unplugged in New York",
            Some(1994)
        ));
        assert!(path_matches_album(
            "Music\\Legiao Urbana\\1999 - Acustico Ao Vivo",
            "Legiao Urbana",
            "Acustico Ao Vivo",
            Some(1999)
        ));
        // Rejects folders where >= half of track filenames are tagged (Live)
        let live_tracks = vec![SlskdSearchResponse {
            username: "live_tracks_peer".into(),
            has_free_upload_slot: true,
            queue_length: 0,
            upload_speed: 5_000_000,
            files: (1..=4)
                .map(|i| SlskdSearchFile {
                    filename: format!(
                        "Music\\Linkin Park\\Minutes to Midnight\\0{i} - Song {i} (Live).flac"
                    ),
                    size: 20_000_000,
                    bit_depth: Some(16),
                    sample_rate: Some(44100),
                    bit_rate: None,
                    is_locked: false,
                })
                .collect(),
        }];
        let ranked = rank_album_candidates(
            &live_tracks,
            "Linkin Park",
            "Minutes to Midnight",
            Some(4),
            Some(2007),
        );
        assert!(ranked.is_empty());
    }

    #[test]
    fn parses_remote_paths_and_encodes_base64_urls() {
        assert_eq!(
            remote_leaf_dir("shared\\Music\\2014-cavalo\\"),
            Some("2014-cavalo")
        );
        assert_eq!(
            remote_basename("/home/peer/Cavalo/01 - Nada.flac"),
            Some("01 - Nada.flac")
        );
        assert_eq!(
            encode_slskd_file_path("Cavalo (2014)"),
            "Q2F2YWxvICgyMDE0KQ%3D%3D"
        );
    }

    #[test]
    fn supports_ep_and_self_titled_ep_candidates() {
        assert_eq!(
            strip_release_suffix_for_search("Jar of Flies - EP"),
            "Jar of Flies"
        );
        assert_eq!(
            strip_release_suffix_for_search("Them Bones - Single"),
            "Them Bones"
        );
        assert!(path_matches_album(
            "Music\\Deftones\\Deftones (EP)",
            "Deftones",
            "Deftones",
            None
        ));
        assert!(path_matches_album(
            "Music\\Deftones\\Deftones - Single",
            "Deftones",
            "Deftones",
            None
        ));

        let responses = vec![
            SlskdSearchResponse {
                username: "ep_mp3".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Music\\Alice in Chains\\1992 - Sap EP [320]",
                    5,
                    "mp3",
                    None,
                    None,
                    Some(320),
                ),
            },
            SlskdSearchResponse {
                username: "ep_flac".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 4_000_000,
                files: make_files(
                    "Music\\Alice in Chains\\1992 - Sap",
                    5,
                    "flac",
                    Some(16),
                    Some(44100),
                    None,
                ),
            },
        ];
        let ranked =
            rank_album_candidates(&responses, "Alice in Chains", "Sap", Some(5), Some(1992));
        assert_eq!(ranked.len(), 2);
        assert_eq!(ranked[0].username, "ep_flac");
        assert_eq!(ranked[0].tier, QualityTier::Flac1644);
        assert_eq!(ranked[1].username, "ep_mp3");
    }

    #[test]
    fn supports_single_folder_and_loose_track_while_rejecting_anthology_and_variants() {
        let responses = vec![
            // Dedicated single folder -> preferred over loose file at same quality
            SlskdSearchResponse {
                username: "single_folder_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 3_000_000,
                files: vec![SlskdSearchFile {
                    filename: "Music\\Alice in Chains\\1992 - Them Bones\\01 - Them Bones.flac"
                        .into(),
                    size: 20_000_000,
                    bit_depth: Some(16),
                    sample_rate: Some(44100),
                    bit_rate: None,
                    is_locked: false,
                }],
            },
            // Loose matching track inside artist Singles folder -> fallback candidate
            SlskdSearchResponse {
                username: "loose_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: vec![
                    SlskdSearchFile {
                        filename: "Music\\Alice in Chains\\Singles\\01 - Them Bones.flac".into(),
                        size: 20_000_000,
                        bit_depth: Some(16),
                        sample_rate: Some(44100),
                        bit_rate: None,
                        is_locked: false,
                    },
                    SlskdSearchFile {
                        filename: "Music\\Alice in Chains\\Singles\\02 - Them Bones (Live).flac"
                            .into(),
                        size: 20_000_000,
                        bit_depth: Some(16),
                        sample_rate: Some(44100),
                        bit_rate: None,
                        is_locked: false,
                    },
                ],
            },
            // Bloated 20-track anthology folder matching title -> excluded for 1-track single
            SlskdSearchResponse {
                username: "anthology_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Music\\Alice in Chains\\Them Bones Complete Collection",
                    20,
                    "flac",
                    Some(16),
                    Some(44100),
                    None,
                ),
            },
        ];

        let ranked = rank_album_candidates(
            &responses,
            "Alice in Chains",
            "Them Bones",
            Some(1),
            Some(1992),
        );
        assert_eq!(ranked.len(), 2);
        assert_eq!(ranked[0].username, "single_folder_peer");
        assert!(ranked[0].is_dedicated_folder);
        assert_eq!(ranked[1].username, "loose_peer");
        assert!(!ranked[1].is_dedicated_folder);
        assert_eq!(ranked[1].directory, "Music\\Alice in Chains\\Singles");
        assert_eq!(ranked[1].files.len(), 1);
    }

    #[test]
    fn preserves_processing_jobs_and_fails_interrupted_downloads_on_startup() {
        let store = SessionStore::in_memory().unwrap();
        let make_job = |id: &str, status: DownloadJobStatus| DownloadJob {
            id: id.into(),
            artist: "Test Artist".into(),
            album: "Test Album".into(),
            year: Some(2020),
            mbid: None,
            cover_url: None,
            status,
            status_detail: "ok".into(),
            quality_label: Some("FLAC 16/44".into()),
            current_peer: None,
            attempt: 1,
            total_candidates: 1,
            completed_tracks: 10,
            total_tracks: 10,
            percent: 100,
            navidrome_album_id: None,
            error: None,
            created_at_ms: 1,
            updated_at_ms: 1,
        };
        store.save_download_job(&make_job("job-proc", DownloadJobStatus::Processing));
        store.save_download_job(&make_job("job-dl", DownloadJobStatus::Downloading));
        store.save_download_job(&make_job("job-search", DownloadJobStatus::Searching));

        let subsonic = OpenSubsonicClient::new("http://127.0.0.1:4533", "u", "p").unwrap();
        let mgr = SlskdManager::new(None, None, store, subsonic);
        let jobs = mgr.state().jobs;
        let status_of = |id: &str| jobs.iter().find(|j| j.id == id).map(|j| j.status);
        assert_eq!(status_of("job-proc"), Some(DownloadJobStatus::Processing));
        assert_eq!(status_of("job-dl"), Some(DownloadJobStatus::Failed));
        assert_eq!(status_of("job-search"), Some(DownloadJobStatus::Failed));
    }

    #[test]
    fn falls_back_to_standard_lp_track_count_for_rare_albums() {
        let responses = vec![
            SlskdSearchResponse {
                username: "mp3_128_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Nenhum de Nos\\1987 - Nenhum De Nós",
                    10,
                    "mp3",
                    None,
                    None,
                    Some(128),
                ),
            },
            SlskdSearchResponse {
                username: "partial_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 9_000_000,
                files: make_files(
                    "Nenhum de Nos\\1987 - Nenhum De Nós",
                    2,
                    "mp3",
                    None,
                    None,
                    Some(320),
                ),
            },
            SlskdSearchResponse {
                username: "mp3_192_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 3_000_000,
                files: make_files(
                    "Nenhum de Nos\\1987 - Nenhum De Nós",
                    10,
                    "mp3",
                    None,
                    None,
                    Some(192),
                ),
            },
            SlskdSearchResponse {
                username: "mp3_320_peer".into(),
                has_free_upload_slot: true,
                queue_length: 0,
                upload_speed: 1_000_000,
                files: make_files(
                    "music\\[1987] Nenhum De Nós",
                    10,
                    "mp3",
                    None,
                    None,
                    Some(320),
                ),
            },
        ];

        let ranked = rank_album_candidates(
            &responses,
            "Nenhum De Nós",
            "Nenhum De Nós",
            Some(14),
            Some(1987),
        );
        assert_eq!(ranked.len(), 1);
        assert_eq!(ranked[0].username, "mp3_320_peer");
        assert_eq!(ranked[0].tier, QualityTier::Mp3320);
    }
}

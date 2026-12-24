use std::collections::{BTreeMap, BTreeSet, HashMap, HashSet};
use std::path::{Component, Path, PathBuf};
use std::sync::Mutex;
use std::time::{Duration, Instant};

use futures_util::future::join_all;
use lofty::config::WriteOptions;
use lofty::file::{AudioFile, TaggedFileExt};
use lofty::probe::Probe;
use lofty::tag::{ItemKey, ItemValue, Tag, TagItem};
use sarau_core::{AlbumListKind, Genre, OpenSubsonicClient, TrackFilePath};
use serde::{Deserialize, Serialize};
use tracing::{info, warn};

use crate::store::SessionStore;

const SETTING_KEY: &str = "genre_hierarchy_v1";
const EXPORT_FILENAME: &str = "genre_hierarchy.json";
const SCAN_WAIT_TIMEOUT: Duration = Duration::from_secs(10);
const SCAN_POLL_INTERVAL: Duration = Duration::from_millis(350);

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct GenreHierarchyData {
    #[serde(default)]
    pub parent_map: BTreeMap<String, String>,
    #[serde(default)]
    pub custom_genres: BTreeSet<String>,
    #[serde(default)]
    pub locked_albums: BTreeSet<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct GenreTreeNode {
    pub name: String,
    pub parent: Option<String>,
    pub depth: usize,
    pub album_count: u32,
    pub song_count: u32,
    pub children: Vec<GenreTreeNode>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct GenreFlatItem {
    pub name: String,
    pub parent: Option<String>,
    pub ancestors: Vec<String>,
    pub depth: usize,
    pub album_count: u32,
    pub song_count: u32,
    pub child_count: usize,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct GenreHierarchyResponse {
    pub tag_editing_enabled: bool,
    pub roots: Vec<GenreTreeNode>,
    pub flat: Vec<GenreFlatItem>,
    pub parent_map: BTreeMap<String, String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct EditGenresRequest {
    #[serde(default)]
    pub genres: Vec<String>,
    #[serde(default = "default_true")]
    pub expand_ancestors: bool,
    #[serde(default)]
    pub mode: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct SetGenreParentRequest {
    pub genre: String,
    #[serde(default)]
    pub parent: Option<String>,
    #[serde(default)]
    pub propagate_to_files: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct RenameGenreRequest {
    pub from: String,
    pub to: String,
    #[serde(default = "default_true")]
    pub expand_ancestors: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct RemoveGenreRequest {
    pub genre: String,
    #[serde(default)]
    pub remove_from_files: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GenreWriteResult {
    pub updated_files: usize,
    pub updated_albums: usize,
    pub failed_files: usize,
    pub applied_genres: Vec<String>,
    pub leaf_genres: Vec<String>,
    pub scan_triggered: bool,
    pub scan_completed: bool,
}

pub fn default_parent_map() -> BTreeMap<String, String> {
    const PAIRS: &[(&str, &str)] = &[
        // Rock tree
        ("Alternative Rock", "Rock"),
        ("Indie Rock", "Alternative Rock"),
        ("Stoner Rock", "Alternative Rock"),
        ("Heavy Psych", "Stoner Rock"),
        ("Grunge", "Alternative Rock"),
        ("Slacker Rock", "Alternative Rock"),
        ("Post-Punk", "Alternative Rock"),
        ("Gothic Rock", "Post-Punk"),
        ("New Wave", "Post-Punk"),
        ("Post-Hardcore", "Alternative Rock"),
        ("Emo", "Alternative Rock"),
        ("Post-Rock", "Alternative Rock"),
        ("Classic Rock", "Rock"),
        ("Hard Rock", "Rock"),
        ("Pop Rock", "Rock"),
        ("Progressive Rock", "Rock"),
        ("Folk Rock", "Rock"),
        ("Funk Rock", "Rock"),
        ("Glam Rock", "Rock"),
        ("Blues Rock", "Rock"),
        // Metal tree
        ("Alternative Metal", "Metal"),
        ("Nu Metal", "Alternative Metal"),
        ("Metalcore", "Alternative Metal"),
        ("Mathcore", "Metalcore"),
        ("Deathcore", "Metalcore"),
        ("Rap Rock", "Alternative Metal"),
        ("Funk Metal", "Alternative Metal"),
        ("Heavy Metal", "Metal"),
        ("Thrash Metal", "Metal"),
        ("Black Metal", "Metal"),
        ("Doom Metal", "Metal"),
        ("Stoner Metal", "Doom Metal"),
        ("Sludge Metal", "Doom Metal"),
        ("Atmospheric Sludge Metal", "Sludge Metal"),
        ("Grindcore", "Metal"),
        // Punk tree
        ("Punk Rock", "Punk"),
        ("Hardcore Punk", "Punk"),
        ("Jazz-Punk", "Punk"),
        ("Riot Grrrl", "Punk"),
        ("Ska", "Punk"),
        // MPB / Brazilian tree
        ("Samba-Rock", "MPB"),
        ("Samba", "MPB"),
        ("Manguebeat", "MPB"),
        ("Tropicália", "MPB"),
        ("Afoxé", "MPB"),
        // Pop / Country / Folk
        ("Synth-Pop", "Pop"),
        ("Emo Pop", "Pop"),
        ("Alt-Country", "Country"),
        ("Singer-Songwriter", "Folk"),
        // Electronic / Ambient / Soundtrack
        ("Breakcore", "Electronic"),
        ("Drum & Bass", "Electronic"),
        ("Techno", "Electronic"),
        ("Dance", "Electronic"),
        ("House", "Electronic"),
        ("IDM", "Electronic"),
        ("Industrial", "Electronic"),
        ("Dark Ambient", "Ambient"),
        ("Musical", "Soundtrack"),
    ];
    PAIRS
        .iter()
        .map(|(child, parent)| ((*child).to_owned(), (*parent).to_owned()))
        .collect()
}

pub struct GenreService {
    music_dir: Option<PathBuf>,
    data_dir: PathBuf,
    store: SessionStore,
    state: Mutex<GenreHierarchyData>,
}

impl GenreService {
    pub fn new(music_dir: Option<PathBuf>, data_dir: PathBuf, store: SessionStore) -> Self {
        let initial = match store.get_setting(SETTING_KEY) {
            Ok(Some(raw)) => match serde_json::from_str::<GenreHierarchyData>(&raw) {
                Ok(parsed) => parsed,
                Err(err) => {
                    warn!(error = %err, "failed to parse genre hierarchy setting; seeding defaults");
                    GenreHierarchyData {
                        parent_map: default_parent_map(),
                        custom_genres: BTreeSet::new(),
                        locked_albums: BTreeSet::new(),
                    }
                }
            },
            _ => {
                let seeded = GenreHierarchyData {
                    parent_map: default_parent_map(),
                    custom_genres: BTreeSet::new(),
                    locked_albums: BTreeSet::new(),
                };
                if let Ok(json) = serde_json::to_string(&seeded) {
                    let _ = store.set_setting(SETTING_KEY, &json);
                }
                seeded
            }
        };

        let svc = Self {
            music_dir,
            data_dir,
            store,
            state: Mutex::new(initial),
        };
        svc.export_snapshot_best_effort();
        svc
    }

    pub fn is_tag_editing_enabled(&self) -> bool {
        self.music_dir.is_some()
    }

    fn snapshot(&self) -> GenreHierarchyData {
        self.state.lock().expect("genre mutex poisoned").clone()
    }

    fn persist_and_export(&self, data: &GenreHierarchyData) -> Result<(), String> {
        let json = serde_json::to_string(data).map_err(|e| e.to_string())?;
        self.store
            .set_setting(SETTING_KEY, &json)
            .map_err(|e| e.to_string())?;
        self.write_export_file(data)?;
        Ok(())
    }

    fn export_snapshot_best_effort(&self) {
        let data = self.snapshot();
        if let Err(err) = self.write_export_file(&data) {
            warn!(error = %err, "failed to export genre_hierarchy.json");
        }
    }

    fn write_export_file(&self, data: &GenreHierarchyData) -> Result<(), String> {
        std::fs::create_dir_all(&self.data_dir).map_err(|e| e.to_string())?;
        let final_path = self.data_dir.join(EXPORT_FILENAME);
        let tmp_path = self.data_dir.join(format!("{EXPORT_FILENAME}.tmp"));
        let pretty = serde_json::to_string_pretty(data).map_err(|e| e.to_string())?;
        std::fs::write(&tmp_path, pretty).map_err(|e| e.to_string())?;
        std::fs::rename(&tmp_path, &final_path).map_err(|e| e.to_string())?;
        Ok(())
    }

    fn require_music_dir(&self) -> Result<PathBuf, String> {
        self.music_dir.clone().ok_or_else(|| {
            "Edição direta de tags desabilitada: monte a pasta de músicas em SARAU_MUSIC_DIR"
                .to_owned()
        })
    }

    fn lock_album_dirs(&self, rel_paths: &[String]) {
        let mut guard = self.state.lock().expect("genre mutex poisoned");
        let mut changed = false;
        for rel in rel_paths {
            if let Some(dir) = parent_rel_dir(rel) {
                if guard.locked_albums.insert(dir) {
                    changed = true;
                }
            }
        }
        if changed {
            let clone = guard.clone();
            drop(guard);
            if let Err(err) = self.persist_and_export(&clone) {
                warn!(error = %err, "failed to persist locked albums");
            }
        }
    }

    pub fn descendants_of(&self, genre: &str) -> Vec<String> {
        let data = self.snapshot();
        descendants_of(genre, &data.parent_map)
    }

    pub async fn get_tree(
        &self,
        subsonic: &OpenSubsonicClient,
    ) -> Result<GenreHierarchyResponse, String> {
        let live_genres = subsonic.get_genres().await.map_err(|e| e.to_string())?;
        let data = self.snapshot();
        Ok(build_tree(
            &live_genres,
            &data,
            self.is_tag_editing_enabled(),
        ))
    }

    pub async fn edit_album_genres(
        &self,
        subsonic: &OpenSubsonicClient,
        album_id: &str,
        req: EditGenresRequest,
    ) -> Result<GenreWriteResult, String> {
        let music_dir = self.require_music_dir()?;
        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let data = self.snapshot();
        let leaves = normalize_genre_list(&req.genres, &live_genres, &data.parent_map);
        let final_genres = if req.expand_ancestors {
            expand_with_ancestors(&leaves, &data.parent_map, &live_genres)
        } else {
            leaves.clone()
        };

        let tracks = subsonic
            .get_album_file_paths(album_id)
            .await
            .map_err(|e| e.to_string())?;
        if tracks.is_empty() {
            return Err("Nenhum arquivo encontrado para este álbum no Navidrome".into());
        }

        let writes: Vec<(PathBuf, Vec<String>, String)> = tracks
            .iter()
            .filter_map(|t| match resolve_safe_music_path(&music_dir, &t.path) {
                Ok(p) => Some((p, final_genres.clone(), t.path.clone())),
                Err(err) => {
                    warn!(path = %t.path, error = %err, "rejected unsafe audio path");
                    None
                }
            })
            .collect();
        let skipped = tracks.len().saturating_sub(writes.len());
        let (updated_files, failed_writes, updated_rel_paths) = run_batch_writes(writes).await;
        let failed_files = skipped + failed_writes;

        if updated_files > 0 {
            self.lock_album_dirs(&updated_rel_paths);
        }
        let (scan_triggered, scan_completed) = if updated_files > 0 {
            trigger_and_wait_scan(subsonic).await
        } else {
            (false, false)
        };

        info!(
            album_id = %album_id,
            updated_files,
            failed_files,
            genres = ?final_genres,
            "updated album genre tags on disk"
        );

        Ok(GenreWriteResult {
            updated_files,
            updated_albums: usize::from(updated_files > 0),
            failed_files,
            applied_genres: final_genres,
            leaf_genres: leaves,
            scan_triggered,
            scan_completed,
        })
    }

    pub async fn edit_track_genres(
        &self,
        subsonic: &OpenSubsonicClient,
        track_id: &str,
        req: EditGenresRequest,
    ) -> Result<GenreWriteResult, String> {
        let music_dir = self.require_music_dir()?;
        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let data = self.snapshot();
        let leaves = normalize_genre_list(&req.genres, &live_genres, &data.parent_map);
        let final_genres = if req.expand_ancestors {
            expand_with_ancestors(&leaves, &data.parent_map, &live_genres)
        } else {
            leaves.clone()
        };

        let Some(track) = subsonic
            .get_song_file_path(track_id)
            .await
            .map_err(|e| e.to_string())?
        else {
            return Err("Arquivo da faixa não encontrado no Navidrome".into());
        };

        let full_path = resolve_safe_music_path(&music_dir, &track.path)?;
        let write_path = full_path.clone();
        let write_genres = final_genres.clone();
        let res =
            tokio::task::spawn_blocking(move || write_genres_to_file(&write_path, &write_genres))
                .await
                .map_err(|e| e.to_string())?;
        res?;

        self.lock_album_dirs(std::slice::from_ref(&track.path));
        let (scan_triggered, scan_completed) = trigger_and_wait_scan(subsonic).await;

        Ok(GenreWriteResult {
            updated_files: 1,
            updated_albums: 1,
            failed_files: 0,
            applied_genres: final_genres,
            leaf_genres: leaves,
            scan_triggered,
            scan_completed,
        })
    }

    pub async fn edit_artist_genres(
        &self,
        subsonic: &OpenSubsonicClient,
        artist_id: &str,
        req: EditGenresRequest,
    ) -> Result<GenreWriteResult, String> {
        let music_dir = self.require_music_dir()?;
        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let data = self.snapshot();
        let requested_leaves = normalize_genre_list(&req.genres, &live_genres, &data.parent_map);
        let add_mode = req.mode.as_deref() == Some("add");

        let detail = subsonic
            .get_artist(artist_id)
            .await
            .map_err(|e| e.to_string())?;
        let album_tracks = join_all(
            detail
                .albums
                .iter()
                .map(|a| subsonic.get_album_file_paths(&a.id)),
        )
        .await;

        let mut writes = Vec::new();
        let mut skipped = 0usize;
        let mut albums_touched = HashSet::new();
        for (album, res) in detail.albums.iter().zip(album_tracks) {
            let Ok(tracks) = res else {
                continue;
            };
            for t in tracks {
                let target_genres = if add_mode {
                    let mut merged = t.genres.clone();
                    for g in &requested_leaves {
                        if !merged.iter().any(|x| x.eq_ignore_ascii_case(g)) {
                            merged.push(g.clone());
                        }
                    }
                    if req.expand_ancestors {
                        expand_with_ancestors(&merged, &data.parent_map, &live_genres)
                    } else {
                        merged
                    }
                } else if req.expand_ancestors {
                    expand_with_ancestors(&requested_leaves, &data.parent_map, &live_genres)
                } else {
                    requested_leaves.clone()
                };

                match resolve_safe_music_path(&music_dir, &t.path) {
                    Ok(p) => {
                        albums_touched.insert(album.id.clone());
                        writes.push((p, target_genres, t.path));
                    }
                    Err(err) => {
                        warn!(path = %t.path, error = %err, "rejected unsafe audio path");
                        skipped += 1;
                    }
                }
            }
        }

        let (updated_files, failed_writes, updated_rel_paths) = run_batch_writes(writes).await;
        if updated_files > 0 {
            self.lock_album_dirs(&updated_rel_paths);
        }
        let (scan_triggered, scan_completed) = if updated_files > 0 {
            trigger_and_wait_scan(subsonic).await
        } else {
            (false, false)
        };

        let applied = if req.expand_ancestors {
            expand_with_ancestors(&requested_leaves, &data.parent_map, &live_genres)
        } else {
            requested_leaves.clone()
        };

        Ok(GenreWriteResult {
            updated_files,
            updated_albums: if updated_files > 0 {
                albums_touched.len()
            } else {
                0
            },
            failed_files: skipped + failed_writes,
            applied_genres: applied,
            leaf_genres: requested_leaves,
            scan_triggered,
            scan_completed,
        })
    }

    pub async fn set_genre_parent(
        &self,
        subsonic: &OpenSubsonicClient,
        req: SetGenreParentRequest,
    ) -> Result<(GenreHierarchyResponse, Option<GenreWriteResult>), String> {
        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let raw_genre = req.genre.trim();
        if raw_genre.is_empty() {
            return Err("Nome do gênero é obrigatório".into());
        }
        let raw_parent = req
            .parent
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty());

        let (old_ancestors, new_data, canonical_genre) = {
            let mut guard = self.state.lock().expect("genre mutex poisoned");
            let canonical_genre =
                resolve_canonical_case(raw_genre, &live_genres, &guard.parent_map);
            let old_ancestors = ancestors_of(&canonical_genre, &guard.parent_map);

            let canonical_parent =
                raw_parent.map(|p| resolve_canonical_case(p, &live_genres, &guard.parent_map));

            if let Some(ref p) = canonical_parent {
                if would_create_cycle(&guard.parent_map, &canonical_genre, p) {
                    return Err(format!(
                        "Não é possível colocar \"{canonical_genre}\" dentro de \"{p}\" (criaria um ciclo)"
                    ));
                }
            }

            // Remove any existing case-insensitive key for canonical_genre first.
            let old_keys: Vec<String> = guard
                .parent_map
                .keys()
                .filter(|k| k.eq_ignore_ascii_case(&canonical_genre))
                .cloned()
                .collect();
            for k in old_keys {
                guard.parent_map.remove(&k);
            }

            guard.custom_genres.insert(canonical_genre.clone());
            if let Some(parent_name) = canonical_parent {
                guard.custom_genres.insert(parent_name.clone());
                guard
                    .parent_map
                    .insert(canonical_genre.clone(), parent_name);
            }

            let cloned = guard.clone();
            drop(guard);
            self.persist_and_export(&cloned)?;
            (old_ancestors, cloned, canonical_genre)
        };

        let mut write_result = None;
        if req.propagate_to_files && self.is_tag_editing_enabled() {
            let music_dir = self.require_music_dir()?;
            let mut target_names = vec![canonical_genre.clone()];
            target_names.extend(descendants_of(&canonical_genre, &new_data.parent_map));
            let tracks = fetch_tracks_for_genres(subsonic, &target_names).await;

            let old_anc_lower: HashSet<String> =
                old_ancestors.iter().map(|s| s.to_lowercase()).collect();
            let mut writes = Vec::new();
            let mut album_dirs = HashSet::new();
            for t in tracks {
                let mut leaves = extract_leaf_genres(&t.genres, &new_data.parent_map);
                // Drop stale ancestors that belonged only to the previous parent chain
                // unless still explicitly needed as a leaf.
                leaves.retain(|g| {
                    !old_anc_lower.contains(&g.to_lowercase())
                        || g.eq_ignore_ascii_case(&canonical_genre)
                });
                if leaves.is_empty() {
                    leaves = t.genres.clone();
                }
                let updated = expand_with_ancestors(&leaves, &new_data.parent_map, &live_genres);
                if same_genre_set(&t.genres, &updated) {
                    continue;
                }
                if let Ok(p) = resolve_safe_music_path(&music_dir, &t.path) {
                    if let Some(dir) = parent_rel_dir(&t.path) {
                        album_dirs.insert(dir);
                    }
                    writes.push((p, updated, t.path));
                }
            }
            let (updated_files, failed_files, updated_rel_paths) = run_batch_writes(writes).await;
            if updated_files > 0 {
                self.lock_album_dirs(&updated_rel_paths);
            }
            let (scan_triggered, scan_completed) = if updated_files > 0 {
                trigger_and_wait_scan(subsonic).await
            } else {
                (false, false)
            };
            write_result = Some(GenreWriteResult {
                updated_files,
                updated_albums: if updated_files > 0 {
                    album_dirs.len()
                } else {
                    0
                },
                failed_files,
                applied_genres: expand_with_ancestors(
                    std::slice::from_ref(&canonical_genre),
                    &new_data.parent_map,
                    &live_genres,
                ),
                leaf_genres: vec![canonical_genre],
                scan_triggered,
                scan_completed,
            });
        }

        let updated_live = subsonic.get_genres().await.unwrap_or(live_genres);
        let tree = build_tree(&updated_live, &new_data, self.is_tag_editing_enabled());
        Ok((tree, write_result))
    }

    pub async fn rename_or_merge_genre(
        &self,
        subsonic: &OpenSubsonicClient,
        req: RenameGenreRequest,
    ) -> Result<(GenreHierarchyResponse, GenreWriteResult), String> {
        let from_trim = req.from.trim();
        let to_trim = req.to.trim();
        if from_trim.is_empty() || to_trim.is_empty() {
            return Err("Os nomes de origem e destino são obrigatórios".into());
        }
        if from_trim == to_trim {
            return Err("O novo nome é igual ao atual".into());
        }

        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let (canonical_from, canonical_to, new_data) = {
            let mut guard = self.state.lock().expect("genre mutex poisoned");
            let from_c = resolve_canonical_case(from_trim, &live_genres, &guard.parent_map);
            let to_c = if from_trim.eq_ignore_ascii_case(to_trim) {
                to_trim.to_owned()
            } else {
                resolve_canonical_case(to_trim, &live_genres, &guard.parent_map)
            };

            let old_parent = guard
                .parent_map
                .iter()
                .find(|(k, _)| k.eq_ignore_ascii_case(&from_c))
                .map(|(_, v)| v.clone());

            let mut updated_map = BTreeMap::new();
            for (k, v) in &guard.parent_map {
                if k.eq_ignore_ascii_case(&from_c) {
                    continue;
                }
                let next_parent = if v.eq_ignore_ascii_case(&from_c) {
                    to_c.clone()
                } else {
                    v.clone()
                };
                if !k.eq_ignore_ascii_case(&next_parent) {
                    updated_map.insert(k.clone(), next_parent);
                }
            }
            if !updated_map.keys().any(|k| k.eq_ignore_ascii_case(&to_c)) {
                if let Some(p) = old_parent {
                    if !p.eq_ignore_ascii_case(&to_c)
                        && !would_create_cycle(&updated_map, &to_c, &p)
                    {
                        updated_map.insert(to_c.clone(), p);
                    }
                }
            }
            guard.parent_map = updated_map;
            guard
                .custom_genres
                .retain(|g| !g.eq_ignore_ascii_case(&from_c));
            guard.custom_genres.insert(to_c.clone());

            let cloned = guard.clone();
            drop(guard);
            self.persist_and_export(&cloned)?;
            (from_c, to_c, cloned)
        };

        let mut updated_files = 0usize;
        let mut failed_files = 0usize;
        let mut updated_albums = 0usize;
        let mut scan_triggered = false;
        let mut scan_completed = false;

        if self.is_tag_editing_enabled() {
            let music_dir = self.require_music_dir()?;
            let tracks =
                fetch_tracks_for_genres(subsonic, std::slice::from_ref(&canonical_from)).await;
            let mut writes = Vec::new();
            let mut album_dirs = HashSet::new();
            for t in tracks {
                let mut replaced = Vec::new();
                let mut seen = HashSet::new();
                for g in &t.genres {
                    let next = if g.eq_ignore_ascii_case(&canonical_from) {
                        canonical_to.clone()
                    } else {
                        g.clone()
                    };
                    if seen.insert(next.to_lowercase()) {
                        replaced.push(next);
                    }
                }
                let final_g = if req.expand_ancestors {
                    expand_with_ancestors(&replaced, &new_data.parent_map, &live_genres)
                } else {
                    replaced
                };
                if let Ok(p) = resolve_safe_music_path(&music_dir, &t.path) {
                    if let Some(dir) = parent_rel_dir(&t.path) {
                        album_dirs.insert(dir);
                    }
                    writes.push((p, final_g, t.path));
                }
            }
            let (u, f, rels) = run_batch_writes(writes).await;
            updated_files = u;
            failed_files = f;
            if updated_files > 0 {
                updated_albums = album_dirs.len();
                self.lock_album_dirs(&rels);
                let (st, sc) = trigger_and_wait_scan(subsonic).await;
                scan_triggered = st;
                scan_completed = sc;
            }
        }

        let updated_live = subsonic.get_genres().await.unwrap_or(live_genres);
        let tree = build_tree(&updated_live, &new_data, self.is_tag_editing_enabled());
        let result = GenreWriteResult {
            updated_files,
            updated_albums,
            failed_files,
            applied_genres: vec![canonical_to.clone()],
            leaf_genres: vec![canonical_to],
            scan_triggered,
            scan_completed,
        };
        Ok((tree, result))
    }

    pub async fn remove_genre(
        &self,
        subsonic: &OpenSubsonicClient,
        req: RemoveGenreRequest,
    ) -> Result<(GenreHierarchyResponse, GenreWriteResult), String> {
        let target_trim = req.genre.trim();
        if target_trim.is_empty() {
            return Err("Nome do gênero é obrigatório".into());
        }

        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let (canonical_target, new_data) = {
            let mut guard = self.state.lock().expect("genre mutex poisoned");
            let canonical = resolve_canonical_case(target_trim, &live_genres, &guard.parent_map);
            let former_parent = guard
                .parent_map
                .iter()
                .find(|(k, _)| k.eq_ignore_ascii_case(&canonical))
                .map(|(_, v)| v.clone());

            let mut updated_map = BTreeMap::new();
            for (k, v) in &guard.parent_map {
                if k.eq_ignore_ascii_case(&canonical) {
                    continue;
                }
                if v.eq_ignore_ascii_case(&canonical) {
                    if let Some(ref fp) = former_parent {
                        if !k.eq_ignore_ascii_case(fp) {
                            updated_map.insert(k.clone(), fp.clone());
                        }
                    }
                    // else: child becomes root
                } else {
                    updated_map.insert(k.clone(), v.clone());
                }
            }
            guard.parent_map = updated_map;
            guard
                .custom_genres
                .retain(|g| !g.eq_ignore_ascii_case(&canonical));

            let cloned = guard.clone();
            drop(guard);
            self.persist_and_export(&cloned)?;
            (canonical, cloned)
        };

        let mut updated_files = 0usize;
        let mut failed_files = 0usize;
        let mut updated_albums = 0usize;
        let mut scan_triggered = false;
        let mut scan_completed = false;

        if req.remove_from_files && self.is_tag_editing_enabled() {
            let music_dir = self.require_music_dir()?;
            let tracks =
                fetch_tracks_for_genres(subsonic, std::slice::from_ref(&canonical_target)).await;
            let mut writes = Vec::new();
            let mut album_dirs = HashSet::new();
            for t in tracks {
                let remaining: Vec<String> = t
                    .genres
                    .into_iter()
                    .filter(|g| !g.eq_ignore_ascii_case(&canonical_target))
                    .collect();
                if let Ok(p) = resolve_safe_music_path(&music_dir, &t.path) {
                    if let Some(dir) = parent_rel_dir(&t.path) {
                        album_dirs.insert(dir);
                    }
                    writes.push((p, remaining, t.path));
                }
            }
            let (u, f, rels) = run_batch_writes(writes).await;
            updated_files = u;
            failed_files = f;
            if updated_files > 0 {
                updated_albums = album_dirs.len();
                self.lock_album_dirs(&rels);
                let (st, sc) = trigger_and_wait_scan(subsonic).await;
                scan_triggered = st;
                scan_completed = sc;
            }
        }

        let updated_live = subsonic.get_genres().await.unwrap_or(live_genres);
        let tree = build_tree(&updated_live, &new_data, self.is_tag_editing_enabled());
        let result = GenreWriteResult {
            updated_files,
            updated_albums,
            failed_files,
            applied_genres: Vec::new(),
            leaf_genres: Vec::new(),
            scan_triggered,
            scan_completed,
        };
        Ok((tree, result))
    }

    pub async fn sync_hierarchy_to_files(
        &self,
        subsonic: &OpenSubsonicClient,
    ) -> Result<(GenreHierarchyResponse, GenreWriteResult), String> {
        let music_dir = self.require_music_dir()?;
        let live_genres = subsonic.get_genres().await.unwrap_or_default();
        let data = self.snapshot();

        let child_genres: Vec<String> = data.parent_map.keys().cloned().collect();
        let tracks = fetch_tracks_for_genres(subsonic, &child_genres).await;
        let mut writes = Vec::new();
        let mut album_dirs = HashSet::new();
        for t in tracks {
            let expanded = expand_with_ancestors(&t.genres, &data.parent_map, &live_genres);
            if same_genre_set(&t.genres, &expanded) {
                continue;
            }
            if let Ok(p) = resolve_safe_music_path(&music_dir, &t.path) {
                if let Some(dir) = parent_rel_dir(&t.path) {
                    album_dirs.insert(dir);
                }
                writes.push((p, expanded, t.path));
            }
        }

        let (updated_files, failed_files, _) = run_batch_writes(writes).await;
        let (scan_triggered, scan_completed) = if updated_files > 0 {
            trigger_and_wait_scan(subsonic).await
        } else {
            (false, false)
        };

        let updated_live = subsonic.get_genres().await.unwrap_or(live_genres);
        let tree = build_tree(&updated_live, &data, self.is_tag_editing_enabled());
        let result = GenreWriteResult {
            updated_files,
            updated_albums: if updated_files > 0 {
                album_dirs.len()
            } else {
                0
            },
            failed_files,
            applied_genres: Vec::new(),
            leaf_genres: Vec::new(),
            scan_triggered,
            scan_completed,
        };
        Ok((tree, result))
    }
}

fn parent_rel_dir(rel_path: &str) -> Option<String> {
    let normalized = rel_path.replace('\\', "/");
    let trimmed = normalized.trim_start_matches('/');
    let (dir, _) = trimmed.rsplit_once('/')?;
    if dir.is_empty() {
        None
    } else {
        Some(dir.to_owned())
    }
}

fn same_genre_set(a: &[String], b: &[String]) -> bool {
    let sa: HashSet<String> = a.iter().map(|s| s.to_lowercase()).collect();
    let sb: HashSet<String> = b.iter().map(|s| s.to_lowercase()).collect();
    sa == sb
}

fn resolve_canonical_case(
    name: &str,
    live_genres: &[Genre],
    parent_map: &BTreeMap<String, String>,
) -> String {
    let trimmed = name.trim();
    if let Some(live) = live_genres
        .iter()
        .find(|g| g.name.eq_ignore_ascii_case(trimmed))
    {
        return live.name.clone();
    }
    for (k, v) in parent_map {
        if k.eq_ignore_ascii_case(trimmed) {
            return k.clone();
        }
        if v.eq_ignore_ascii_case(trimmed) {
            return v.clone();
        }
    }
    trimmed.to_owned()
}

fn normalize_genre_list(
    raw: &[String],
    live_genres: &[Genre],
    parent_map: &BTreeMap<String, String>,
) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for item in raw {
        for part in item.split([';', ',']) {
            let trimmed = part.trim();
            if trimmed.is_empty() {
                continue;
            }
            let canon = resolve_canonical_case(trimmed, live_genres, parent_map);
            if seen.insert(canon.to_lowercase()) {
                out.push(canon);
            }
        }
    }
    out
}

pub fn lookup_parent<'a>(genre: &str, parent_map: &'a BTreeMap<String, String>) -> Option<&'a str> {
    parent_map
        .iter()
        .find(|(k, _)| k.eq_ignore_ascii_case(genre))
        .map(|(_, v)| v.as_str())
}

pub fn would_create_cycle(
    parent_map: &BTreeMap<String, String>,
    child: &str,
    candidate_parent: &str,
) -> bool {
    if child.eq_ignore_ascii_case(candidate_parent) {
        return true;
    }
    let mut visited = HashSet::new();
    let mut cur = Some(candidate_parent);
    while let Some(node) = cur {
        if node.eq_ignore_ascii_case(child) {
            return true;
        }
        if !visited.insert(node.to_lowercase()) {
            break;
        }
        cur = lookup_parent(node, parent_map);
    }
    false
}

/// Returns ancestors ordered from root down to immediate parent.
pub fn ancestors_of(genre: &str, parent_map: &BTreeMap<String, String>) -> Vec<String> {
    let mut chain = Vec::new();
    let mut visited = HashSet::new();
    visited.insert(genre.to_lowercase());
    let mut cur = lookup_parent(genre, parent_map);
    while let Some(p) = cur {
        let key = p.to_lowercase();
        if !visited.insert(key) {
            break;
        }
        chain.push(p.to_owned());
        cur = lookup_parent(p, parent_map);
    }
    chain.reverse();
    chain
}

/// Returns all descendant genre names (excluding `genre` itself).
pub fn descendants_of(genre: &str, parent_map: &BTreeMap<String, String>) -> Vec<String> {
    let mut result = Vec::new();
    let mut visited = HashSet::new();
    visited.insert(genre.to_lowercase());
    let mut queue = vec![genre.to_owned()];
    while let Some(current) = queue.pop() {
        for (child, parent) in parent_map {
            if parent.eq_ignore_ascii_case(&current) && visited.insert(child.to_lowercase()) {
                result.push(child.clone());
                queue.push(child.clone());
            }
        }
    }
    result
}

pub fn expand_with_ancestors(
    leaves: &[String],
    parent_map: &BTreeMap<String, String>,
    live_genres: &[Genre],
) -> Vec<String> {
    let mut seen = HashSet::new();
    let mut out = Vec::new();
    for leaf in leaves {
        let canon = resolve_canonical_case(leaf, live_genres, parent_map);
        for anc in ancestors_of(&canon, parent_map) {
            let anc_canon = resolve_canonical_case(&anc, live_genres, parent_map);
            if seen.insert(anc_canon.to_lowercase()) {
                out.push(anc_canon);
            }
        }
        if seen.insert(canon.to_lowercase()) {
            out.push(canon);
        }
    }
    out
}

pub fn extract_leaf_genres(
    all_genres: &[String],
    parent_map: &BTreeMap<String, String>,
) -> Vec<String> {
    let mut implied = HashSet::new();
    for g in all_genres {
        for anc in ancestors_of(g, parent_map) {
            implied.insert(anc.to_lowercase());
        }
    }
    let leaves: Vec<String> = all_genres
        .iter()
        .filter(|g| !implied.contains(&g.to_lowercase()))
        .cloned()
        .collect();
    if leaves.is_empty() {
        all_genres.to_vec()
    } else {
        leaves
    }
}

pub fn build_tree(
    live_genres: &[Genre],
    data: &GenreHierarchyData,
    tag_editing_enabled: bool,
) -> GenreHierarchyResponse {
    // Merge all canonical genre names (lowercase -> (display_name, album_count, song_count))
    let mut nodes: HashMap<String, (String, u32, u32)> = HashMap::new();
    for g in live_genres {
        let name = g.name.trim();
        if name.is_empty() {
            continue;
        }
        nodes.insert(
            name.to_lowercase(),
            (name.to_owned(), g.album_count, g.song_count),
        );
    }
    for custom in &data.custom_genres {
        let name = custom.trim();
        if !name.is_empty() {
            nodes
                .entry(name.to_lowercase())
                .or_insert_with(|| (name.to_owned(), 0, 0));
        }
    }
    for (child, parent) in &data.parent_map {
        if !child.trim().is_empty() {
            nodes
                .entry(child.to_lowercase())
                .or_insert_with(|| (child.clone(), 0, 0));
        }
        if !parent.trim().is_empty() {
            nodes
                .entry(parent.to_lowercase())
                .or_insert_with(|| (parent.clone(), 0, 0));
        }
    }

    // Build canonical parent map + children adjacency map
    let mut canonical_parent_map = BTreeMap::new();
    let mut children_of: HashMap<String, Vec<String>> = HashMap::new();
    for (child_raw, parent_raw) in &data.parent_map {
        let ck = child_raw.to_lowercase();
        let pk = parent_raw.to_lowercase();
        if ck == pk {
            continue;
        }
        let Some((child_name, _, _)) = nodes.get(&ck) else {
            continue;
        };
        let Some((parent_name, _, _)) = nodes.get(&pk) else {
            continue;
        };
        if !would_create_cycle(&canonical_parent_map, child_name, parent_name) {
            canonical_parent_map.insert(child_name.clone(), parent_name.clone());
            children_of.entry(pk).or_default().push(ck);
        }
    }

    let sort_keys = |keys: &mut Vec<String>| {
        keys.sort_by(|a, b| {
            let (na, aa, _) = &nodes[a];
            let (nb, ab, _) = &nodes[b];
            ab.cmp(aa)
                .then_with(|| na.to_lowercase().cmp(&nb.to_lowercase()))
        });
    };

    for kids in children_of.values_mut() {
        sort_keys(kids);
    }

    let has_parent: HashSet<String> = canonical_parent_map
        .keys()
        .map(|k| k.to_lowercase())
        .collect();
    let mut root_keys: Vec<String> = nodes
        .keys()
        .filter(|k| !has_parent.contains(*k))
        .cloned()
        .collect();
    sort_keys(&mut root_keys);

    fn build_node(
        key: &str,
        parent: Option<String>,
        depth: usize,
        nodes: &HashMap<String, (String, u32, u32)>,
        children_of: &HashMap<String, Vec<String>>,
        visited: &mut HashSet<String>,
        rolled_counts: &mut HashMap<String, (u32, u32)>,
    ) -> GenreTreeNode {
        let (name, raw_albums, raw_songs) = nodes[key].clone();
        visited.insert(key.to_owned());
        let mut children = Vec::new();
        if let Some(kids) = children_of.get(key) {
            for ck in kids {
                if !visited.contains(ck) {
                    children.push(build_node(
                        ck,
                        Some(name.clone()),
                        depth + 1,
                        nodes,
                        children_of,
                        visited,
                        rolled_counts,
                    ));
                }
            }
        }
        children.sort_by(|a, b| {
            b.album_count
                .cmp(&a.album_count)
                .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
        });

        let children_album_sum: u32 = children.iter().map(|c| c.album_count).sum();
        let children_song_sum: u32 = children.iter().map(|c| c.song_count).sum();
        let max_child_albums: u32 = children.iter().map(|c| c.album_count).max().unwrap_or(0);
        let max_child_songs: u32 = children.iter().map(|c| c.song_count).max().unwrap_or(0);

        let (album_count, song_count) = if raw_albums == 0 && !children.is_empty() {
            (children_album_sum, children_song_sum)
        } else {
            (
                raw_albums.max(max_child_albums),
                raw_songs.max(max_child_songs),
            )
        };
        rolled_counts.insert(key.to_owned(), (album_count, song_count));

        GenreTreeNode {
            name,
            parent,
            depth,
            album_count,
            song_count,
            children,
        }
    }

    let mut visited = HashSet::new();
    let mut rolled_counts: HashMap<String, (u32, u32)> = HashMap::new();
    let mut roots: Vec<GenreTreeNode> = root_keys
        .iter()
        .map(|k| {
            build_node(
                k,
                None,
                0,
                &nodes,
                &children_of,
                &mut visited,
                &mut rolled_counts,
            )
        })
        .collect();
    roots.sort_by(|a, b| {
        b.album_count
            .cmp(&a.album_count)
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });

    let mut flat: Vec<GenreFlatItem> = nodes
        .iter()
        .map(|(k, (name, raw_albums, raw_songs))| {
            let ancestors = ancestors_of(name, &canonical_parent_map);
            let parent = ancestors.last().cloned();
            let depth = ancestors.len();
            let child_count = children_of.get(k).map(|v| v.len()).unwrap_or(0);
            let (album_count, song_count) = rolled_counts
                .get(k)
                .copied()
                .unwrap_or((*raw_albums, *raw_songs));
            GenreFlatItem {
                name: name.clone(),
                parent,
                ancestors,
                depth,
                album_count,
                song_count,
                child_count,
            }
        })
        .collect();

    flat.sort_by(|a, b| {
        b.album_count
            .cmp(&a.album_count)
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });

    GenreHierarchyResponse {
        tag_editing_enabled,
        roots,
        flat,
        parent_map: canonical_parent_map,
    }
}

pub fn resolve_safe_music_path(music_dir: &Path, rel_path: &str) -> Result<PathBuf, String> {
    let normalized = rel_path.trim().replace('\\', "/");
    if normalized.is_empty() {
        return Err("Caminho vazio".into());
    }
    let rel = Path::new(&normalized);
    if rel.is_absolute() {
        return Err("Caminho absoluto não permitido".into());
    }
    for comp in rel.components() {
        if matches!(comp, Component::ParentDir | Component::Prefix(_)) {
            return Err("Traversal de caminho não permitido".into());
        }
    }
    let canon_root = std::fs::canonicalize(music_dir)
        .map_err(|e| format!("Falha ao acessar pasta de músicas: {e}"))?;
    let joined = canon_root.join(rel);
    let canon_target =
        std::fs::canonicalize(&joined).map_err(|e| format!("Arquivo não encontrado: {e}"))?;
    if !canon_target.starts_with(&canon_root) {
        return Err("Arquivo fora da pasta de músicas".into());
    }
    Ok(canon_target)
}

pub fn write_genres_to_file(path: &Path, genres: &[String]) -> Result<(), String> {
    let mut tagged = Probe::open(path)
        .map_err(|e| format!("Falha ao abrir {}: {e}", path.display()))?
        .read()
        .map_err(|e| format!("Falha ao ler tags de {}: {e}", path.display()))?;

    let tag_type = tagged.primary_tag_type();
    let tag = match tagged.primary_tag_mut() {
        Some(t) => t,
        None => {
            tagged.insert_tag(Tag::new(tag_type));
            tagged
                .primary_tag_mut()
                .ok_or_else(|| "Não foi possível criar container de tags".to_owned())?
        }
    };

    tag.remove_key(&ItemKey::Genre);
    for g in genres {
        let trimmed = g.trim();
        if !trimmed.is_empty() {
            tag.push(TagItem::new(
                ItemKey::Genre,
                ItemValue::Text(trimmed.to_owned()),
            ));
        }
    }

    tagged
        .save_to_path(path, WriteOptions::default())
        .map_err(|e| format!("Falha ao salvar tags em {}: {e}", path.display()))?;
    Ok(())
}

async fn run_batch_writes(
    writes: Vec<(PathBuf, Vec<String>, String)>,
) -> (usize, usize, Vec<String>) {
    if writes.is_empty() {
        return (0, 0, Vec::new());
    }
    tokio::task::spawn_blocking(move || {
        let mut updated = 0usize;
        let mut failed = 0usize;
        let mut updated_rels = Vec::new();
        for (path, genres, rel) in writes {
            match write_genres_to_file(&path, &genres) {
                Ok(()) => {
                    updated += 1;
                    updated_rels.push(rel);
                }
                Err(err) => {
                    warn!(path = %path.display(), error = %err, "failed to write genre tags");
                    failed += 1;
                }
            }
        }
        (updated, failed, updated_rels)
    })
    .await
    .unwrap_or((0, 0, Vec::new()))
}

async fn fetch_tracks_for_genres(
    subsonic: &OpenSubsonicClient,
    genres: &[String],
) -> Vec<TrackFilePath> {
    let mut album_ids = HashSet::new();
    let album_fetches = join_all(genres.iter().map(|g| {
        subsonic.get_album_list_filtered(AlbumListKind::ByGenre, 500, 0, None, None, Some(g))
    }))
    .await;
    for albums in album_fetches.into_iter().flatten() {
        for a in albums {
            album_ids.insert(a.id);
        }
    }

    let mut seen_tracks = HashSet::new();
    let mut tracks = Vec::new();
    let ids: Vec<String> = album_ids.into_iter().collect();
    for chunk in ids.chunks(16) {
        let fetched = join_all(chunk.iter().map(|id| subsonic.get_album_file_paths(id))).await;
        for list in fetched.into_iter().flatten() {
            for t in list {
                if seen_tracks.insert(t.id.clone()) {
                    tracks.push(t);
                }
            }
        }
    }
    tracks
}

async fn trigger_and_wait_scan(subsonic: &OpenSubsonicClient) -> (bool, bool) {
    if let Err(err) = subsonic.start_scan(false).await {
        warn!(error = %err, "navidrome startScan failed after tag update");
        return (false, false);
    }
    let start = Instant::now();
    // Brief initial pause so Navidrome flips scanning=true before our first poll.
    tokio::time::sleep(Duration::from_millis(250)).await;
    while start.elapsed() < SCAN_WAIT_TIMEOUT {
        match subsonic.get_scan_status().await {
            Ok(status) if !status.scanning => return (true, true),
            Ok(_) => tokio::time::sleep(SCAN_POLL_INTERVAL).await,
            Err(_) => return (true, false),
        }
    }
    (true, false)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn detects_direct_and_transitive_cycles() {
        let mut map = BTreeMap::new();
        map.insert("Alternative Rock".into(), "Rock".into());
        map.insert("Stoner Rock".into(), "Alternative Rock".into());

        assert!(would_create_cycle(&map, "Rock", "Rock"));
        assert!(would_create_cycle(&map, "Rock", "Alternative Rock"));
        assert!(would_create_cycle(&map, "Rock", "Stoner Rock"));
        assert!(!would_create_cycle(&map, "Stoner Rock", "Metal"));
    }

    #[test]
    fn expands_and_extracts_leaves_preserving_order() {
        let map = default_parent_map();
        let live = vec![
            Genre {
                name: "Rock".into(),
                album_count: 10,
                song_count: 100,
            },
            Genre {
                name: "Metal".into(),
                album_count: 8,
                song_count: 80,
            },
        ];

        let expanded =
            expand_with_ancestors(&["Nu Metal".into(), "Stoner Rock".into()], &map, &live);
        assert_eq!(
            expanded,
            vec![
                "Metal",
                "Alternative Metal",
                "Nu Metal",
                "Rock",
                "Alternative Rock",
                "Stoner Rock"
            ]
        );

        let leaves = extract_leaf_genres(&expanded, &map);
        assert_eq!(leaves, vec!["Nu Metal", "Stoner Rock"]);
    }

    #[test]
    fn builds_nested_tree_sorted_and_case_reconciled() {
        let mut data = GenreHierarchyData {
            parent_map: BTreeMap::new(),
            custom_genres: BTreeSet::new(),
            locked_albums: BTreeSet::new(),
        };
        data.parent_map
            .insert("Post-Hardcore".into(), "Alternative Rock".into());
        data.parent_map
            .insert("Alternative Rock".into(), "Rock".into());
        data.custom_genres.insert("Shoegaze".into());
        data.parent_map
            .insert("Shoegaze".into(), "Alternative Rock".into());

        let live = vec![
            Genre {
                name: "Rock".into(),
                album_count: 50,
                song_count: 500,
            },
            Genre {
                name: "Alternative Rock".into(),
                album_count: 30,
                song_count: 300,
            },
            Genre {
                name: "Post-hardcore".into(),
                album_count: 14,
                song_count: 166,
            },
        ];

        let resp = build_tree(&live, &data, true);
        assert!(resp.tag_editing_enabled);
        assert_eq!(resp.roots.len(), 1);
        assert_eq!(resp.roots[0].name, "Rock");
        assert_eq!(resp.roots[0].children.len(), 1);
        let alt = &resp.roots[0].children[0];
        assert_eq!(alt.name, "Alternative Rock");
        assert_eq!(alt.children.len(), 2);
        // Sorted by album_count desc, so Navidrome's "Post-hardcore" (14) comes before "Shoegaze" (0).
        assert_eq!(alt.children[0].name, "Post-hardcore");
        assert_eq!(alt.children[1].name, "Shoegaze");
    }

    #[test]
    fn rolls_up_counts_for_virtual_umbrella_parents() {
        let mut data = GenreHierarchyData {
            parent_map: BTreeMap::new(),
            custom_genres: BTreeSet::new(),
            locked_albums: BTreeSet::new(),
        };
        data.custom_genres.insert("Brasilidades".into());
        data.parent_map.insert("MPB".into(), "Brasilidades".into());
        data.parent_map
            .insert("Samba".into(), "Brasilidades".into());

        let live = vec![
            Genre {
                name: "MPB".into(),
                album_count: 12,
                song_count: 140,
            },
            Genre {
                name: "Samba".into(),
                album_count: 5,
                song_count: 55,
            },
        ];

        let resp = build_tree(&live, &data, true);
        assert_eq!(resp.roots.len(), 1);
        assert_eq!(resp.roots[0].name, "Brasilidades");
        assert_eq!(resp.roots[0].album_count, 17);
        assert_eq!(resp.roots[0].song_count, 195);
        let flat_br = resp
            .flat
            .iter()
            .find(|g| g.name == "Brasilidades")
            .expect("flat item present");
        assert_eq!(flat_br.album_count, 17);
        assert_eq!(flat_br.song_count, 195);
    }
}

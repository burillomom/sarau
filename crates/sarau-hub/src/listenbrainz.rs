use std::sync::RwLock;

use anyhow::{anyhow, Result};
use reqwest::Client;
use sarau_core::Track;
use serde::{Deserialize, Serialize};
use tracing::warn;

use crate::store::SessionStore;

const SETTINGS_KEY: &str = "listenbrainz_config";
pub const DEFAULT_API_URL: &str = "https://api.listenbrainz.org";

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ListenBrainzConfig {
    pub enabled: bool,
    pub token: String,
    #[serde(default = "default_api_url")]
    pub api_url: String,
    #[serde(default)]
    pub username: Option<String>,
}

fn default_api_url() -> String {
    DEFAULT_API_URL.to_owned()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ListenBrainzStatus {
    pub configured: bool,
    pub enabled: bool,
    pub api_url: String,
    pub username: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ListenBrainzSaveRequest {
    pub token: Option<String>,
    pub api_url: Option<String>,
    pub enabled: Option<bool>,
}

#[derive(Debug, Deserialize)]
struct ValidateTokenResponse {
    #[serde(default)]
    valid: bool,
    #[serde(default)]
    user_name: Option<String>,
    #[serde(default)]
    message: Option<String>,
}

pub struct ListenBrainzService {
    http: Client,
    config: RwLock<Option<ListenBrainzConfig>>,
    store: SessionStore,
}

impl ListenBrainzService {
    pub fn new(store: SessionStore) -> Self {
        let loaded = store
            .get_setting(SETTINGS_KEY)
            .ok()
            .flatten()
            .and_then(|raw| serde_json::from_str::<ListenBrainzConfig>(&raw).ok());
        Self {
            http: Client::builder()
                .timeout(std::time::Duration::from_secs(10))
                .build()
                .unwrap_or_default(),
            config: RwLock::new(loaded),
            store,
        }
    }

    pub fn status(&self) -> ListenBrainzStatus {
        let guard = self.config.read().expect("listenbrainz lock poisoned");
        match guard.as_ref() {
            Some(cfg) => ListenBrainzStatus {
                configured: !cfg.token.trim().is_empty(),
                enabled: cfg.enabled,
                api_url: cfg.api_url.clone(),
                username: cfg.username.clone(),
            },
            None => ListenBrainzStatus {
                configured: false,
                enabled: false,
                api_url: DEFAULT_API_URL.to_owned(),
                username: None,
            },
        }
    }

    pub async fn save_config(&self, req: ListenBrainzSaveRequest) -> Result<ListenBrainzStatus> {
        let existing = self
            .config
            .read()
            .expect("listenbrainz lock poisoned")
            .clone();

        let api_url = req
            .api_url
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(|s| s.trim_end_matches('/').to_owned())
            .or_else(|| existing.as_ref().map(|c| c.api_url.clone()))
            .unwrap_or_else(default_api_url);

        if !(api_url.starts_with("https://") || api_url.starts_with("http://")) {
            return Err(anyhow!("API URL must start with http:// or https://"));
        }

        let new_token = req
            .token
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned);

        let token = new_token
            .clone()
            .or_else(|| existing.as_ref().map(|c| c.token.clone()))
            .ok_or_else(|| anyhow!("ListenBrainz user token is required"))?;

        let enabled = req.enabled.unwrap_or(true);

        // Validate token if changed or if username isn't cached yet.
        let username = if new_token.is_some()
            || existing
                .as_ref()
                .is_none_or(|c| c.username.is_none() || c.api_url != api_url)
        {
            self.validate_token(&api_url, &token).await?
        } else {
            existing.and_then(|c| c.username)
        };

        let cfg = ListenBrainzConfig {
            enabled,
            token,
            api_url,
            username,
        };
        let json = serde_json::to_string(&cfg)?;
        self.store.set_setting(SETTINGS_KEY, &json)?;
        *self.config.write().expect("listenbrainz lock poisoned") = Some(cfg);
        Ok(self.status())
    }

    pub fn clear_config(&self) -> Result<()> {
        self.store.delete_setting(SETTINGS_KEY)?;
        *self.config.write().expect("listenbrainz lock poisoned") = None;
        Ok(())
    }

    async fn validate_token(&self, api_url: &str, token: &str) -> Result<Option<String>> {
        let url = format!("{}/1/validate-token", api_url.trim_end_matches('/'));
        let resp = self
            .http
            .get(&url)
            .header("Authorization", format!("Token {token}"))
            .send()
            .await
            .map_err(|e| anyhow!("failed to reach ListenBrainz server: {e}"))?;

        let status = resp.status();
        let body = resp.text().await.unwrap_or_default();
        if !status.is_success() {
            return Err(anyhow!("ListenBrainz validation failed ({status})"));
        }
        let parsed: ValidateTokenResponse = serde_json::from_str(&body)
            .map_err(|e| anyhow!("invalid ListenBrainz response: {e}"))?;
        if !parsed.valid {
            return Err(anyhow!(
                "{}",
                parsed
                    .message
                    .unwrap_or_else(|| "Invalid ListenBrainz token".into())
            ));
        }
        Ok(parsed.user_name)
    }

    pub fn spawn_playing_now(&self, track: Track) {
        let Some(cfg) = self.active_config() else {
            return;
        };
        let http = self.http.clone();
        tokio::spawn(async move {
            let payload = serde_json::json!({
                "listen_type": "playing_now",
                "payload": [{
                    "track_metadata": build_track_metadata(&track)
                }]
            });
            send_submit(&http, &cfg, payload).await;
        });
    }

    pub fn spawn_single(&self, track: Track, listened_at_secs: u64) {
        let Some(cfg) = self.active_config() else {
            return;
        };
        let http = self.http.clone();
        tokio::spawn(async move {
            let payload = serde_json::json!({
                "listen_type": "single",
                "payload": [{
                    "listened_at": listened_at_secs,
                    "track_metadata": build_track_metadata(&track)
                }]
            });
            send_submit(&http, &cfg, payload).await;
        });
    }

    fn active_config(&self) -> Option<ListenBrainzConfig> {
        let guard = self.config.read().expect("listenbrainz lock poisoned");
        guard
            .as_ref()
            .filter(|c| c.enabled && !c.token.trim().is_empty())
            .cloned()
    }
}

fn build_track_metadata(track: &Track) -> serde_json::Value {
    let mut additional = serde_json::Map::new();
    if track.duration_ms > 0 {
        additional.insert("duration_ms".into(), serde_json::json!(track.duration_ms));
    }
    if let Some(num) = track.track_number {
        additional.insert("tracknumber".into(), serde_json::json!(num));
    }
    additional.insert("media_player".into(), serde_json::json!("Sarau"));

    serde_json::json!({
        "artist_name": track.artist,
        "track_name": track.title,
        "release_name": track.album,
        "additional_info": additional,
    })
}

async fn send_submit(http: &Client, cfg: &ListenBrainzConfig, payload: serde_json::Value) {
    let url = format!("{}/1/submit-listens", cfg.api_url.trim_end_matches('/'));
    match http
        .post(&url)
        .header("Authorization", format!("Token {}", cfg.token))
        .json(&payload)
        .send()
        .await
    {
        Ok(resp) if !resp.status().is_success() => {
            warn!(status = %resp.status(), url = %url, "ListenBrainz submit-listens rejected");
        }
        Err(err) => {
            warn!(error = %err, url = %url, "ListenBrainz submit-listens failed");
        }
        Ok(_) => {}
    }
}

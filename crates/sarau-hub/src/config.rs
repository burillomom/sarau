use std::env;
use std::path::PathBuf;

use anyhow::{Context, Result};
use rand::distributions::Alphanumeric;
use rand::Rng;
use tracing::warn;

#[derive(Debug, Clone)]
pub struct HubConfig {
    pub bind_addr: String,
    pub data_dir: PathBuf,
    pub auth_token: Option<String>,
    pub navidrome_url: String,
    pub navidrome_user: String,
    pub navidrome_password: String,
    pub web_dir: Option<PathBuf>,
    pub alexa_enabled: bool,
    pub alexa_device_name: String,
    pub alexa_public_url: Option<String>,
    pub alexa_secret: String,
    pub alexa_domain: String,
    pub alexa_locale: String,
    pub alexa_invocation: String,
    pub alexa_cookie: Option<String>,
    pub slskd_url: Option<String>,
    pub slskd_api_key: Option<String>,
    pub music_dir: Option<PathBuf>,
}

impl HubConfig {
    pub fn from_env() -> Result<Self> {
        let bind_addr = env::var("SARAU_BIND").unwrap_or_else(|_| "0.0.0.0:4545".into());
        let data_dir =
            PathBuf::from(env::var("SARAU_DATA_DIR").unwrap_or_else(|_| "./data".into()));
        let auth_token = env::var("SARAU_AUTH_TOKEN")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());

        let navidrome_url = env::var("NAVIDROME_URL")
            .context("NAVIDROME_URL is required (e.g. http://192.168.1.10:4533)")?;
        let navidrome_user = env::var("NAVIDROME_USER").unwrap_or_default();
        let navidrome_password = env::var("NAVIDROME_PASSWORD").unwrap_or_default();

        let web_dir = env::var("SARAU_WEB_DIR")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .map(PathBuf::from)
            .filter(|p| p.is_dir());

        let alexa_enabled = matches!(
            env::var("SARAU_ALEXA_ENABLED")
                .unwrap_or_default()
                .trim()
                .to_ascii_lowercase()
                .as_str(),
            "true" | "1" | "yes" | "on"
        );
        let alexa_device_name = env::var("SARAU_ALEXA_DEVICE_NAME")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "Alexa".into());
        let alexa_public_url = env::var("SARAU_ALEXA_PUBLIC_URL")
            .ok()
            .map(|s| s.trim().trim_end_matches('/').to_owned())
            .filter(|s| !s.is_empty());
        let alexa_secret = match env::var("SARAU_ALEXA_SECRET")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
        {
            Some(secret) => secret,
            None => {
                if alexa_enabled {
                    warn!("SARAU_ALEXA_SECRET not set; generating ephemeral signing secret for this boot");
                }
                rand::thread_rng()
                    .sample_iter(&Alphanumeric)
                    .take(48)
                    .map(char::from)
                    .collect()
            }
        };

        let alexa_domain = env::var("SARAU_ALEXA_DOMAIN")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "amazon.com.br".into());
        let alexa_locale = env::var("SARAU_ALEXA_LOCALE")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "pt-BR".into());
        let alexa_invocation = env::var("SARAU_ALEXA_INVOCATION")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "sarau".into());
        let alexa_cookie = env::var("SARAU_ALEXA_COOKIE")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());

        let slskd_url = env::var("SARAU_SLSKD_URL")
            .ok()
            .map(|s| s.trim().trim_end_matches('/').to_owned())
            .filter(|s| !s.is_empty());
        let slskd_api_key = env::var("SARAU_SLSKD_API_KEY")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());
        let music_dir = env::var("SARAU_MUSIC_DIR")
            .ok()
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty())
            .map(PathBuf::from)
            .filter(|p| p.is_dir());

        Ok(Self {
            bind_addr,
            data_dir,
            auth_token,
            navidrome_url,
            navidrome_user,
            navidrome_password,
            web_dir,
            alexa_enabled,
            alexa_device_name,
            alexa_public_url,
            alexa_secret,
            alexa_domain,
            alexa_locale,
            alexa_invocation,
            alexa_cookie,
            slskd_url,
            slskd_api_key,
            music_dir,
        })
    }
}

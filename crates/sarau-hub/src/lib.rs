pub mod alexa;
pub mod alexa_auth;
pub mod alexa_remote;
pub mod alexa_stream;
pub mod config;
pub mod coordinator;
pub mod routes;
pub mod store;
pub mod weather;

use std::sync::Arc;

use sarau_core::OpenSubsonicClient;

use crate::alexa::AlexaAdapter;
use crate::alexa_auth::AlexaAuthManager;
use crate::alexa_remote::AlexaRemoteConfig;
use crate::config::HubConfig;
use crate::coordinator::SessionCoordinator;
use crate::store::SessionStore;
use crate::weather::WeatherService;

#[derive(Clone)]
pub struct AppState {
    pub coordinator: Arc<SessionCoordinator>,
    pub store: SessionStore,
    pub subsonic: OpenSubsonicClient,
    pub alexa: Arc<AlexaAdapter>,
    pub alexa_auth: Arc<AlexaAuthManager>,
    pub weather: Arc<WeatherService>,
    pub auth_token: Option<String>,
    pub web_dir: Option<std::path::PathBuf>,
}

pub fn build_app_state(
    config: &HubConfig,
    store: SessionStore,
    subsonic: OpenSubsonicClient,
) -> anyhow::Result<AppState> {
    let persisted = store.load_session()?;
    let coordinator = Arc::new(SessionCoordinator::new(persisted, store.clone()));
    let alexa = Arc::new(AlexaAdapter::new(
        config.alexa_enabled,
        config.alexa_device_name.clone(),
        config.alexa_public_url.clone(),
        config.alexa_secret.clone(),
        config.alexa_invocation.clone(),
    ));

    let env_remote = config.alexa_cookie.clone().map(|cookie| AlexaRemoteConfig {
        domain: config.alexa_domain.clone(),
        locale: config.alexa_locale.clone(),
        invocation: config.alexa_invocation.clone(),
        cookie,
        refresh_token: None,
        device_serial: None,
        refreshed_at_ms: None,
    });
    alexa.bootstrap(&coordinator, &store, env_remote);
    let alexa_auth = Arc::new(AlexaAuthManager::new());
    let weather = Arc::new(WeatherService::new());

    Ok(AppState {
        coordinator,
        store,
        subsonic,
        alexa,
        alexa_auth,
        weather,
        auth_token: config.auth_token.clone(),
        web_dir: config.web_dir.clone(),
    })
}

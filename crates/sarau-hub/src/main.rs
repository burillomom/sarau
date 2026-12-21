use anyhow::{Context, Result};
use sarau_core::OpenSubsonicClient;
use sarau_hub::config::HubConfig;
use sarau_hub::store::SessionStore;
use sarau_hub::{build_app_state, routes, spawn_background_tasks};
use tokio::net::TcpListener;
use tracing::info;
use tracing_subscriber::EnvFilter;

#[tokio::main]
async fn main() -> Result<()> {
    let _ = dotenvy::dotenv();

    tracing_subscriber::fmt()
        .with_env_filter(
            EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| EnvFilter::new("sarau_hub=info,tower_http=info")),
        )
        .init();

    let config = HubConfig::from_env()?;
    let db_path = config.data_dir.join("sarau.db");
    let store = SessionStore::open(&db_path)?;
    let subsonic = OpenSubsonicClient::new(
        &config.navidrome_url,
        &config.navidrome_user,
        &config.navidrome_password,
    )
    .context("failed to initialize OpenSubsonic client")?;

    let state = build_app_state(&config, store, subsonic)?;
    spawn_background_tasks(state.clone());
    let app = routes::build_router(state);

    let listener = TcpListener::bind(&config.bind_addr)
        .await
        .with_context(|| format!("failed to bind {}", config.bind_addr))?;
    info!(
        addr = %config.bind_addr,
        navidrome = %config.navidrome_url,
        "sarau-hub listening"
    );

    axum::serve(listener, app).await?;
    Ok(())
}

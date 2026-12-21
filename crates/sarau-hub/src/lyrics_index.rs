use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

use sarau_core::{AlbumListKind, Lyrics, LyricsIndexStatus, OpenSubsonicClient};
use tracing::{debug, info, warn};

use crate::coordinator::now_ms;
use crate::store::SessionStore;

pub struct LyricsIndexer {
    running: AtomicBool,
    state: Mutex<LyricsIndexStatus>,
}

impl Default for LyricsIndexer {
    fn default() -> Self {
        Self::new()
    }
}

impl LyricsIndexer {
    pub fn new() -> Self {
        Self {
            running: AtomicBool::new(false),
            state: Mutex::new(LyricsIndexStatus::default()),
        }
    }

    pub fn status(&self, store: &SessionStore) -> LyricsIndexStatus {
        let mut snap = self.state.lock().expect("lyrics indexer mutex").clone();
        snap.running = self.running.load(Ordering::SeqCst);
        snap.indexed_count = store.count_lyrics_cache();
        snap
    }

    /// Starts a background lyrics indexing pass if one is not already running.
    /// Returns `true` if a new run was started.
    pub fn start_indexing(
        self: &Arc<Self>,
        subsonic: OpenSubsonicClient,
        store: SessionStore,
    ) -> bool {
        if self
            .running
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return false;
        }

        {
            let mut snap = self.state.lock().expect("lyrics indexer mutex");
            *snap = LyricsIndexStatus {
                running: true,
                indexed_count: store.count_lyrics_cache(),
                checked_count: 0,
                total_albums: 0,
                processed_albums: 0,
                last_error: None,
            };
        }

        let indexer = self.clone();
        tokio::spawn(async move {
            info!("starting background lyrics indexing");
            let mut albums = Vec::new();
            let mut offset = 0u32;
            const PAGE: u32 = 500;

            loop {
                match subsonic
                    .get_album_list(AlbumListKind::AlphabeticalByName, PAGE, offset)
                    .await
                {
                    Ok(batch) => {
                        let count = batch.len() as u32;
                        albums.extend(batch);
                        if count < PAGE {
                            break;
                        }
                        offset += count;
                    }
                    Err(err) => {
                        warn!(error = %err, "lyrics indexer failed listing albums");
                        let mut snap = indexer.state.lock().expect("lyrics indexer mutex");
                        snap.last_error = Some(err.to_string());
                        break;
                    }
                }
            }

            {
                let mut snap = indexer.state.lock().expect("lyrics indexer mutex");
                snap.total_albums = albums.len() as u64;
            }

            let mut checked = 0u64;
            for (idx, album) in albums.into_iter().enumerate() {
                if let Ok(detail) = subsonic.get_album(&album.id).await {
                    for track in detail.tracks {
                        if store.has_lyrics_cache(&track.id) {
                            continue;
                        }
                        match subsonic
                            .get_lyrics(&track.id, Some(&track.artist), Some(&track.title))
                            .await
                        {
                            Ok(Some(lyrics)) => {
                                store.upsert_lyrics_cache(&track, &lyrics, now_ms());
                            }
                            Ok(None) => {
                                // Store empty marker so subsequent passes skip tracks without lyrics.
                                store.upsert_lyrics_cache(&track, &Lyrics::default(), now_ms());
                            }
                            Err(err) => {
                                debug!(track = %track.title, error = %err, "failed fetching lyrics during index");
                            }
                        }
                        checked += 1;
                        if checked % 10 == 0 {
                            let mut snap = indexer.state.lock().expect("lyrics indexer mutex");
                            snap.checked_count = checked;
                            snap.indexed_count = store.count_lyrics_cache();
                        }
                        tokio::time::sleep(Duration::from_millis(25)).await;
                    }
                }

                let mut snap = indexer.state.lock().expect("lyrics indexer mutex");
                snap.processed_albums = (idx + 1) as u64;
                snap.checked_count = checked;
                snap.indexed_count = store.count_lyrics_cache();
            }

            indexer.running.store(false, Ordering::SeqCst);
            let indexed_total = store.count_lyrics_cache();
            {
                let mut snap = indexer.state.lock().expect("lyrics indexer mutex");
                snap.running = false;
                snap.indexed_count = indexed_total;
            }
            info!(
                indexed_total,
                checked, "finished background lyrics indexing"
            );
        });

        true
    }
}

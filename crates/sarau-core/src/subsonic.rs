use rand::distributions::Alphanumeric;
use rand::Rng;
use reqwest::header::RANGE;
use reqwest::{Client, Response};
use serde::Deserialize;
use thiserror::Error;
use url::Url;

use crate::domain::{
    Album, AlbumDetail, AlbumInfo, Artist, ArtistDetail, ArtistInfo, Genre, Lyrics, LyricsLine,
    Playlist, PlaylistDetail, ScanStatus, SearchResults, StarredItems, Track,
};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TrackFilePath {
    pub id: String,
    pub path: String,
    pub genres: Vec<String>,
}

const SUBSONIC_API_VERSION: &str = "1.16.1";
const CLIENT_NAME: &str = "sarau";

#[derive(Debug, Error)]
pub enum SubsonicError {
    #[error("invalid music source url: {0}")]
    InvalidUrl(#[from] url::ParseError),
    #[error("http error: {0}")]
    Http(#[from] reqwest::Error),
    #[error("subsonic api error ({code}): {message}")]
    Api { code: i32, message: String },
    #[error("invalid response payload: {0}")]
    InvalidPayload(String),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AlbumListKind {
    Recent,
    Newest,
    Frequent,
    Random,
    Starred,
    AlphabeticalByName,
    AlphabeticalByArtist,
    ByYear,
    ByGenre,
}

impl AlbumListKind {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Recent => "recent",
            Self::Newest => "newest",
            Self::Frequent => "frequent",
            Self::Random => "random",
            Self::Starred => "starred",
            Self::AlphabeticalByName => "alphabeticalByName",
            Self::AlphabeticalByArtist => "alphabeticalByArtist",
            Self::ByYear => "byYear",
            Self::ByGenre => "byGenre",
        }
    }
}

#[derive(Clone)]
pub struct OpenSubsonicClient {
    base_url: Url,
    username: String,
    password: String,
    http: Client,
}

impl OpenSubsonicClient {
    pub fn new(
        base_url: impl AsRef<str>,
        username: impl Into<String>,
        password: impl Into<String>,
    ) -> Result<Self, SubsonicError> {
        let mut parsed = Url::parse(base_url.as_ref().trim_end_matches('/'))?;
        if !parsed.path().ends_with('/') {
            let new_path = format!("{}/", parsed.path());
            parsed.set_path(&new_path);
        }
        let http = Client::builder().build()?;
        Ok(Self {
            base_url: parsed,
            username: username.into(),
            password: password.into(),
            http,
        })
    }

    pub async fn ping(&self) -> Result<(), SubsonicError> {
        let _: EmptyPayload = self.get_json("ping", &[]).await?;
        Ok(())
    }

    pub async fn get_album_list(
        &self,
        kind: AlbumListKind,
        size: u32,
        offset: u32,
    ) -> Result<Vec<Album>, SubsonicError> {
        self.get_album_list_filtered(kind, size, offset, None, None, None)
            .await
    }

    pub async fn get_album_list_filtered(
        &self,
        kind: AlbumListKind,
        size: u32,
        offset: u32,
        from_year: Option<u32>,
        to_year: Option<u32>,
        genre: Option<&str>,
    ) -> Result<Vec<Album>, SubsonicError> {
        let size_s = size.to_string();
        let offset_s = offset.to_string();
        let from_s = from_year.map(|y| y.to_string());
        let to_s = to_year.map(|y| y.to_string());
        let mut params = vec![
            ("type", kind.as_str()),
            ("size", size_s.as_str()),
            ("offset", offset_s.as_str()),
        ];
        if let Some(ref f) = from_s {
            params.push(("fromYear", f.as_str()));
        }
        if let Some(ref t) = to_s {
            params.push(("toYear", t.as_str()));
        }
        if let Some(g) = genre.map(str::trim).filter(|s| !s.is_empty()) {
            params.push(("genre", g));
        }
        let resp: AlbumList2Envelope = self.get_json("getAlbumList2", &params).await?;
        Ok(resp
            .album_list2
            .map(|l| l.album.into_iter().map(Into::into).collect())
            .unwrap_or_default())
    }

    pub async fn get_genres(&self) -> Result<Vec<Genre>, SubsonicError> {
        let resp: GenresEnvelope = self.get_json("getGenres", &[]).await?;
        Ok(parse_genres_envelope(resp))
    }

    pub async fn get_album(&self, id: &str) -> Result<AlbumDetail, SubsonicError> {
        let resp: AlbumEnvelope = self.get_json("getAlbum", &[("id", id)]).await?;
        let raw = resp
            .album
            .ok_or_else(|| SubsonicError::InvalidPayload("missing album object".into()))?;
        let tracks = raw.song.into_iter().map(Into::into).collect();
        let release_date = pick_release_date(
            raw.original_release_date.as_ref(),
            raw.release_date.as_ref(),
            raw.year,
        );
        let genres = collect_genres(raw.genres, raw.genre.as_deref());
        let album = Album {
            id: raw.id,
            name: raw.name,
            artist: raw.artist.unwrap_or_else(|| "Unknown Artist".into()),
            artist_id: raw.artist_id,
            year: raw.year,
            release_date,
            song_count: raw.song_count.unwrap_or(0),
            duration_ms: raw.duration.unwrap_or(0).saturating_mul(1000),
            cover_art_id: raw.cover_art,
            genre: raw.genre,
            genres,
            audio_format: None,
            musicbrainz_id: raw.music_brainz_id,
            starred: raw.starred.is_some(),
        };
        Ok(AlbumDetail { album, tracks })
    }

    pub async fn get_album_info2(&self, id: &str) -> Result<AlbumInfo, SubsonicError> {
        let resp: AlbumInfo2Envelope = self.get_json("getAlbumInfo2", &[("id", id)]).await?;
        let Some(raw) = resp.album_info else {
            return Ok(AlbumInfo::default());
        };
        let notes = raw
            .notes
            .as_deref()
            .map(clean_biography_html)
            .filter(|s| !s.is_empty());
        let musicbrainz_id = raw
            .music_brainz_id
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());
        let last_fm_url = raw
            .last_fm_url
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());
        Ok(AlbumInfo {
            notes,
            musicbrainz_id,
            last_fm_url,
        })
    }

    pub async fn get_artists(&self) -> Result<Vec<Artist>, SubsonicError> {
        let resp: ArtistsEnvelope = self.get_json("getArtists", &[]).await?;
        let mut artists = Vec::new();
        if let Some(root) = resp.artists {
            for index in root.index {
                for artist in index.artist {
                    artists.push(artist.into());
                }
            }
        }
        Ok(artists)
    }

    pub async fn get_artist(&self, id: &str) -> Result<ArtistDetail, SubsonicError> {
        let resp: ArtistEnvelope = self.get_json("getArtist", &[("id", id)]).await?;
        let raw = resp
            .artist
            .ok_or_else(|| SubsonicError::InvalidPayload("missing artist object".into()))?;
        let albums = raw.album.into_iter().map(Into::into).collect();
        let artist = Artist {
            id: raw.id,
            name: raw.name,
            album_count: raw.album_count.unwrap_or(0),
            cover_art_id: raw.cover_art,
            starred: raw.starred.is_some(),
        };
        Ok(ArtistDetail {
            artist,
            albums,
            top_tracks: Vec::new(),
            biography: None,
            musicbrainz_id: None,
            similar_artists: Vec::new(),
        })
    }

    pub async fn get_artist_info2(&self, id: &str) -> Result<ArtistInfo, SubsonicError> {
        let resp: ArtistInfo2Envelope = self
            .get_json("getArtistInfo2", &[("id", id), ("count", "12")])
            .await?;
        let Some(raw) = resp.artist_info2 else {
            return Ok(ArtistInfo::default());
        };
        let biography = raw
            .biography
            .as_deref()
            .map(clean_biography_html)
            .filter(|s| !s.is_empty());
        let musicbrainz_id = raw
            .music_brainz_id
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());
        let similar_artists = raw.similar_artist.into_iter().map(Into::into).collect();
        Ok(ArtistInfo {
            biography,
            musicbrainz_id,
            similar_artists,
        })
    }

    pub async fn get_playlists(&self) -> Result<Vec<Playlist>, SubsonicError> {
        let resp: PlaylistsEnvelope = self.get_json("getPlaylists", &[]).await?;
        Ok(resp
            .playlists
            .map(|p| p.playlist.into_iter().map(Into::into).collect())
            .unwrap_or_default())
    }

    pub async fn get_playlist(&self, id: &str) -> Result<PlaylistDetail, SubsonicError> {
        let resp: PlaylistEnvelope = self.get_json("getPlaylist", &[("id", id)]).await?;
        let raw = resp
            .playlist
            .ok_or_else(|| SubsonicError::InvalidPayload("missing playlist object".into()))?;
        let tracks = raw.entry.into_iter().map(Into::into).collect();
        let playlist = Playlist {
            id: raw.id,
            name: raw.name,
            song_count: raw.song_count.unwrap_or(0),
            duration_ms: raw.duration.unwrap_or(0).saturating_mul(1000),
            cover_art_id: raw.cover_art,
            comment: raw.comment,
        };
        Ok(PlaylistDetail { playlist, tracks })
    }

    pub async fn get_starred(&self) -> Result<StarredItems, SubsonicError> {
        let resp: Starred2Envelope = self.get_json("getStarred2", &[]).await?;
        let raw = resp.starred2.unwrap_or_default();
        Ok(StarredItems {
            artists: raw.artist.into_iter().map(Into::into).collect(),
            albums: raw.album.into_iter().map(Into::into).collect(),
            tracks: raw.song.into_iter().map(Into::into).collect(),
        })
    }

    pub async fn star(&self, id: &str) -> Result<(), SubsonicError> {
        let _: EmptyPayload = self.get_json("star", &[("id", id)]).await?;
        Ok(())
    }

    pub async fn unstar(&self, id: &str) -> Result<(), SubsonicError> {
        let _: EmptyPayload = self.get_json("unstar", &[("id", id)]).await?;
        Ok(())
    }

    pub async fn search(&self, query: &str) -> Result<SearchResults, SubsonicError> {
        let resp: Search3Envelope = self
            .get_json(
                "search3",
                &[
                    ("query", query),
                    ("artistCount", "12"),
                    ("albumCount", "24"),
                    ("songCount", "40"),
                ],
            )
            .await?;
        let raw = resp.search_result3.unwrap_or_default();
        Ok(SearchResults {
            artists: raw.artist.into_iter().map(Into::into).collect(),
            albums: raw.album.into_iter().map(Into::into).collect(),
            tracks: raw.song.into_iter().map(Into::into).collect(),
        })
    }

    pub async fn get_random_songs(&self, size: u32) -> Result<Vec<Track>, SubsonicError> {
        self.get_random_songs_filtered(size, None, None, None).await
    }

    pub async fn get_random_songs_filtered(
        &self,
        size: u32,
        genre: Option<&str>,
        from_year: Option<u32>,
        to_year: Option<u32>,
    ) -> Result<Vec<Track>, SubsonicError> {
        let size_s = size.to_string();
        let from_s = from_year.map(|y| y.to_string());
        let to_s = to_year.map(|y| y.to_string());
        let mut params = vec![("size", size_s.as_str())];
        if let Some(g) = genre.map(str::trim).filter(|g| !g.is_empty()) {
            params.push(("genre", g));
        }
        if let Some(ref f) = from_s {
            params.push(("fromYear", f.as_str()));
        }
        if let Some(ref t) = to_s {
            params.push(("toYear", t.as_str()));
        }
        let resp: RandomSongsEnvelope = self.get_json("getRandomSongs", &params).await?;
        Ok(resp
            .random_songs
            .map(|r| r.song.into_iter().map(Into::into).collect())
            .unwrap_or_default())
    }

    pub async fn get_similar_songs2(
        &self,
        id: &str,
        count: u32,
    ) -> Result<Vec<Track>, SubsonicError> {
        let count_s = count.to_string();
        let resp: SimilarSongs2Envelope = self
            .get_json("getSimilarSongs2", &[("id", id), ("count", &count_s)])
            .await?;
        Ok(resp
            .similar_songs2
            .map(|r| r.song.into_iter().map(Into::into).collect())
            .unwrap_or_default())
    }

    pub async fn get_top_songs(
        &self,
        artist: &str,
        count: u32,
    ) -> Result<Vec<Track>, SubsonicError> {
        let count_s = count.to_string();
        let resp: TopSongsEnvelope = self
            .get_json("getTopSongs", &[("artist", artist), ("count", &count_s)])
            .await?;
        Ok(resp
            .top_songs
            .map(|r| r.song.into_iter().map(Into::into).collect())
            .unwrap_or_default())
    }

    pub async fn get_song(&self, id: &str) -> Result<Track, SubsonicError> {
        let resp: SongEnvelope = self.get_json("getSong", &[("id", id)]).await?;
        let raw = resp
            .song
            .ok_or_else(|| SubsonicError::InvalidPayload("missing song object".into()))?;
        Ok(raw.into())
    }

    async fn navidrome_login_token(&self) -> Result<String, SubsonicError> {
        #[derive(Deserialize)]
        struct LoginResp {
            token: String,
        }
        let url = self.base_url.join("auth/login")?;
        let resp = self
            .http
            .post(url)
            .json(&serde_json::json!({
                "username": self.username,
                "password": self.password,
            }))
            .send()
            .await?;
        if !resp.status().is_success() {
            return Err(SubsonicError::InvalidPayload(format!(
                "navidrome login HTTP {}",
                resp.status()
            )));
        }
        let parsed: LoginResp = resp.json().await?;
        Ok(parsed.token)
    }

    pub async fn get_album_file_paths(
        &self,
        album_id: &str,
    ) -> Result<Vec<TrackFilePath>, SubsonicError> {
        // Navidrome's OpenSubsonic API returns a virtual path; its native REST API returns the real path on disk.
        if let Ok(token) = self.navidrome_login_token().await {
            if let Ok(mut url) = self.base_url.join("api/song") {
                url.query_pairs_mut()
                    .append_pair("_start", "0")
                    .append_pair("_end", "500")
                    .append_pair("album_id", album_id);
                if let Ok(resp) = self
                    .http
                    .get(url)
                    .header("X-ND-Authorization", format!("Bearer {token}"))
                    .send()
                    .await
                {
                    if resp.status().is_success() {
                        if let Ok(songs) = resp.json::<Vec<NavidromeSongRaw>>().await {
                            let paths: Vec<TrackFilePath> = songs
                                .into_iter()
                                .filter_map(|s| {
                                    let path = s.path.as_deref()?.trim();
                                    if path.is_empty() {
                                        return None;
                                    }
                                    let genres = collect_genres(s.genres, s.genre.as_deref());
                                    Some(TrackFilePath {
                                        id: s.id,
                                        path: path.to_owned(),
                                        genres,
                                    })
                                })
                                .collect();
                            if !paths.is_empty() {
                                return Ok(paths);
                            }
                        }
                    }
                }
            }
        }

        let resp: AlbumEnvelope = self.get_json("getAlbum", &[("id", album_id)]).await?;
        let raw = resp
            .album
            .ok_or_else(|| SubsonicError::InvalidPayload("missing album object".into()))?;
        Ok(raw
            .song
            .into_iter()
            .filter_map(|s| {
                let path = s.path.as_deref()?.trim();
                if path.is_empty() {
                    return None;
                }
                let genres = collect_genres(s.genres, s.genre.as_deref());
                Some(TrackFilePath {
                    id: s.id,
                    path: path.to_owned(),
                    genres,
                })
            })
            .collect())
    }

    pub async fn get_song_file_path(
        &self,
        track_id: &str,
    ) -> Result<Option<TrackFilePath>, SubsonicError> {
        // Navidrome's OpenSubsonic API returns a virtual path; its native REST API returns the real path on disk.
        if let Ok(token) = self.navidrome_login_token().await {
            if let Ok(mut url) = self.base_url.join("api/song") {
                if let Ok(mut segs) = url.path_segments_mut() {
                    segs.push(track_id);
                }
                if let Ok(resp) = self
                    .http
                    .get(url)
                    .header("X-ND-Authorization", format!("Bearer {token}"))
                    .send()
                    .await
                {
                    if resp.status().is_success() {
                        if let Ok(song) = resp.json::<NavidromeSongRaw>().await {
                            if let Some(path) = song
                                .path
                                .as_deref()
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                                .map(str::to_owned)
                            {
                                let genres = collect_genres(song.genres, song.genre.as_deref());
                                return Ok(Some(TrackFilePath {
                                    id: song.id,
                                    path,
                                    genres,
                                }));
                            }
                        }
                    }
                }
            }
        }

        let resp: SongEnvelope = self.get_json("getSong", &[("id", track_id)]).await?;
        let Some(raw) = resp.song else {
            return Ok(None);
        };
        let Some(path) = raw
            .path
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
        else {
            return Ok(None);
        };
        let genres = collect_genres(raw.genres, raw.genre.as_deref());
        Ok(Some(TrackFilePath {
            id: raw.id,
            path,
            genres,
        }))
    }

    pub async fn start_scan(&self, full: bool) -> Result<ScanStatus, SubsonicError> {
        let full_str = if full { "true" } else { "false" };
        let resp: ScanStatusEnvelope = self
            .get_json("startScan", &[("fullScan", full_str)])
            .await?;
        Ok(resp.scan_status.unwrap_or_default().into())
    }

    pub async fn get_scan_status(&self) -> Result<ScanStatus, SubsonicError> {
        let resp: ScanStatusEnvelope = self.get_json("getScanStatus", &[]).await?;
        Ok(resp.scan_status.unwrap_or_default().into())
    }

    pub async fn scrobble(&self, track_id: &str, submission: bool) -> Result<(), SubsonicError> {
        let sub_str = if submission { "true" } else { "false" };
        let _: EmptyPayload = self
            .get_json("scrobble", &[("id", track_id), ("submission", sub_str)])
            .await?;
        Ok(())
    }

    pub async fn get_lyrics(
        &self,
        track_id: &str,
        artist: Option<&str>,
        title: Option<&str>,
    ) -> Result<Option<Lyrics>, SubsonicError> {
        // Prefer OpenSubsonic structured lyrics (synced LRC when available).
        if let Ok(resp) = self
            .get_json::<LyricsBySongIdEnvelope>("getLyricsBySongId", &[("id", track_id)])
            .await
        {
            if let Some(parsed) = pick_structured_lyrics(resp) {
                return Ok(Some(parsed));
            }
        }

        // Fall back to classic unsynced getLyrics endpoint.
        if let (Some(a), Some(t)) = (artist, title) {
            if !a.trim().is_empty() && !t.trim().is_empty() {
                if let Ok(resp) = self
                    .get_json::<ClassicLyricsEnvelope>("getLyrics", &[("artist", a), ("title", t)])
                    .await
                {
                    if let Some(parsed) = parse_classic_lyrics(resp) {
                        return Ok(Some(parsed));
                    }
                }
            }
        }

        Ok(None)
    }

    pub fn stream_url(&self, track_id: &str) -> Result<Url, SubsonicError> {
        self.build_url("stream", &[("id", track_id)])
    }

    pub async fn stream_request(
        &self,
        track_id: &str,
        range_header: Option<&str>,
        format: Option<&str>,
        max_bit_rate: Option<u32>,
        time_offset_secs: Option<u64>,
    ) -> Result<Response, SubsonicError> {
        let max_br = max_bit_rate.map(|v| v.to_string());
        let offset_str = time_offset_secs.filter(|&s| s > 0).map(|s| s.to_string());
        let mut params = vec![("id", track_id)];
        if let Some(fmt) = format {
            if !fmt.trim().is_empty() {
                params.push(("format", fmt.trim()));
            }
        }
        if let Some(ref br) = max_br {
            params.push(("maxBitRate", br.as_str()));
        }
        if let Some(ref off) = offset_str {
            params.push(("timeOffset", off.as_str()));
        }
        let url = self.build_url("stream", &params)?;
        let mut req = self.http.get(url);
        if let Some(range) = range_header {
            req = req.header(RANGE, range);
        }
        Ok(req.send().await?)
    }

    pub async fn cover_art_request(
        &self,
        cover_id: &str,
        size: Option<u32>,
    ) -> Result<Response, SubsonicError> {
        let size_s = size.map(|s| s.to_string());
        let mut params = vec![("id", cover_id)];
        if let Some(ref s) = size_s {
            params.push(("size", s.as_str()));
        }
        let url = self.build_url("getCoverArt", &params)?;
        Ok(self.http.get(url).send().await?)
    }

    fn build_url(&self, endpoint: &str, params: &[(&str, &str)]) -> Result<Url, SubsonicError> {
        let mut url = self.base_url.join(&format!("rest/{endpoint}.view"))?;
        let salt: String = rand::thread_rng()
            .sample_iter(&Alphanumeric)
            .take(12)
            .map(char::from)
            .collect();
        let token = format!("{:x}", md5::compute(format!("{}{}", self.password, salt)));

        {
            let mut pairs = url.query_pairs_mut();
            pairs
                .append_pair("u", &self.username)
                .append_pair("t", &token)
                .append_pair("s", &salt)
                .append_pair("v", SUBSONIC_API_VERSION)
                .append_pair("c", CLIENT_NAME)
                .append_pair("f", "json");
            for (k, v) in params {
                pairs.append_pair(k, v);
            }
        }
        Ok(url)
    }

    async fn get_json<T: for<'de> Deserialize<'de>>(
        &self,
        endpoint: &str,
        params: &[(&str, &str)],
    ) -> Result<T, SubsonicError> {
        let url = self.build_url(endpoint, params)?;
        let resp = self.http.get(url).send().await?.error_for_status()?;
        let bytes = resp.bytes().await?;
        parse_envelope(&bytes)
    }
}

fn parse_envelope<T: for<'de> Deserialize<'de>>(bytes: &[u8]) -> Result<T, SubsonicError> {
    let envelope: SubsonicEnvelope<T> =
        serde_json::from_slice(bytes).map_err(|e| SubsonicError::InvalidPayload(e.to_string()))?;
    let inner = envelope.subsonic_response;
    if inner.status != "ok" {
        let err = inner.error.unwrap_or(RawError {
            code: 0,
            message: "unknown error".into(),
        });
        return Err(SubsonicError::Api {
            code: err.code,
            message: err.message,
        });
    }
    Ok(inner.payload)
}

#[derive(Debug, Deserialize)]
struct SubsonicEnvelope<T> {
    #[serde(rename = "subsonic-response")]
    subsonic_response: SubsonicResponse<T>,
}

#[derive(Debug, Deserialize)]
struct SubsonicResponse<T> {
    status: String,
    #[serde(default)]
    error: Option<RawError>,
    #[serde(flatten)]
    payload: T,
}

#[derive(Debug, Deserialize)]
struct RawError {
    code: i32,
    message: String,
}

#[derive(Debug, Deserialize)]
struct EmptyPayload {}

#[derive(Debug, Deserialize)]
struct AlbumList2Envelope {
    #[serde(rename = "albumList2")]
    album_list2: Option<RawAlbumList>,
}

#[derive(Debug, Deserialize)]
struct RawAlbumList {
    #[serde(default)]
    album: Vec<RawAlbum>,
}

#[derive(Debug, Deserialize)]
struct AlbumEnvelope {
    album: Option<RawAlbumWithSongs>,
}

#[derive(Debug, Deserialize)]
struct RawItemDate {
    year: Option<u32>,
    month: Option<u32>,
    day: Option<u32>,
}

#[derive(Debug, Deserialize)]
struct RawNamedGenre {
    #[serde(default)]
    name: String,
}

fn format_item_date(date: &RawItemDate) -> Option<String> {
    let year = date.year.filter(|&y| y > 0)?;
    match date.month.filter(|&m| (1..=12).contains(&m)) {
        Some(month) => match date.day.filter(|&d| (1..=31).contains(&d)) {
            Some(day) => Some(format!("{year:04}-{month:02}-{day:02}")),
            None => Some(format!("{year:04}-{month:02}")),
        },
        None => Some(format!("{year:04}")),
    }
}

fn pick_release_date(
    original: Option<&RawItemDate>,
    release: Option<&RawItemDate>,
    year: Option<u32>,
) -> Option<String> {
    let orig_s = original.and_then(format_item_date);
    let rel_s = release.and_then(format_item_date);
    match (orig_s, rel_s) {
        (Some(o), Some(r)) => {
            if r.len() > o.len() {
                Some(r)
            } else {
                Some(o)
            }
        }
        (Some(o), None) => Some(o),
        (None, Some(r)) => Some(r),
        (None, None) => year.filter(|&y| y > 0).map(|y| format!("{y:04}")),
    }
}

fn collect_genres(raw: Vec<RawNamedGenre>, primary: Option<&str>) -> Vec<String> {
    let mut seen = std::collections::HashSet::new();
    let mut out = Vec::new();
    for g in raw {
        let name = g.name.trim();
        if !name.is_empty() && seen.insert(name.to_lowercase()) {
            out.push(name.to_owned());
        }
    }
    if out.is_empty() {
        if let Some(p) = primary.map(str::trim).filter(|s| !s.is_empty()) {
            out.push(p.to_owned());
        }
    }
    out
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawAlbum {
    id: String,
    name: String,
    artist: Option<String>,
    artist_id: Option<String>,
    year: Option<u32>,
    release_date: Option<RawItemDate>,
    original_release_date: Option<RawItemDate>,
    song_count: Option<u32>,
    duration: Option<u64>,
    cover_art: Option<String>,
    genre: Option<String>,
    #[serde(default)]
    genres: Vec<RawNamedGenre>,
    music_brainz_id: Option<String>,
    starred: Option<String>,
}

impl From<RawAlbum> for Album {
    fn from(raw: RawAlbum) -> Self {
        let release_date = pick_release_date(
            raw.original_release_date.as_ref(),
            raw.release_date.as_ref(),
            raw.year,
        );
        let genres = collect_genres(raw.genres, raw.genre.as_deref());
        Self {
            id: raw.id,
            name: raw.name,
            artist: raw.artist.unwrap_or_else(|| "Unknown Artist".into()),
            artist_id: raw.artist_id,
            year: raw.year,
            release_date,
            song_count: raw.song_count.unwrap_or(0),
            duration_ms: raw.duration.unwrap_or(0).saturating_mul(1000),
            cover_art_id: raw.cover_art,
            genre: raw.genre,
            genres,
            audio_format: None,
            musicbrainz_id: raw.music_brainz_id,
            starred: raw.starred.is_some(),
        }
    }
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawAlbumWithSongs {
    id: String,
    name: String,
    artist: Option<String>,
    artist_id: Option<String>,
    year: Option<u32>,
    release_date: Option<RawItemDate>,
    original_release_date: Option<RawItemDate>,
    song_count: Option<u32>,
    duration: Option<u64>,
    cover_art: Option<String>,
    genre: Option<String>,
    #[serde(default)]
    genres: Vec<RawNamedGenre>,
    music_brainz_id: Option<String>,
    starred: Option<String>,
    #[serde(default)]
    song: Vec<RawSong>,
}

#[derive(Debug, Deserialize)]
struct SongEnvelope {
    song: Option<RawSong>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct NavidromeSongRaw {
    id: String,
    path: Option<String>,
    genre: Option<String>,
    #[serde(default)]
    genres: Vec<RawNamedGenre>,
}

#[derive(Debug, Deserialize)]
struct ScanStatusEnvelope {
    #[serde(rename = "scanStatus")]
    scan_status: Option<RawScanStatus>,
}

#[derive(Debug, Default, Deserialize)]
struct RawScanStatus {
    #[serde(default)]
    scanning: bool,
    #[serde(default)]
    count: Option<u64>,
}

impl From<RawScanStatus> for ScanStatus {
    fn from(raw: RawScanStatus) -> Self {
        Self {
            scanning: raw.scanning,
            count: raw.count,
        }
    }
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawSong {
    id: String,
    title: String,
    artist: Option<String>,
    artist_id: Option<String>,
    album: Option<String>,
    album_id: Option<String>,
    duration: Option<u64>,
    track: Option<u32>,
    disc_number: Option<u32>,
    year: Option<u32>,
    cover_art: Option<String>,
    content_type: Option<String>,
    suffix: Option<String>,
    bit_rate: Option<u32>,
    bit_depth: Option<u32>,
    sampling_rate: Option<u32>,
    path: Option<String>,
    genre: Option<String>,
    #[serde(default)]
    genres: Vec<RawNamedGenre>,
    starred: Option<String>,
}

impl From<RawSong> for Track {
    fn from(raw: RawSong) -> Self {
        let genres = collect_genres(raw.genres, raw.genre.as_deref());
        Self {
            id: raw.id,
            title: raw.title,
            artist: raw.artist.unwrap_or_else(|| "Unknown Artist".into()),
            artist_id: raw.artist_id,
            album: raw.album.unwrap_or_else(|| "Unknown Album".into()),
            album_id: raw.album_id,
            duration_ms: raw.duration.unwrap_or(0).saturating_mul(1000),
            track_number: raw.track,
            disc_number: raw.disc_number,
            year: raw.year,
            cover_art_id: raw.cover_art,
            content_type: raw.content_type,
            suffix: raw.suffix,
            bit_rate: raw.bit_rate,
            bit_depth: raw.bit_depth,
            sampling_rate: raw.sampling_rate,
            genre: raw.genre,
            genres,
            starred: raw.starred.is_some(),
        }
    }
}

#[derive(Debug, Deserialize)]
struct ArtistsEnvelope {
    artists: Option<RawArtistsRoot>,
}

#[derive(Debug, Deserialize)]
struct RawArtistsRoot {
    #[serde(default)]
    index: Vec<RawArtistIndex>,
}

#[derive(Debug, Deserialize)]
struct RawArtistIndex {
    #[serde(default)]
    artist: Vec<RawArtist>,
}

#[derive(Debug, Deserialize)]
struct AlbumInfo2Envelope {
    #[serde(rename = "albumInfo")]
    album_info: Option<RawAlbumInfo2>,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawAlbumInfo2 {
    notes: Option<String>,
    music_brainz_id: Option<String>,
    last_fm_url: Option<String>,
}

#[derive(Debug, Deserialize)]
struct ArtistInfo2Envelope {
    #[serde(rename = "artistInfo2")]
    artist_info2: Option<RawArtistInfo2>,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawArtistInfo2 {
    biography: Option<String>,
    music_brainz_id: Option<String>,
    #[serde(default)]
    similar_artist: Vec<RawArtist>,
}

pub fn clean_biography_html(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    let mut in_tag = false;
    for ch in raw.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    let decoded = out
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ");
    let trimmed = decoded.trim();
    for marker in [
        "Read more on Last.fm",
        "Leia mais em Last.fm",
        "Leer más en Last.fm",
        "User-contributed text is available under",
    ] {
        if let Some(pos) = trimmed.find(marker) {
            return trimmed[..pos]
                .trim()
                .trim_end_matches('.')
                .trim()
                .to_owned()
                + ".";
        }
    }
    trimmed.to_owned()
}

#[derive(Debug, Deserialize)]
struct ArtistEnvelope {
    artist: Option<RawArtistWithAlbums>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawArtist {
    id: String,
    name: String,
    album_count: Option<u32>,
    cover_art: Option<String>,
    starred: Option<String>,
}

impl From<RawArtist> for Artist {
    fn from(raw: RawArtist) -> Self {
        Self {
            id: raw.id,
            name: raw.name,
            album_count: raw.album_count.unwrap_or(0),
            cover_art_id: raw.cover_art,
            starred: raw.starred.is_some(),
        }
    }
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawArtistWithAlbums {
    id: String,
    name: String,
    album_count: Option<u32>,
    cover_art: Option<String>,
    starred: Option<String>,
    #[serde(default)]
    album: Vec<RawAlbum>,
}

#[derive(Debug, Deserialize)]
struct PlaylistsEnvelope {
    playlists: Option<RawPlaylists>,
}

#[derive(Debug, Deserialize)]
struct RawPlaylists {
    #[serde(default)]
    playlist: Vec<RawPlaylist>,
}

#[derive(Debug, Deserialize)]
struct PlaylistEnvelope {
    playlist: Option<RawPlaylistWithEntries>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawPlaylist {
    id: String,
    name: String,
    song_count: Option<u32>,
    duration: Option<u64>,
    cover_art: Option<String>,
    comment: Option<String>,
}

impl From<RawPlaylist> for Playlist {
    fn from(raw: RawPlaylist) -> Self {
        Self {
            id: raw.id,
            name: raw.name,
            song_count: raw.song_count.unwrap_or(0),
            duration_ms: raw.duration.unwrap_or(0).saturating_mul(1000),
            cover_art_id: raw.cover_art,
            comment: raw.comment,
        }
    }
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawPlaylistWithEntries {
    id: String,
    name: String,
    song_count: Option<u32>,
    duration: Option<u64>,
    cover_art: Option<String>,
    comment: Option<String>,
    #[serde(default)]
    entry: Vec<RawSong>,
}

#[derive(Debug, Deserialize)]
struct Starred2Envelope {
    starred2: Option<RawStarred2>,
}

#[derive(Debug, Default, Deserialize)]
struct RawStarred2 {
    #[serde(default)]
    artist: Vec<RawArtist>,
    #[serde(default)]
    album: Vec<RawAlbum>,
    #[serde(default)]
    song: Vec<RawSong>,
}

#[derive(Debug, Deserialize)]
struct Search3Envelope {
    #[serde(rename = "searchResult3")]
    search_result3: Option<RawSearch3>,
}

#[derive(Debug, Default, Deserialize)]
struct RawSearch3 {
    #[serde(default)]
    artist: Vec<RawArtist>,
    #[serde(default)]
    album: Vec<RawAlbum>,
    #[serde(default)]
    song: Vec<RawSong>,
}

#[derive(Debug, Deserialize)]
struct RandomSongsEnvelope {
    #[serde(rename = "randomSongs")]
    random_songs: Option<RawRandomSongs>,
}

#[derive(Debug, Deserialize)]
struct SimilarSongs2Envelope {
    #[serde(rename = "similarSongs2")]
    similar_songs2: Option<RawRandomSongs>,
}

#[derive(Debug, Deserialize)]
struct TopSongsEnvelope {
    #[serde(rename = "topSongs")]
    top_songs: Option<RawRandomSongs>,
}

#[derive(Debug, Deserialize)]
struct RawRandomSongs {
    #[serde(default)]
    song: Vec<RawSong>,
}

#[derive(Debug, Deserialize)]
struct LyricsBySongIdEnvelope {
    #[serde(rename = "lyricsList")]
    lyrics_list: Option<RawLyricsList>,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawLyricsList {
    #[serde(default)]
    structured_lyrics: Vec<RawStructuredLyrics>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawStructuredLyrics {
    #[serde(default)]
    synced: bool,
    display_title: Option<String>,
    #[serde(default)]
    line: Vec<RawLyricsLine>,
}

#[derive(Debug, Deserialize)]
struct RawLyricsLine {
    start: Option<u64>,
    value: String,
}

#[derive(Debug, Deserialize)]
struct ClassicLyricsEnvelope {
    lyrics: Option<RawClassicLyrics>,
}

#[derive(Debug, Deserialize)]
struct RawClassicLyrics {
    value: Option<String>,
}

fn pick_structured_lyrics(env: LyricsBySongIdEnvelope) -> Option<Lyrics> {
    let entries = env.lyrics_list?.structured_lyrics;
    if entries.is_empty() {
        return None;
    }
    let chosen = entries
        .iter()
        .find(|e| e.synced && !e.line.is_empty())
        .or_else(|| entries.iter().find(|e| !e.line.is_empty()))?;
    let lines: Vec<LyricsLine> = chosen
        .line
        .iter()
        .map(|l| LyricsLine {
            start_ms: if chosen.synced { l.start } else { None },
            text: l.value.clone(),
        })
        .collect();
    Some(Lyrics {
        synced: chosen.synced,
        lines,
        source: chosen.display_title.clone(),
    })
}

fn parse_classic_lyrics(env: ClassicLyricsEnvelope) -> Option<Lyrics> {
    let text = env.lyrics?.value?;
    let lines: Vec<LyricsLine> = text
        .lines()
        .map(|l| LyricsLine {
            start_ms: None,
            text: l.to_owned(),
        })
        .collect();
    if lines.iter().all(|l| l.text.trim().is_empty()) {
        return None;
    }
    Some(Lyrics {
        synced: false,
        lines,
        source: None,
    })
}

#[derive(Deserialize)]
struct GenresEnvelope {
    genres: Option<GenresContainer>,
}

#[derive(Deserialize)]
struct GenresContainer {
    #[serde(default)]
    genre: Vec<RawGenre>,
}

#[derive(Deserialize)]
struct RawGenre {
    #[serde(default)]
    value: String,
    #[serde(rename = "songCount", default)]
    song_count: u32,
    #[serde(rename = "albumCount", default)]
    album_count: u32,
}

fn parse_genres_envelope(env: GenresEnvelope) -> Vec<Genre> {
    let mut list: Vec<Genre> = env
        .genres
        .map(|g| {
            g.genre
                .into_iter()
                .filter_map(|raw| {
                    let name = raw.value.trim().to_owned();
                    if name.is_empty() || raw.album_count == 0 {
                        return None;
                    }
                    Some(Genre {
                        name,
                        album_count: raw.album_count,
                        song_count: raw.song_count,
                    })
                })
                .collect()
        })
        .unwrap_or_default();
    list.sort_by(|a, b| {
        b.album_count
            .cmp(&a.album_count)
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });
    list
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_navidrome_album_list_fixture() {
        let json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "type": "navidrome",
                "openSubsonic": true,
                "albumList2": {
                    "album": [
                        {
                            "id": "al-1",
                            "name": "Clube da Esquina",
                            "artist": "Milton Nascimento",
                            "artistId": "ar-1",
                            "year": 1972,
                            "songCount": 21,
                            "duration": 3840,
                            "coverArt": "al-1",
                            "starred": "2026-10-01T12:00:00Z"
                        },
                        {
                            "id": "al-2",
                            "name": "Acabou Chorare"
                        }
                    ]
                }
            }
        }"#;

        let env: AlbumList2Envelope = parse_envelope(json.as_bytes()).unwrap();
        let albums: Vec<Album> = env
            .album_list2
            .unwrap()
            .album
            .into_iter()
            .map(Into::into)
            .collect();
        assert_eq!(albums.len(), 2);
        assert_eq!(albums[0].name, "Clube da Esquina");
        assert_eq!(albums[0].duration_ms, 3_840_000);
        assert!(albums[0].starred);
        assert_eq!(albums[1].artist, "Unknown Artist");
        assert!(!albums[1].starred);
    }

    #[test]
    fn parses_subsonic_error_envelope() {
        let json = r#"{
            "subsonic-response": {
                "status": "failed",
                "version": "1.16.1",
                "error": { "code": 40, "message": "Wrong username or password." }
            }
        }"#;

        let err = parse_envelope::<EmptyPayload>(json.as_bytes()).unwrap_err();
        match err {
            SubsonicError::Api { code, message } => {
                assert_eq!(code, 40);
                assert!(message.contains("Wrong username"));
            }
            other => panic!("expected api error, got {other:?}"),
        }
    }

    #[test]
    fn builds_salted_md5_stream_url() {
        let client =
            OpenSubsonicClient::new("http://navidrome.example.local:4533", "demo", "secret")
                .unwrap();
        let url = client.stream_url("track-42").unwrap();
        let query: std::collections::HashMap<_, _> = url.query_pairs().into_owned().collect();
        assert_eq!(url.path(), "/rest/stream.view");
        assert_eq!(query.get("u").map(String::as_str), Some("demo"));
        assert_eq!(query.get("id").map(String::as_str), Some("track-42"));
        assert_eq!(query.get("v").map(String::as_str), Some("1.16.1"));
        assert_eq!(query.get("c").map(String::as_str), Some("sarau"));
        let salt = query.get("s").unwrap();
        let expected_token = format!("{:x}", md5::compute(format!("secret{salt}")));
        assert_eq!(query.get("t").unwrap(), &expected_token);
    }

    #[test]
    fn builds_transcoded_stream_url_with_time_offset() {
        let client =
            OpenSubsonicClient::new("http://navidrome.example.local:4533", "demo", "secret")
                .unwrap();
        let max_br = 192u32.to_string();
        let offset = 75u64.to_string();
        let url = client
            .build_url(
                "stream",
                &[
                    ("id", "track-42"),
                    ("format", "mp3"),
                    ("maxBitRate", &max_br),
                    ("timeOffset", &offset),
                ],
            )
            .unwrap();
        let query: std::collections::HashMap<_, _> = url.query_pairs().into_owned().collect();
        assert_eq!(query.get("format").map(String::as_str), Some("mp3"));
        assert_eq!(query.get("maxBitRate").map(String::as_str), Some("192"));
        assert_eq!(query.get("timeOffset").map(String::as_str), Some("75"));
    }

    #[test]
    fn parses_synced_structured_lyrics_fixture() {
        let json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "lyricsList": {
                    "structuredLyrics": [
                        {
                            "synced": true,
                            "displayTitle": "Navidrome LRC",
                            "line": [
                                { "start": 12500, "value": "No trem das onze" },
                                { "start": 16200, "value": "Eu não posso ficar" }
                            ]
                        }
                    ]
                }
            }
        }"#;
        let env: LyricsBySongIdEnvelope = parse_envelope(json.as_bytes()).unwrap();
        let lyrics = pick_structured_lyrics(env).unwrap();
        assert!(lyrics.synced);
        assert_eq!(lyrics.lines.len(), 2);
        assert_eq!(lyrics.lines[0].start_ms, Some(12_500));
        assert_eq!(lyrics.lines[0].text, "No trem das onze");
        assert_eq!(lyrics.source.as_deref(), Some("Navidrome LRC"));
    }

    #[test]
    fn parses_unsynced_classic_lyrics_fixture() {
        let json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "lyrics": {
                    "artist": "Milton Nascimento",
                    "title": "Travessia",
                    "value": "Quando você foi embora\nFez-se noite em meu viver"
                }
            }
        }"#;
        let env: ClassicLyricsEnvelope = parse_envelope(json.as_bytes()).unwrap();
        let lyrics = parse_classic_lyrics(env).unwrap();
        assert!(!lyrics.synced);
        assert_eq!(lyrics.lines.len(), 2);
        assert_eq!(lyrics.lines[0].start_ms, None);
        assert_eq!(lyrics.lines[1].text, "Fez-se noite em meu viver");
    }

    #[test]
    fn parses_and_sorts_genres_fixture() {
        let json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "genres": {
                    "genre": [
                        { "value": "Jazz", "songCount": 40, "albumCount": 4 },
                        { "value": "Rock", "songCount": 120, "albumCount": 12 },
                        { "value": "Ambient", "songCount": 3, "albumCount": 0 },
                        { "value": "Alternative", "songCount": 80, "albumCount": 12 },
                        { "value": "", "songCount": 5, "albumCount": 2 }
                    ]
                }
            }
        }"#;
        let env: GenresEnvelope = parse_envelope(json.as_bytes()).unwrap();
        let genres = parse_genres_envelope(env);
        assert_eq!(genres.len(), 3);
        assert_eq!(genres[0].name, "Alternative");
        assert_eq!(genres[1].name, "Rock");
        assert_eq!(genres[2].name, "Jazz");
    }

    #[test]
    fn builds_filtered_random_songs_url() {
        let client =
            OpenSubsonicClient::new("http://navidrome.example.local:4533", "demo", "secret")
                .unwrap();
        let url = client
            .build_url(
                "getRandomSongs",
                &[
                    ("size", "40"),
                    ("genre", "Rock"),
                    ("fromYear", "1990"),
                    ("toYear", "1999"),
                ],
            )
            .unwrap();
        let query: std::collections::HashMap<_, _> = url.query_pairs().into_owned().collect();
        assert_eq!(url.path(), "/rest/getRandomSongs.view");
        assert_eq!(query.get("size").map(String::as_str), Some("40"));
        assert_eq!(query.get("genre").map(String::as_str), Some("Rock"));
        assert_eq!(query.get("fromYear").map(String::as_str), Some("1990"));
        assert_eq!(query.get("toYear").map(String::as_str), Some("1999"));
    }

    #[test]
    fn parses_similar_and_top_songs_fixtures() {
        let similar_json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "similarSongs2": {
                    "song": [{ "id": "t-1", "title": "Song A", "artist": "Artist X", "duration": 200 }]
                }
            }
        }"#;
        let top_json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "topSongs": {
                    "song": [{ "id": "t-2", "title": "Song B", "artist": "Artist Y", "duration": 180 }]
                }
            }
        }"#;
        let sim: SimilarSongs2Envelope = parse_envelope(similar_json.as_bytes()).unwrap();
        assert_eq!(sim.similar_songs2.unwrap().song[0].id, "t-1");
        let top: TopSongsEnvelope = parse_envelope(top_json.as_bytes()).unwrap();
        assert_eq!(top.top_songs.unwrap().song[0].id, "t-2");
    }

    #[test]
    fn home_shelf_defaults_new_fields_when_absent() {
        let json = r#"{"recent":[],"newest":[],"frequent":[],"random":[]}"#;
        let shelf: crate::domain::HomeShelf = serde_json::from_str(json).unwrap();
        assert!(shelf.top_artists.is_empty());
        assert!(shelf.top_genres.is_empty());
    }

    #[test]
    fn parses_album_detail_with_release_date_genres_and_audio_specs() {
        let json = r#"{
            "subsonic-response": {
                "status": "ok",
                "version": "1.16.1",
                "album": {
                    "id": "al-99",
                    "name": "Introduction to Mayhem",
                    "artist": "Primer 55",
                    "year": 2000,
                    "releaseDate": { "year": 2000 },
                    "originalReleaseDate": { "year": 2000, "month": 1, "day": 25 },
                    "songCount": 1,
                    "duration": 200,
                    "genre": "Alternative Metal",
                    "genres": [
                        { "name": "Alternative Metal" },
                        { "name": "Metal" },
                        { "name": "alternative metal" },
                        { "name": "Nu Metal" }
                    ],
                    "song": [
                        {
                            "id": "t-1",
                            "title": "Loose",
                            "duration": 200,
                            "suffix": "flac",
                            "bitRate": 1019,
                            "bitDepth": 16,
                            "samplingRate": 44100
                        }
                    ]
                }
            }
        }"#;
        let env: AlbumEnvelope = parse_envelope(json.as_bytes()).unwrap();
        let raw = env.album.unwrap();
        let release_date = pick_release_date(
            raw.original_release_date.as_ref(),
            raw.release_date.as_ref(),
            raw.year,
        );
        let genres = collect_genres(raw.genres, raw.genre.as_deref());
        let track: Track = raw.song.into_iter().next().unwrap().into();
        assert_eq!(release_date.as_deref(), Some("2000-01-25"));
        assert_eq!(genres, vec!["Alternative Metal", "Metal", "Nu Metal"]);
        assert_eq!(track.bit_depth, Some(16));
        assert_eq!(track.sampling_rate, Some(44_100));
    }
}

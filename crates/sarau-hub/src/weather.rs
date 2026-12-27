use std::sync::Mutex;
use std::time::{Duration, Instant};

use anyhow::{bail, Context, Result};
use reqwest::Client;
use serde::{Deserialize, Serialize};

use crate::coordinator::now_ms;
use crate::store::SessionStore;

const WEATHER_CONFIG_KEY: &str = "weather_location";
const CACHE_TTL: Duration = Duration::from_secs(15 * 60);
const METAR_MAX_DISTANCE_KM: f64 = 45.0;
const METAR_MAX_AGE_SECS: i64 = 150 * 60;
const METAR_MAX_FUTURE_SECS: i64 = 15 * 60;
const METAR_HIGH_CLOUD_BASE_FT: i32 = 18_000;

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct WeatherLocation {
    pub name: String,
    #[serde(default)]
    pub region: Option<String>,
    #[serde(default)]
    pub country: Option<String>,
    pub latitude: f64,
    pub longitude: f64,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct CurrentWeather {
    pub temperature_c: f64,
    pub apparent_c: f64,
    pub weather_code: i32,
    pub condition: String,
    pub is_day: bool,
    pub wind_kmh: f64,
    pub updated_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WeatherCurrentResponse {
    pub configured: bool,
    pub location: Option<WeatherLocation>,
    pub current: Option<CurrentWeather>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WeatherConfigResponse {
    pub location: Option<WeatherLocation>,
}

pub fn normalize_wmo_code(code: i32) -> &'static str {
    match code {
        0 | 1 => "clear",
        2 => "partly_cloudy",
        3 => "cloudy",
        45 | 48 => "fog",
        51 | 53 | 55 | 56 | 57 => "drizzle",
        61 | 63 | 65 | 66 | 67 | 80 | 81 | 82 => "rain",
        71 | 73 | 75 | 77 | 85 | 86 => "snow",
        95 | 96 | 99 => "storm",
        _ => "cloudy",
    }
}

struct CachedWeather {
    key: (i64, i64),
    fetched_at: Instant,
    data: CurrentWeather,
}

pub struct WeatherService {
    http: Client,
    cache: Mutex<Option<CachedWeather>>,
}

impl Default for WeatherService {
    fn default() -> Self {
        Self::new()
    }
}

impl WeatherService {
    pub fn new() -> Self {
        let http = Client::builder()
            .timeout(Duration::from_secs(8))
            .user_agent(concat!(
                "Sarau/",
                env!("CARGO_PKG_VERSION"),
                " (+https://github.com/burillomom/sarau)"
            ))
            .build()
            .unwrap_or_else(|_| Client::new());
        Self {
            http,
            cache: Mutex::new(None),
        }
    }

    pub async fn search_cities(&self, query: &str, lang: &str) -> Result<Vec<WeatherLocation>> {
        let trimmed = query.trim();
        if trimmed.len() < 2 {
            return Ok(Vec::new());
        }
        let lang_code = match lang.trim().to_lowercase().as_str() {
            l if l.starts_with("pt") => "pt",
            l if l.starts_with("es") => "es",
            _ => "en",
        };
        let resp = self
            .http
            .get("https://geocoding-api.open-meteo.com/v1/search")
            .query(&[
                ("name", trimmed),
                ("count", "6"),
                ("language", lang_code),
                ("format", "json"),
            ])
            .send()
            .await
            .context("open-meteo geocoding request failed")?
            .error_for_status()
            .context("open-meteo geocoding returned error status")?;
        let bytes = resp.bytes().await?;
        parse_geocoding_response(&bytes)
    }

    pub fn get_saved_location(&self, store: &SessionStore) -> Option<WeatherLocation> {
        let raw = store.get_setting(WEATHER_CONFIG_KEY).ok()??;
        serde_json::from_str::<WeatherLocation>(&raw).ok()
    }

    pub fn save_location(&self, store: &SessionStore, loc: &WeatherLocation) -> Result<()> {
        if !(-90.0..=90.0).contains(&loc.latitude) || !(-180.0..=180.0).contains(&loc.longitude) {
            bail!("invalid coordinates");
        }
        if loc.name.trim().is_empty() {
            bail!("location name is required");
        }
        let normalized = WeatherLocation {
            name: loc.name.trim().to_owned(),
            region: loc
                .region
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_owned),
            country: loc
                .country
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_owned),
            latitude: loc.latitude,
            longitude: loc.longitude,
        };
        let json = serde_json::to_string(&normalized)?;
        store.set_setting(WEATHER_CONFIG_KEY, &json)?;
        *self.cache.lock().expect("weather cache mutex poisoned") = None;
        Ok(())
    }

    pub fn clear_location(&self, store: &SessionStore) -> Result<()> {
        store.delete_setting(WEATHER_CONFIG_KEY)?;
        *self.cache.lock().expect("weather cache mutex poisoned") = None;
        Ok(())
    }

    pub async fn current_for(&self, lat: f64, lon: f64) -> Result<CurrentWeather> {
        if !(-90.0..=90.0).contains(&lat) || !(-180.0..=180.0).contains(&lon) {
            bail!("invalid coordinates");
        }
        let key = ((lat * 100.0).round() as i64, (lon * 100.0).round() as i64);
        {
            let guard = self.cache.lock().expect("weather cache mutex poisoned");
            if let Some(cached) = guard.as_ref() {
                if cached.key == key && cached.fetched_at.elapsed() < CACHE_TTL {
                    return Ok(cached.data.clone());
                }
            }
        }

        let lat_s = format!("{lat:.4}");
        let lon_s = format!("{lon:.4}");
        let om_fut = async {
            let resp = self
                .http
                .get("https://api.open-meteo.com/v1/forecast")
                .query(&[
                    ("latitude", lat_s.as_str()),
                    ("longitude", lon_s.as_str()),
                    (
                        "current",
                        "temperature_2m,apparent_temperature,weather_code,cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,precipitation,is_day,wind_speed_10m",
                    ),
                    ("timezone", "auto"),
                ])
                .send()
                .await
                .context("open-meteo forecast request failed")?
                .error_for_status()
                .context("open-meteo forecast returned error status")?;
            let bytes = resp.bytes().await?;
            parse_forecast_response(&bytes, now_ms())
        };
        let (om_res, metar_obs) = tokio::join!(om_fut, self.fetch_nearest_metar(lat, lon));
        let mut weather = om_res?;
        if let Some(obs) = metar_obs {
            weather.condition = obs.condition.to_owned();
            weather.weather_code = obs.weather_code;
            if let Some(temp_c) = obs.temp_c {
                weather.temperature_c = temp_c;
            }
        }

        *self.cache.lock().expect("weather cache mutex poisoned") = Some(CachedWeather {
            key,
            fetched_at: Instant::now(),
            data: weather.clone(),
        });

        Ok(weather)
    }

    async fn fetch_nearest_metar(&self, lat: f64, lon: f64) -> Option<MetarObservation> {
        let delta = 0.45;
        let min_lat = (lat - delta).max(-90.0);
        let max_lat = (lat + delta).min(90.0);
        let min_lon = (lon - delta).max(-180.0);
        let max_lon = (lon + delta).min(180.0);
        let bbox = format!("{min_lat:.2},{min_lon:.2},{max_lat:.2},{max_lon:.2}");

        let resp = self
            .http
            .get("https://aviationweather.gov/api/data/metar")
            .timeout(Duration::from_secs(4))
            .query(&[("bbox", bbox.as_str()), ("format", "json")])
            .send()
            .await
            .ok()?
            .error_for_status()
            .ok()?;
        let bytes = resp.bytes().await.ok()?;
        let now_secs = (now_ms() / 1000) as i64;
        select_best_metar(&bytes, lat, lon, now_secs)
    }
}

#[derive(Debug, Deserialize)]
struct GeocodingEnvelope {
    #[serde(default)]
    results: Vec<GeocodingItem>,
}

#[derive(Debug, Deserialize)]
struct GeocodingItem {
    name: String,
    #[serde(default)]
    admin1: Option<String>,
    #[serde(default)]
    country: Option<String>,
    latitude: f64,
    longitude: f64,
}

fn parse_geocoding_response(bytes: &[u8]) -> Result<Vec<WeatherLocation>> {
    let env: GeocodingEnvelope =
        serde_json::from_slice(bytes).context("invalid open-meteo geocoding payload")?;
    Ok(env
        .results
        .into_iter()
        .map(|item| WeatherLocation {
            name: item.name,
            region: item.admin1,
            country: item.country,
            latitude: item.latitude,
            longitude: item.longitude,
        })
        .collect())
}

#[derive(Debug, Deserialize)]
struct ForecastEnvelope {
    current: ForecastCurrent,
}

#[derive(Debug, Deserialize)]
struct ForecastCurrent {
    temperature_2m: f64,
    apparent_temperature: f64,
    weather_code: i32,
    #[serde(default)]
    #[allow(dead_code)]
    cloud_cover: Option<f64>,
    #[serde(default)]
    cloud_cover_low: Option<f64>,
    #[serde(default)]
    cloud_cover_mid: Option<f64>,
    #[serde(default)]
    cloud_cover_high: Option<f64>,
    #[serde(default)]
    precipitation: Option<f64>,
    is_day: i32,
    wind_speed_10m: f64,
}

fn derive_open_meteo_condition(c: &ForecastCurrent) -> (&'static str, i32) {
    if !(0..=3).contains(&c.weather_code) || c.precipitation.unwrap_or(0.0) >= 0.1 {
        return (normalize_wmo_code(c.weather_code), c.weather_code);
    }
    if let (Some(low), Some(mid), Some(high)) =
        (c.cloud_cover_low, c.cloud_cover_mid, c.cloud_cover_high)
    {
        let effective = low.max(mid * 0.85).max(low * 0.6 + mid * 0.5 + high * 0.25);
        if effective < 30.0 {
            ("clear", 0)
        } else if effective < 75.0 {
            ("partly_cloudy", 2)
        } else {
            ("cloudy", 3)
        }
    } else {
        (normalize_wmo_code(c.weather_code), c.weather_code)
    }
}

fn parse_forecast_response(bytes: &[u8], updated_at_ms: u64) -> Result<CurrentWeather> {
    let env: ForecastEnvelope =
        serde_json::from_slice(bytes).context("invalid open-meteo forecast payload")?;
    let c = env.current;
    let (condition, weather_code) = derive_open_meteo_condition(&c);
    Ok(CurrentWeather {
        temperature_c: c.temperature_2m,
        apparent_c: c.apparent_temperature,
        weather_code,
        condition: condition.to_owned(),
        is_day: c.is_day == 1,
        wind_kmh: c.wind_speed_10m,
        updated_at_ms,
    })
}

#[derive(Debug, Clone, PartialEq)]
struct MetarObservation {
    condition: &'static str,
    weather_code: i32,
    temp_c: Option<f64>,
}

#[derive(Debug, Deserialize)]
struct MetarEntry {
    #[serde(default)]
    lat: Option<f64>,
    #[serde(default)]
    lon: Option<f64>,
    #[serde(rename = "obsTime", default)]
    obs_time: Option<i64>,
    #[serde(default)]
    temp: Option<f64>,
    #[serde(default)]
    cover: Option<String>,
    #[serde(rename = "wxString", default)]
    wx_string: Option<String>,
    #[serde(default)]
    clouds: Option<Vec<MetarCloud>>,
}

#[derive(Debug, Deserialize)]
struct MetarCloud {
    #[serde(default)]
    cover: Option<String>,
    #[serde(default)]
    base: Option<i32>,
}

fn haversine_km(lat1: f64, lon1: f64, lat2: f64, lon2: f64) -> f64 {
    const EARTH_RADIUS_KM: f64 = 6371.0;
    let d_lat = (lat2 - lat1).to_radians();
    let d_lon = (lon2 - lon1).to_radians();
    let a = (d_lat / 2.0).sin().powi(2)
        + lat1.to_radians().cos() * lat2.to_radians().cos() * (d_lon / 2.0).sin().powi(2);
    2.0 * EARTH_RADIUS_KM * a.sqrt().min(1.0).asin()
}

fn parse_wx_phenomena(wx_string: &str) -> Option<(&'static str, i32)> {
    let mut best: Option<(u8, &'static str, i32)> = None;
    for raw in wx_string.split_whitespace() {
        let mut token = raw.to_ascii_uppercase();
        while let Some(stripped) = token
            .strip_prefix('+')
            .or_else(|| token.strip_prefix('-'))
            .or_else(|| token.strip_prefix("VC"))
        {
            token = stripped.to_owned();
        }
        let candidate = if token.contains("TS") {
            Some((5, "storm", 95))
        } else if ["SN", "SG", "PL", "GR", "GS", "IC"]
            .iter()
            .any(|p| token.contains(p))
        {
            Some((4, "snow", 73))
        } else if token.contains("RA") || token.contains("SH") {
            Some((3, "rain", 61))
        } else if token.contains("DZ") {
            Some((2, "drizzle", 53))
        } else if ["FG", "BR", "HZ", "FU"].iter().any(|p| token.contains(p)) {
            Some((1, "fog", 45))
        } else {
            None
        };
        if let Some(cand) = candidate {
            if best.is_none_or(|b| cand.0 > b.0) {
                best = Some(cand);
            }
        }
    }
    best.map(|(_, cond, code)| (cond, code))
}

fn cover_rank(cover: &str, high_only: bool) -> Option<(u8, &'static str, i32)> {
    match cover.trim().to_ascii_uppercase().as_str() {
        "OVC" | "OVX" | "BKN" if high_only => Some((1, "partly_cloudy", 2)),
        "OVC" | "OVX" | "BKN" => Some((2, "cloudy", 3)),
        "SCT" => Some((1, "partly_cloudy", 2)),
        "FEW" | "CLR" | "SKC" | "CAVOK" | "NSC" | "NCD" => Some((0, "clear", 0)),
        _ => None,
    }
}

fn metar_to_condition(
    wx_string: Option<&str>,
    cover: Option<&str>,
    clouds: &[MetarCloud],
) -> Option<(&'static str, i32)> {
    if let Some(wx) = wx_string.map(str::trim).filter(|s| !s.is_empty()) {
        if let Some(parsed) = parse_wx_phenomena(wx) {
            return Some(parsed);
        }
    }

    if !clouds.is_empty() {
        let mut best: Option<(u8, &'static str, i32)> = None;
        for layer in clouds {
            let Some(c) = layer.cover.as_deref() else {
                continue;
            };
            let high_only = layer.base.is_some_and(|b| b >= METAR_HIGH_CLOUD_BASE_FT);
            if let Some(cand) = cover_rank(c, high_only) {
                if best.is_none_or(|b| cand.0 > b.0) {
                    best = Some(cand);
                }
            }
        }
        if let Some((_, cond, code)) = best {
            return Some((cond, code));
        }
    }

    cover
        .and_then(|c| cover_rank(c, false))
        .map(|(_, cond, code)| (cond, code))
}

fn select_best_metar(bytes: &[u8], lat: f64, lon: f64, now_secs: i64) -> Option<MetarObservation> {
    if bytes.iter().all(|b| b.is_ascii_whitespace()) {
        return None;
    }
    let entries: Vec<MetarEntry> = serde_json::from_slice(bytes).ok()?;
    let mut best: Option<(f64, MetarObservation)> = None;

    for entry in entries {
        let (Some(s_lat), Some(s_lon), Some(obs_time)) = (entry.lat, entry.lon, entry.obs_time)
        else {
            continue;
        };
        let age = now_secs - obs_time;
        if !(-METAR_MAX_FUTURE_SECS..=METAR_MAX_AGE_SECS).contains(&age) {
            continue;
        }
        let dist_km = haversine_km(lat, lon, s_lat, s_lon);
        if dist_km > METAR_MAX_DISTANCE_KM {
            continue;
        }
        let clouds = entry.clouds.as_deref().unwrap_or(&[]);
        let Some((condition, weather_code)) =
            metar_to_condition(entry.wx_string.as_deref(), entry.cover.as_deref(), clouds)
        else {
            continue;
        };
        if best.as_ref().is_none_or(|(d, _)| dist_km < *d) {
            best = Some((
                dist_km,
                MetarObservation {
                    condition,
                    weather_code,
                    temp_c: entry.temp,
                },
            ));
        }
    }

    best.map(|(_, obs)| obs)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_wmo_weather_codes() {
        assert_eq!(normalize_wmo_code(0), "clear");
        assert_eq!(normalize_wmo_code(1), "clear");
        assert_eq!(normalize_wmo_code(2), "partly_cloudy");
        assert_eq!(normalize_wmo_code(3), "cloudy");
        assert_eq!(normalize_wmo_code(45), "fog");
        assert_eq!(normalize_wmo_code(53), "drizzle");
        assert_eq!(normalize_wmo_code(61), "rain");
        assert_eq!(normalize_wmo_code(80), "rain");
        assert_eq!(normalize_wmo_code(73), "snow");
        assert_eq!(normalize_wmo_code(95), "storm");
        assert_eq!(normalize_wmo_code(999), "cloudy");
    }

    #[test]
    fn discounts_high_cirrus_in_open_meteo_cloud_layers() {
        let cirrus_only = r#"{
            "current": {
                "temperature_2m": 25.7,
                "apparent_temperature": 30.5,
                "weather_code": 3,
                "cloud_cover": 91,
                "cloud_cover_low": 0,
                "cloud_cover_mid": 1,
                "cloud_cover_high": 90,
                "precipitation": 0.0,
                "is_day": 1,
                "wind_speed_10m": 8.5
            }
        }"#;
        let w = parse_forecast_response(cirrus_only.as_bytes(), 1).unwrap();
        assert_eq!(w.condition, "clear");
        assert_eq!(w.weather_code, 0);

        let mixed_mid_high = r#"{
            "current": {
                "temperature_2m": 26.0,
                "apparent_temperature": 29.0,
                "weather_code": 3,
                "cloud_cover": 95,
                "cloud_cover_low": 0,
                "cloud_cover_mid": 16,
                "cloud_cover_high": 90,
                "precipitation": 0.0,
                "is_day": 1,
                "wind_speed_10m": 5.0
            }
        }"#;
        let w2 = parse_forecast_response(mixed_mid_high.as_bytes(), 1).unwrap();
        assert_eq!(w2.condition, "partly_cloudy");
        assert_eq!(w2.weather_code, 2);

        let overcast_low = r#"{
            "current": {
                "temperature_2m": 20.0,
                "apparent_temperature": 20.0,
                "weather_code": 3,
                "cloud_cover": 95,
                "cloud_cover_low": 85,
                "cloud_cover_mid": 70,
                "cloud_cover_high": 50,
                "precipitation": 0.0,
                "is_day": 1,
                "wind_speed_10m": 12.0
            }
        }"#;
        let w3 = parse_forecast_response(overcast_low.as_bytes(), 1).unwrap();
        assert_eq!(w3.condition, "cloudy");
        assert_eq!(w3.weather_code, 3);

        let rainy = r#"{
            "current": {
                "temperature_2m": 20.0,
                "apparent_temperature": 20.0,
                "weather_code": 61,
                "cloud_cover": 95,
                "cloud_cover_low": 85,
                "cloud_cover_mid": 70,
                "cloud_cover_high": 50,
                "precipitation": 1.2,
                "is_day": 1,
                "wind_speed_10m": 12.0
            }
        }"#;
        let w4 = parse_forecast_response(rainy.as_bytes(), 1).unwrap();
        assert_eq!(w4.condition, "rain");
        assert_eq!(w4.weather_code, 61);
    }

    #[test]
    fn selects_nearest_fresh_metar_and_maps_conditions() {
        let now = 1_797_831_272_i64;
        let rio_json = format!(
            r#"[
                {{
                    "icaoId": "SBGL",
                    "obsTime": {},
                    "temp": 25,
                    "lat": -22.815,
                    "lon": -43.261,
                    "cover": "BKN",
                    "clouds": [{{"cover": "BKN", "base": 2500}}]
                }},
                {{
                    "icaoId": "SBRJ",
                    "obsTime": {},
                    "temp": 26,
                    "lat": -22.91,
                    "lon": -43.163,
                    "cover": "FEW",
                    "clouds": [{{"cover": "FEW", "base": 3000}}]
                }}
            ]"#,
            now - 1000,
            now - 1000
        );
        let obs = select_best_metar(rio_json.as_bytes(), -22.90642, -43.18223, now).unwrap();
        assert_eq!(obs.condition, "clear");
        assert_eq!(obs.weather_code, 0);
        assert_eq!(obs.temp_c, Some(26.0));

        // CAVOK with empty clouds array
        let cavok = format!(
            r#"[{{"obsTime": {}, "temp": 22, "lat": -23.627, "lon": -46.655, "cover": "CAVOK", "clouds": []}}]"#,
            now - 600
        );
        assert_eq!(
            select_best_metar(cavok.as_bytes(), -23.5475, -46.6361, now)
                .unwrap()
                .condition,
            "clear"
        );

        // Stale (>2.5h) and distant (>45km) are ignored
        let stale_and_far = format!(
            r#"[
                {{"obsTime": {}, "temp": 22, "lat": -22.91, "lon": -43.163, "cover": "CLR", "clouds": []}},
                {{"obsTime": {}, "temp": 22, "lat": -23.5, "lon": -43.163, "cover": "CLR", "clouds": []}}
            ]"#,
            now - 10_000,
            now - 600
        );
        assert!(select_best_metar(stale_and_far.as_bytes(), -22.90642, -43.18223, now).is_none());

        // Sky cover and weather phenomena mappings
        assert_eq!(
            metar_to_condition(
                None,
                Some("BKN"),
                &[MetarCloud {
                    cover: Some("BKN".into()),
                    base: Some(2500)
                }]
            ),
            Some(("cloudy", 3))
        );
        assert_eq!(
            metar_to_condition(
                None,
                Some("BKN"),
                &[MetarCloud {
                    cover: Some("BKN".into()),
                    base: Some(22000)
                }]
            ),
            Some(("partly_cloudy", 2))
        );
        assert_eq!(
            metar_to_condition(
                None,
                Some("SCT"),
                &[MetarCloud {
                    cover: Some("SCT".into()),
                    base: Some(4000)
                }]
            ),
            Some(("partly_cloudy", 2))
        );
        assert_eq!(
            metar_to_condition(Some("-TSRA"), None, &[]),
            Some(("storm", 95))
        );
        assert_eq!(
            metar_to_condition(Some("-RA"), None, &[]),
            Some(("rain", 61))
        );
        assert_eq!(metar_to_condition(Some("BR"), None, &[]), Some(("fog", 45)));
    }

    #[test]
    fn parses_open_meteo_fixtures() {
        let geo = r#"{
            "results": [
                {
                    "name": "São Paulo",
                    "admin1": "São Paulo",
                    "country": "Brazil",
                    "latitude": -23.5475,
                    "longitude": -46.6361
                }
            ]
        }"#;
        let locs = parse_geocoding_response(geo.as_bytes()).unwrap();
        assert_eq!(locs.len(), 1);
        assert_eq!(locs[0].name, "São Paulo");
        assert_eq!(locs[0].region.as_deref(), Some("São Paulo"));
        assert_eq!(locs[0].country.as_deref(), Some("Brazil"));

        let forecast = r#"{
            "current": {
                "temperature_2m": 19.4,
                "apparent_temperature": 18.8,
                "weather_code": 61,
                "is_day": 0,
                "wind_speed_10m": 11.2
            }
        }"#;
        let weather = parse_forecast_response(forecast.as_bytes(), 123_456).unwrap();
        assert_eq!(weather.condition, "rain");
        assert!(!weather.is_day);
        assert!((weather.temperature_c - 19.4).abs() < 0.01);
        assert_eq!(weather.updated_at_ms, 123_456);
    }
}

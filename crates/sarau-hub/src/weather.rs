use std::sync::Mutex;
use std::time::{Duration, Instant};

use anyhow::{bail, Context, Result};
use reqwest::Client;
use serde::{Deserialize, Serialize};

use crate::coordinator::now_ms;
use crate::store::SessionStore;

const WEATHER_CONFIG_KEY: &str = "weather_location";
const CACHE_TTL: Duration = Duration::from_secs(30 * 60);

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
        0 => "clear",
        1 | 2 => "partly_cloudy",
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
            .user_agent("Sarau/0.3 (+https://github.com/burillomom/sarau)")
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
        let resp = self
            .http
            .get("https://api.open-meteo.com/v1/forecast")
            .query(&[
                ("latitude", lat_s.as_str()),
                ("longitude", lon_s.as_str()),
                (
                    "current",
                    "temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m",
                ),
                ("timezone", "auto"),
            ])
            .send()
            .await
            .context("open-meteo forecast request failed")?
            .error_for_status()
            .context("open-meteo forecast returned error status")?;
        let bytes = resp.bytes().await?;
        let weather = parse_forecast_response(&bytes, now_ms())?;

        *self.cache.lock().expect("weather cache mutex poisoned") = Some(CachedWeather {
            key,
            fetched_at: Instant::now(),
            data: weather.clone(),
        });

        Ok(weather)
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
    is_day: i32,
    wind_speed_10m: f64,
}

fn parse_forecast_response(bytes: &[u8], updated_at_ms: u64) -> Result<CurrentWeather> {
    let env: ForecastEnvelope =
        serde_json::from_slice(bytes).context("invalid open-meteo forecast payload")?;
    let c = env.current;
    Ok(CurrentWeather {
        temperature_c: c.temperature_2m,
        apparent_c: c.apparent_temperature,
        weather_code: c.weather_code,
        condition: normalize_wmo_code(c.weather_code).to_owned(),
        is_day: c.is_day == 1,
        wind_kmh: c.wind_speed_10m,
        updated_at_ms,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_wmo_weather_codes() {
        assert_eq!(normalize_wmo_code(0), "clear");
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

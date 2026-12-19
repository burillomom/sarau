use std::collections::BTreeMap;
use std::sync::RwLock;

use anyhow::{bail, Context, Result};
use reqwest::header::{
    HeaderMap, ACCEPT, ACCEPT_LANGUAGE, COOKIE, ORIGIN, REFERER, SET_COOKIE, USER_AGENT,
};
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::coordinator::now_ms;
use crate::store::SessionStore;

pub const ALEXA_REMOTE_SETTINGS_KEY: &str = "alexa_remote_config";
pub const API_CALL_VERSION: &str = "2.2.651540.0";
pub const API_CALL_USER_AGENT: &str = "AmazonWebView/Amazon Alexa/2.2.651540.0/iOS/18.3.1/iPhone";
pub const DEFAULT_BROWSER_USER_AGENT: &str =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

pub const CSRF_PATHS: &[&str] = &[
    "/api/language",
    "/spa/index.html",
    "/api/devices-v2/device?cached=false",
    "/templates/oobe/d-device-pick.handlebars",
    "/api/strings",
];

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AlexaRemoteConfig {
    #[serde(default = "default_domain")]
    pub domain: String,
    #[serde(default = "default_locale")]
    pub locale: String,
    #[serde(default = "default_invocation")]
    pub invocation: String,
    #[serde(default)]
    pub cookie: String,
    #[serde(default)]
    pub refresh_token: Option<String>,
    #[serde(default)]
    pub device_serial: Option<String>,
    #[serde(default)]
    pub refreshed_at_ms: Option<u64>,
}

fn default_domain() -> String {
    "amazon.com.br".into()
}

fn default_locale() -> String {
    "pt-BR".into()
}

fn default_invocation() -> String {
    "sarau".into()
}

pub fn normalize_amazon_domain(raw: &str) -> String {
    let cleaned = raw
        .trim()
        .trim_start_matches("https://")
        .trim_start_matches("http://")
        .split('/')
        .next()
        .unwrap_or("")
        .trim_start_matches("www.")
        .trim_start_matches("alexa.")
        .trim_end_matches('.')
        .to_ascii_lowercase();
    if cleaned.is_empty() {
        default_domain()
    } else {
        cleaned
    }
}

pub fn is_valid_amazon_domain(domain: &str) -> bool {
    let d = domain.trim().to_ascii_lowercase();
    if !d.starts_with("amazon.") {
        return false;
    }
    let labels: Vec<&str> = d.split('.').collect();
    if !(2..=3).contains(&labels.len()) {
        return false;
    }
    labels
        .iter()
        .all(|l| !l.is_empty() && l.chars().all(|c| c.is_ascii_alphanumeric()))
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AlexaEchoDevice {
    pub serial: String,
    pub device_type: String,
    pub customer_id: String,
    pub name: String,
    pub family: String,
    pub online: bool,
}

pub fn parse_cookie_map(header: &str) -> BTreeMap<String, String> {
    let mut map = BTreeMap::new();
    for part in header.split(';') {
        let trimmed = part.trim();
        if let Some((name, value)) = trimmed.split_once('=') {
            let k = name.trim();
            let v = value.trim();
            if !k.is_empty() && !v.is_empty() {
                if k == "ap-fid" && v == "\"\"" {
                    continue;
                }
                map.insert(k.to_owned(), v.to_owned());
            }
        }
    }
    map
}

pub fn format_cookie_map(map: &BTreeMap<String, String>) -> String {
    map.iter()
        .map(|(k, v)| format!("{k}={v}"))
        .collect::<Vec<_>>()
        .join("; ")
}

pub fn merge_set_cookies(map: &mut BTreeMap<String, String>, headers: &HeaderMap) {
    for header in headers.get_all(SET_COOKIE).iter() {
        if let Ok(raw) = header.to_str() {
            if let Some(pair) = raw.split(';').next() {
                if let Some((name, value)) = pair.split_once('=') {
                    let k = name.trim();
                    let v = value.trim();
                    if k.is_empty() || v.is_empty() || (k == "ap-fid" && v == "\"\"") {
                        continue;
                    }
                    map.insert(k.to_owned(), v.to_owned());
                }
            }
        }
    }
}

pub fn extract_csrf(cookie_header: &str) -> Option<String> {
    for part in cookie_header.split(';') {
        let trimmed = part.trim();
        if let Some(val) = trimmed.strip_prefix("csrf=") {
            let clean = val.trim().trim_matches('"');
            if !clean.is_empty() {
                return Some(clean.to_owned());
            }
        }
    }
    None
}

pub async fn exchange_refresh_token_for_cookies(
    http: &Client,
    domain: &str,
    locale: &str,
    refresh_token: &str,
) -> Result<String> {
    let domain = normalize_amazon_domain(domain);
    if !is_valid_amazon_domain(&domain) {
        bail!("Invalid Amazon domain: {domain}");
    }

    let form = [
        ("di.os.name", "iOS"),
        ("app_version", API_CALL_VERSION),
        ("domain", &format!(".{domain}")),
        ("source_token", refresh_token),
        ("requested_token_type", "auth_cookies"),
        ("source_token_type", "refresh_token"),
        ("di.hw.version", "iPhone"),
        ("di.sdk.version", "6.12.4"),
        ("app_name", "Sarau"),
        ("di.os.version", "18.3.1"),
    ];

    let resp = http
        .post(format!("https://www.{domain}/ap/exchangetoken/cookies"))
        .header(USER_AGENT, API_CALL_USER_AGENT)
        .header(ACCEPT_LANGUAGE, locale)
        .header(ACCEPT, "*/*")
        .header("x-amzn-identity-auth-domain", format!("api.{domain}"))
        .form(&form)
        .send()
        .await
        .context("failed to exchange refresh token for Alexa cookies")?;

    let status = resp.status();
    let mut cookie_map = BTreeMap::new();
    merge_set_cookies(&mut cookie_map, resp.headers());

    if !status.is_success() {
        bail!("Amazon exchangetoken/cookies returned HTTP {status}");
    }

    let body: Value = resp
        .json()
        .await
        .context("failed to parse exchangetoken/cookies JSON")?;

    let domain_key = format!(".{domain}");
    let cookies_arr = body["response"]["tokens"]["cookies"][&domain_key]
        .as_array()
        .with_context(|| format!("No cookies for {domain_key} in token exchange response"))?;

    for item in cookies_arr {
        if let (Some(name), Some(value)) = (item["Name"].as_str(), item["Value"].as_str()) {
            let k = name.trim();
            let v = value.trim();
            if !k.is_empty() && !v.is_empty() {
                cookie_map.insert(k.to_owned(), v.to_owned());
            }
        }
    }

    Ok(format_cookie_map(&cookie_map))
}

pub async fn fetch_csrf_and_merge_cookies(
    http: &Client,
    domain: &str,
    cookie_header: &str,
) -> Result<(String, String)> {
    if let Some(existing) = extract_csrf(cookie_header) {
        return Ok((cookie_header.to_owned(), existing));
    }

    let domain = normalize_amazon_domain(domain);
    let base = format!("https://alexa.{domain}");
    let mut map = parse_cookie_map(cookie_header);

    for path in CSRF_PATHS {
        let cookie_str = format_cookie_map(&map);
        let resp = http
            .get(format!("{base}{path}"))
            .header(COOKIE, &cookie_str)
            .header(ACCEPT, "*/*")
            .header(USER_AGENT, DEFAULT_BROWSER_USER_AGENT)
            .header(ORIGIN, &base)
            .header(REFERER, format!("{base}/spa/index.html"))
            .send()
            .await;

        if let Ok(resp) = resp {
            merge_set_cookies(&mut map, resp.headers());
            if let Some(token) = map.get("csrf").cloned() {
                let clean = token.trim_matches('"').to_owned();
                if !clean.is_empty() {
                    return Ok((format_cookie_map(&map), clean));
                }
            }
        }
    }

    bail!(
        "Could not obtain CSRF token from alexa.{domain}. Check if the Amazon session is still valid."
    )
}

fn parse_devices_response(json: &Value) -> Vec<AlexaEchoDevice> {
    let Some(arr) = json["devices"].as_array() else {
        return Vec::new();
    };
    arr.iter()
        .filter_map(|raw| {
            let online = raw["online"].as_bool().unwrap_or(false);
            if !online {
                return None;
            }
            let family = raw["deviceFamily"].as_str().unwrap_or("").to_uppercase();
            if matches!(
                family.as_str(),
                "VOX" | "TABLET" | "FIRE_TV" | "THIS_DEVICE" | "WHA"
            ) {
                return None;
            }
            let has_audio_player = raw["capabilities"]
                .as_array()
                .map(|caps| caps.iter().any(|c| c.as_str() == Some("AUDIO_PLAYER")))
                .unwrap_or(false);
            if !has_audio_player {
                return None;
            }

            let serial = raw["serialNumber"].as_str()?.to_owned();
            let device_type = raw["deviceType"].as_str()?.to_owned();
            let customer_id = raw["deviceOwnerCustomerId"]
                .as_str()
                .unwrap_or("")
                .to_owned();
            let name = raw["accountName"]
                .as_str()
                .filter(|s| !s.trim().is_empty())
                .unwrap_or(&serial)
                .to_owned();

            Some(AlexaEchoDevice {
                serial,
                device_type,
                customer_id,
                name,
                family,
                online,
            })
        })
        .collect()
}

pub fn build_text_command_body(echo: &AlexaEchoDevice, locale: &str, text: &str) -> Value {
    let sequence = json!({
        "@type": "com.amazon.alexa.behaviors.model.Sequence",
        "startNode": {
            "@type": "com.amazon.alexa.behaviors.model.ParallelNode",
            "nodesToExecute": [
                {
                    "@type": "com.amazon.alexa.behaviors.model.OpaquePayloadOperationNode",
                    "type": "Alexa.TextCommand",
                    "skillId": "amzn1.ask.1p.tellalexa",
                    "operationPayload": {
                        "deviceType": echo.device_type,
                        "deviceSerialNumber": echo.serial,
                        "locale": locale,
                        "customerId": echo.customer_id,
                        "text": text,
                    }
                }
            ]
        }
    });

    json!({
        "behaviorId": "PREVIEW",
        "sequenceJson": sequence.to_string(),
        "status": "ENABLED",
    })
}

pub fn build_volume_body(echo: &AlexaEchoDevice, locale: &str, volume: u8) -> Value {
    let sequence = json!({
        "@type": "com.amazon.alexa.behaviors.model.Sequence",
        "startNode": {
            "@type": "com.amazon.alexa.behaviors.model.ParallelNode",
            "nodesToExecute": [
                {
                    "@type": "com.amazon.alexa.behaviors.model.OpaquePayloadOperationNode",
                    "type": "Alexa.DeviceControls.Volume",
                    "operationPayload": {
                        "deviceType": echo.device_type,
                        "deviceSerialNumber": echo.serial,
                        "locale": locale,
                        "customerId": echo.customer_id,
                        "value": volume.min(100),
                    }
                }
            ]
        }
    });

    json!({
        "behaviorId": "PREVIEW",
        "sequenceJson": sequence.to_string(),
        "status": "ENABLED",
    })
}

pub struct AlexaRemoteClient {
    http: Client,
    pub config: AlexaRemoteConfig,
    cookie: RwLock<String>,
    csrf: RwLock<Option<String>>,
    refreshed_at_ms: RwLock<Option<u64>>,
    store: Option<SessionStore>,
}

impl AlexaRemoteClient {
    pub fn new(mut config: AlexaRemoteConfig) -> Result<Self> {
        config.domain = normalize_amazon_domain(&config.domain);
        if !is_valid_amazon_domain(&config.domain) {
            bail!("Invalid Amazon domain: {}", config.domain);
        }
        if config.locale.trim().is_empty() {
            config.locale = default_locale();
        }
        if config.invocation.trim().is_empty() {
            config.invocation = default_invocation();
        }
        config.cookie = config.cookie.trim().to_owned();
        config.refresh_token = config
            .refresh_token
            .map(|t| t.trim().to_owned())
            .filter(|t| !t.is_empty());

        if config.cookie.is_empty() && config.refresh_token.is_none() {
            bail!("Amazon cookie or refresh token is required");
        }

        let initial_csrf = extract_csrf(&config.cookie);
        let initial_cookie = config.cookie.clone();
        let initial_refreshed = config.refreshed_at_ms;
        let http = Client::builder()
            .build()
            .context("failed to build Alexa Remote HTTP client")?;

        Ok(Self {
            http,
            config,
            cookie: RwLock::new(initial_cookie),
            csrf: RwLock::new(initial_csrf),
            refreshed_at_ms: RwLock::new(initial_refreshed),
            store: None,
        })
    }

    pub fn with_store(mut self, store: SessionStore) -> Self {
        self.store = Some(store);
        self
    }

    pub fn has_refresh_token(&self) -> bool {
        self.config.refresh_token.is_some()
    }

    pub fn current_config(&self) -> AlexaRemoteConfig {
        let mut cfg = self.config.clone();
        cfg.cookie = self.cookie.read().map(|g| g.clone()).unwrap_or_default();
        cfg.refreshed_at_ms = self.refreshed_at_ms.read().ok().and_then(|g| *g);
        cfg
    }

    fn base_url(&self) -> String {
        format!("https://alexa.{}", self.config.domain)
    }

    fn current_cookie(&self) -> String {
        self.cookie.read().map(|g| g.clone()).unwrap_or_default()
    }

    pub async fn refresh_cookies(&self) -> Result<AlexaRemoteConfig> {
        let refresh_token = self
            .config
            .refresh_token
            .as_deref()
            .ok_or_else(|| anyhow::anyhow!("No Amazon refresh token available"))?;

        let raw_cookie = exchange_refresh_token_for_cookies(
            &self.http,
            &self.config.domain,
            &self.config.locale,
            refresh_token,
        )
        .await?;

        let (updated_cookie, csrf) =
            fetch_csrf_and_merge_cookies(&self.http, &self.config.domain, &raw_cookie).await?;

        let now = now_ms();
        if let Ok(mut guard) = self.cookie.write() {
            *guard = updated_cookie;
        }
        if let Ok(mut guard) = self.csrf.write() {
            *guard = Some(csrf);
        }
        if let Ok(mut guard) = self.refreshed_at_ms.write() {
            *guard = Some(now);
        }

        let snapshot = self.current_config();
        if let Some(store) = &self.store {
            if let Ok(serialized) = serde_json::to_string(&snapshot) {
                let _ = store.set_setting(ALEXA_REMOTE_SETTINGS_KEY, &serialized);
            }
        }
        Ok(snapshot)
    }

    pub async fn ensure_csrf(&self) -> Result<String> {
        if let Some(existing) = self.csrf.read().ok().and_then(|g| g.clone()) {
            return Ok(existing);
        }

        let cookie = self.current_cookie();
        if cookie.is_empty() && self.has_refresh_token() {
            self.refresh_cookies().await?;
            return self
                .csrf
                .read()
                .ok()
                .and_then(|g| g.clone())
                .ok_or_else(|| anyhow::anyhow!("CSRF missing after token refresh"));
        }

        match fetch_csrf_and_merge_cookies(&self.http, &self.config.domain, &cookie).await {
            Ok((updated_cookie, token)) => {
                if let Ok(mut guard) = self.cookie.write() {
                    *guard = updated_cookie;
                }
                if let Ok(mut guard) = self.csrf.write() {
                    *guard = Some(token.clone());
                }
                Ok(token)
            }
            Err(err) if self.has_refresh_token() => {
                self.refresh_cookies().await.with_context(|| {
                    format!("initial CSRF lookup failed ({err}) and refresh failed")
                })?;
                self.csrf
                    .read()
                    .ok()
                    .and_then(|g| g.clone())
                    .ok_or_else(|| anyhow::anyhow!("CSRF missing after token refresh"))
            }
            Err(err) => Err(err),
        }
    }

    async fn get_auth_pair(&self) -> Result<(String, String)> {
        let csrf = self.ensure_csrf().await?;
        Ok((self.current_cookie(), csrf))
    }

    pub async fn discover_devices(&self) -> Result<Vec<AlexaEchoDevice>> {
        let mut retried = false;
        loop {
            let (cookie, csrf) = self.get_auth_pair().await?;
            let base = self.base_url();
            let resp = self
                .http
                .get(format!("{base}/api/devices-v2/device?cached=false"))
                .header(COOKIE, &cookie)
                .header("csrf", &csrf)
                .header(ACCEPT, "application/json")
                .header(USER_AGENT, DEFAULT_BROWSER_USER_AGENT)
                .header(ORIGIN, &base)
                .header(REFERER, format!("{base}/spa/index.html"))
                .send()
                .await
                .context("failed to query Alexa devices-v2")?;

            let status = resp.status();
            if matches!(status.as_u16(), 401 | 403) && !retried && self.has_refresh_token() {
                retried = true;
                self.refresh_cookies().await?;
                continue;
            }
            if !status.is_success() {
                bail!(
                    "Amazon Alexa devices-v2 returned HTTP {status}. Check if your session expired or domain ({}) is correct.",
                    self.config.domain
                );
            }

            let body: Value = resp
                .json()
                .await
                .context("failed to parse Alexa devices-v2 JSON")?;
            return Ok(parse_devices_response(&body));
        }
    }

    async fn post_behaviors_preview(&self, body: &Value, label: &str) -> Result<()> {
        let mut retried = false;
        loop {
            let (cookie, csrf) = self.get_auth_pair().await?;
            let base = self.base_url();
            let resp = self
                .http
                .post(format!("{base}/api/behaviors/preview"))
                .header(COOKIE, &cookie)
                .header("csrf", &csrf)
                .header(ACCEPT, "application/json")
                .header(USER_AGENT, DEFAULT_BROWSER_USER_AGENT)
                .header(ORIGIN, &base)
                .header(REFERER, format!("{base}/spa/index.html"))
                .json(body)
                .send()
                .await
                .with_context(|| format!("failed to send Alexa {label}"))?;

            let status = resp.status();
            if matches!(status.as_u16(), 401 | 403) && !retried && self.has_refresh_token() {
                retried = true;
                self.refresh_cookies().await?;
                continue;
            }
            if !status.is_success() {
                let err_text = resp.text().await.unwrap_or_default();
                bail!("Amazon {label} returned HTTP {status}: {err_text}");
            }
            return Ok(());
        }
    }

    pub async fn send_text_command(&self, echo: &AlexaEchoDevice, text: &str) -> Result<()> {
        let body = build_text_command_body(echo, &self.config.locale, text);
        self.post_behaviors_preview(&body, "TextCommand").await
    }

    pub async fn set_volume(&self, echo: &AlexaEchoDevice, volume: u8) -> Result<()> {
        let body = build_volume_body(echo, &self.config.locale, volume);
        self.post_behaviors_preview(&body, "volume preview").await
    }

    async fn post_np_command(&self, echo: &AlexaEchoDevice, payload: &Value) -> Result<()> {
        let mut retried = false;
        loop {
            let (cookie, csrf) = self.get_auth_pair().await?;
            let base = self.base_url();
            let resp = self
                .http
                .post(format!("{base}/api/np/command"))
                .query(&[
                    ("deviceSerialNumber", echo.serial.as_str()),
                    ("deviceType", echo.device_type.as_str()),
                ])
                .header(COOKIE, &cookie)
                .header("csrf", &csrf)
                .header(ACCEPT, "application/json")
                .header(USER_AGENT, DEFAULT_BROWSER_USER_AGENT)
                .header(ORIGIN, &base)
                .header(REFERER, format!("{base}/spa/index.html"))
                .json(payload)
                .send()
                .await
                .context("failed to send Alexa np/command")?;

            let status = resp.status();
            if matches!(status.as_u16(), 401 | 403) && !retried && self.has_refresh_token() {
                retried = true;
                self.refresh_cookies().await?;
                continue;
            }
            if !status.is_success() {
                let err_text = resp.text().await.unwrap_or_default();
                bail!("Amazon np/command returned HTTP {status}: {err_text}");
            }
            return Ok(());
        }
    }

    pub async fn send_np_command(&self, echo: &AlexaEchoDevice, command_type: &str) -> Result<()> {
        let payload = json!({ "type": command_type });
        self.post_np_command(echo, &payload).await
    }

    pub async fn set_volume_fast(&self, echo: &AlexaEchoDevice, volume: u8) -> Result<()> {
        let payload = json!({
            "type": "VolumeLevelCommand",
            "volumeLevel": volume.min(100),
        });
        match self.post_np_command(echo, &payload).await {
            Ok(()) => Ok(()),
            Err(err) if !err.to_string().contains("429") => self.set_volume(echo, volume).await,
            Err(err) => Err(err),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn extracts_csrf_from_cookie_header() {
        assert_eq!(
            extract_csrf("session-id=123; csrf=-987654321; ubid=abc").as_deref(),
            Some("-987654321")
        );
        assert_eq!(
            extract_csrf("csrf=\"quoted-token\"; path=/").as_deref(),
            Some("quoted-token")
        );
        assert_eq!(extract_csrf("session-id=123; ubid=abc"), None);
    }

    #[test]
    fn validates_and_normalizes_amazon_domains() {
        assert_eq!(
            normalize_amazon_domain("https://www.amazon.com.br/"),
            "amazon.com.br"
        );
        assert_eq!(normalize_amazon_domain("alexa.amazon.com"), "amazon.com");
        assert!(is_valid_amazon_domain("amazon.com"));
        assert!(is_valid_amazon_domain("amazon.com.br"));
        assert!(is_valid_amazon_domain("amazon.co.uk"));
        assert!(is_valid_amazon_domain("amazon.de"));
        assert!(!is_valid_amazon_domain("evil.com"));
        assert!(!is_valid_amazon_domain("amazon.com.evil.com"));
        assert!(!is_valid_amazon_domain("amazon.com:8080"));
    }

    #[test]
    fn parses_and_merges_cookies() {
        let mut map = parse_cookie_map("session-id=123; ap-fid=\"\"; ubid-acbbr=456");
        assert_eq!(map.get("session-id").map(String::as_str), Some("123"));
        assert!(!map.contains_key("ap-fid"));

        let mut headers = HeaderMap::new();
        headers.append(SET_COOKIE, "csrf=abc-999; Path=/; Secure".parse().unwrap());
        headers.append(
            SET_COOKIE,
            "session-id=789; Domain=.amazon.com.br".parse().unwrap(),
        );
        merge_set_cookies(&mut map, &headers);
        assert_eq!(map.get("csrf").map(String::as_str), Some("abc-999"));
        assert_eq!(map.get("session-id").map(String::as_str), Some("789"));
    }

    #[test]
    fn filters_echo_speakers_from_devices_v2_fixture() {
        let payload = json!({
            "devices": [
                {
                    "serialNumber": "G090ECHO1",
                    "deviceType": "A32DOYMUN6DTXA",
                    "deviceOwnerCustomerId": "A1CUST",
                    "accountName": "Echo da Sala",
                    "deviceFamily": "ECHO",
                    "online": true,
                    "capabilities": ["AUDIO_PLAYER", "VOLUME_SETTING"]
                },
                {
                    "serialNumber": "OFFLINE2",
                    "deviceType": "A32DOYMUN6DTXA",
                    "deviceOwnerCustomerId": "A1CUST",
                    "accountName": "Quarto Offline",
                    "deviceFamily": "ECHO",
                    "online": false,
                    "capabilities": ["AUDIO_PLAYER"]
                },
                {
                    "serialNumber": "PHONE3",
                    "deviceType": "A2IVLV5VM2W81",
                    "deviceOwnerCustomerId": "A1CUST",
                    "accountName": "Alexa App",
                    "deviceFamily": "VOX",
                    "online": true,
                    "capabilities": ["AUDIO_PLAYER"]
                }
            ]
        });

        let devices = parse_devices_response(&payload);
        assert_eq!(devices.len(), 1);
        assert_eq!(devices[0].serial, "G090ECHO1");
        assert_eq!(devices[0].name, "Echo da Sala");
    }

    #[test]
    fn builds_text_command_and_volume_preview_payloads() {
        let echo = AlexaEchoDevice {
            serial: "ECHO1".into(),
            device_type: "TYPE1".into(),
            customer_id: "CUST1".into(),
            name: "Sala".into(),
            family: "ECHO".into(),
            online: true,
        };

        let text_body = build_text_command_body(&echo, "pt-BR", "abrir sarau");
        assert_eq!(text_body["behaviorId"], "PREVIEW");
        let seq: Value = serde_json::from_str(text_body["sequenceJson"].as_str().unwrap()).unwrap();
        let node = &seq["startNode"]["nodesToExecute"][0];
        assert_eq!(node["type"], "Alexa.TextCommand");
        assert_eq!(node["skillId"], "amzn1.ask.1p.tellalexa");
        assert_eq!(node["operationPayload"]["text"], "abrir sarau");
        assert_eq!(node["operationPayload"]["locale"], "pt-BR");

        let vol_body = build_volume_body(&echo, "pt-BR", 120);
        let vol_seq: Value =
            serde_json::from_str(vol_body["sequenceJson"].as_str().unwrap()).unwrap();
        let vol_node = &vol_seq["startNode"]["nodesToExecute"][0];
        assert_eq!(vol_node["type"], "Alexa.DeviceControls.Volume");
        assert_eq!(vol_node["operationPayload"]["value"], 100);
    }
}

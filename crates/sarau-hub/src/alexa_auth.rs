use std::collections::{BTreeMap, HashMap};
use std::sync::{Arc, Mutex};

use anyhow::{bail, Context, Result};
use axum::http::header::{
    ACCEPT, ACCEPT_LANGUAGE, CONTENT_SECURITY_POLICY, CONTENT_TYPE, COOKIE, HOST, LOCATION, ORIGIN,
    REFERER, SET_COOKIE, USER_AGENT,
};
use axum::http::{HeaderMap, HeaderValue, Method, StatusCode};
use axum::response::{Html, IntoResponse, Response};
use base64::engine::general_purpose::{STANDARD as BASE64_STD, URL_SAFE_NO_PAD};
use base64::Engine;
use rand::RngCore;
use reqwest::redirect::Policy;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use tracing::{info, warn};

use crate::alexa::AlexaAdapter;
use crate::alexa_remote::{
    exchange_refresh_token_for_cookies, fetch_csrf_and_merge_cookies, format_cookie_map,
    is_valid_amazon_domain, merge_set_cookies, normalize_amazon_domain, parse_cookie_map,
    AlexaEchoDevice, AlexaRemoteConfig, API_CALL_USER_AGENT, API_CALL_VERSION,
    DEFAULT_BROWSER_USER_AGENT,
};
use crate::coordinator::{now_ms, SessionCoordinator};
use crate::store::SessionStore;

pub const SID_COOKIE_NAME: &str = "sarau_alexa_sid";
const PROXY_PREFIX: &str = "/api/alexa/auth/h";
const SESSION_TTL_MS: u64 = 10 * 60 * 1000;
const MAX_FORM_BODY_BYTES: usize = 2 * 1024 * 1024;
const ALEXA_DEVICE_TYPE_SUFFIX_HEX: &str = "23413249564c5635564d32573831";

#[derive(Debug, Clone, Deserialize, Default)]
pub struct StartAuthRequest {
    pub domain: Option<String>,
    pub locale: Option<String>,
    pub invocation: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct StartAuthResponse {
    pub session_id: String,
    pub login_path: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct AuthStatusResponse {
    pub status: &'static str,
    pub domain: Option<String>,
    pub echoes: Vec<AlexaEchoDevice>,
    pub error: Option<String>,
}

#[derive(Debug, Clone)]
enum AuthSessionState {
    Pending,
    Completing,
    Completed {
        domain: String,
        echoes: Vec<AlexaEchoDevice>,
    },
    Failed {
        error: String,
    },
}

struct AuthSession {
    id: String,
    created_at_ms: u64,
    domain: String,
    locale: String,
    invocation: String,
    frc: String,
    map_md: String,
    device_id: String,
    device_serial: String,
    code_verifier: String,
    code_challenge: String,
    cookies: BTreeMap<String, String>,
    state: AuthSessionState,
}

impl AuthSession {
    fn new(domain: String, locale: String, invocation: String) -> Self {
        let mut rng = rand::thread_rng();

        let mut id_bytes = [0u8; 16];
        rng.fill_bytes(&mut id_bytes);
        let id = hex::encode(id_bytes);

        let mut frc_bytes = [0u8; 313];
        rng.fill_bytes(&mut frc_bytes);
        let frc = BASE64_STD.encode(frc_bytes);

        let map_md_json = format!(
            r#"{{"device_user_dictionary":[],"device_registration_data":{{"software_version":"1"}},"app_identifier":{{"app_version":"{API_CALL_VERSION}","bundle_id":"com.amazon.echo"}}}}"#
        );
        let map_md = BASE64_STD.encode(map_md_json.as_bytes());

        let mut dev_bytes = [0u8; 16];
        rng.fill_bytes(&mut dev_bytes);
        let dev_hex_upper = hex::encode(dev_bytes).to_ascii_uppercase();
        let device_id = format!(
            "{}{}",
            hex::encode(dev_hex_upper.as_bytes()),
            ALEXA_DEVICE_TYPE_SUFFIX_HEX
        );

        let mut serial_bytes = [0u8; 16];
        rng.fill_bytes(&mut serial_bytes);
        let device_serial = hex::encode(serial_bytes);

        let mut verifier_bytes = [0u8; 32];
        rng.fill_bytes(&mut verifier_bytes);
        let code_verifier = URL_SAFE_NO_PAD.encode(verifier_bytes);
        let challenge_hash = Sha256::digest(code_verifier.as_bytes());
        let code_challenge = URL_SAFE_NO_PAD.encode(challenge_hash);

        let mut cookies = BTreeMap::new();
        cookies.insert("frc".into(), frc.clone());
        cookies.insert("map-md".into(), map_md.clone());

        Self {
            id,
            created_at_ms: now_ms(),
            domain,
            locale,
            invocation,
            frc,
            map_md,
            device_id,
            device_serial,
            code_verifier,
            code_challenge,
            cookies,
            state: AuthSessionState::Pending,
        }
    }

    fn is_expired(&self, now: u64) -> bool {
        now.saturating_sub(self.created_at_ms) > SESSION_TTL_MS
    }

    fn initial_login_path(&self) -> String {
        let lang = self.locale.replace('-', "_");
        let query = url::form_urlencoded::Serializer::new(String::new())
            .append_pair("openid.return_to", "https://www.amazon.com/ap/maplanding")
            .append_pair("openid.assoc_handle", "amzn_dp_project_dee_ios")
            .append_pair(
                "openid.identity",
                "http://specs.openid.net/auth/2.0/identifier_select",
            )
            .append_pair("pageId", "amzn_dp_project_dee_ios")
            .append_pair("accountStatusPolicy", "P1")
            .append_pair(
                "openid.claimed_id",
                "http://specs.openid.net/auth/2.0/identifier_select",
            )
            .append_pair("openid.mode", "checkid_setup")
            .append_pair("openid.ns.oa2", "http://www.amazon.com/ap/ext/oauth/2")
            .append_pair(
                "openid.oa2.client_id",
                &format!("device:{}", self.device_id),
            )
            .append_pair(
                "openid.ns.pape",
                "http://specs.openid.net/extensions/pape/1.0",
            )
            .append_pair("openid.oa2.response_type", "code")
            .append_pair("openid.ns", "http://specs.openid.net/auth/2.0")
            .append_pair("openid.pape.max_auth_age", "0")
            .append_pair("openid.oa2.scope", "device_auth_access")
            .append_pair("openid.oa2.code_challenge_method", "S256")
            .append_pair("openid.oa2.code_challenge", &self.code_challenge)
            .append_pair("language", &lang)
            .finish();
        format!("{PROXY_PREFIX}/www.amazon.com/ap/signin?{query}")
    }
}

#[derive(Clone)]
struct RegistrationInput {
    sid: String,
    domain: String,
    locale: String,
    invocation: String,
    frc: String,
    device_id: String,
    device_serial: String,
    code_verifier: String,
    authorization_code: Option<String>,
    login_cookies: BTreeMap<String, String>,
}

pub struct AlexaAuthManager {
    sessions: Mutex<HashMap<String, AuthSession>>,
    proxy_http: Client,
    api_http: Client,
}

impl Default for AlexaAuthManager {
    fn default() -> Self {
        Self::new()
    }
}

impl AlexaAuthManager {
    pub fn new() -> Self {
        let proxy_http = Client::builder()
            .redirect(Policy::none())
            .build()
            .expect("failed to build Alexa auth proxy HTTP client");
        let api_http = Client::builder()
            .build()
            .expect("failed to build Alexa auth API HTTP client");
        Self {
            sessions: Mutex::new(HashMap::new()),
            proxy_http,
            api_http,
        }
    }

    pub fn start_session(
        &self,
        req: StartAuthRequest,
        default_domain: &str,
        default_locale: &str,
        default_invocation: &str,
    ) -> Result<StartAuthResponse> {
        let domain = normalize_amazon_domain(req.domain.as_deref().unwrap_or(default_domain));
        if !is_valid_amazon_domain(&domain) {
            bail!("Invalid Amazon domain: {domain}");
        }
        let locale = req
            .locale
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(default_locale)
            .to_owned();
        let invocation = req
            .invocation
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(default_invocation)
            .to_owned();

        let session = AuthSession::new(domain, locale, invocation);
        let sid = session.id.clone();
        let now = now_ms();
        {
            let mut guard = self.sessions.lock().expect("alexa auth mutex poisoned");
            guard.retain(|_, s| !s.is_expired(now));
            guard.insert(sid.clone(), session);
        }

        info!(session_id = %sid, "started embedded Amazon Alexa login session");
        Ok(StartAuthResponse {
            login_path: format!("/api/alexa/auth/proxy/{sid}"),
            session_id: sid,
        })
    }

    pub fn session_status(&self, sid: &str) -> Option<AuthStatusResponse> {
        let now = now_ms();
        let guard = self.sessions.lock().ok()?;
        let session = guard.get(sid)?;
        if session.is_expired(now) && matches!(session.state, AuthSessionState::Pending) {
            return Some(AuthStatusResponse {
                status: "expired",
                domain: Some(session.domain.clone()),
                echoes: Vec::new(),
                error: Some("Sessão expirada. Clique em Entrar com Amazon novamente.".into()),
            });
        }
        Some(match &session.state {
            AuthSessionState::Pending => AuthStatusResponse {
                status: "pending",
                domain: Some(session.domain.clone()),
                echoes: Vec::new(),
                error: None,
            },
            AuthSessionState::Completing => AuthStatusResponse {
                status: "completing",
                domain: Some(session.domain.clone()),
                echoes: Vec::new(),
                error: None,
            },
            AuthSessionState::Completed { domain, echoes } => AuthStatusResponse {
                status: "completed",
                domain: Some(domain.clone()),
                echoes: echoes.clone(),
                error: None,
            },
            AuthSessionState::Failed { error } => AuthStatusResponse {
                status: "failed",
                domain: Some(session.domain.clone()),
                echoes: Vec::new(),
                error: Some(error.clone()),
            },
        })
    }

    pub fn begin_proxy_redirect(&self, sid: &str) -> Response {
        let now = now_ms();
        let login_path = {
            let Ok(guard) = self.sessions.lock() else {
                return StatusCode::INTERNAL_SERVER_ERROR.into_response();
            };
            let Some(session) = guard.get(sid) else {
                return Html(render_done_html(
                    "Sessão não encontrada",
                    "Volte ao Sarau e clique em Entrar com Amazon novamente.",
                    false,
                    false,
                ))
                .into_response();
            };
            if session.is_expired(now) {
                return Html(render_done_html(
                    "Sessão expirada",
                    "Volte ao Sarau e clique em Entrar com Amazon novamente.",
                    false,
                    false,
                ))
                .into_response();
            }
            session.initial_login_path()
        };

        let mut headers = HeaderMap::new();
        if let Ok(val) = HeaderValue::from_str(&format!(
            "{SID_COOKIE_NAME}={sid}; Path=/; HttpOnly; SameSite=Lax"
        )) {
            headers.insert(SET_COOKIE, val);
        }
        if let Ok(val) = HeaderValue::from_str(&login_path) {
            headers.insert(LOCATION, val);
        }
        (StatusCode::FOUND, headers).into_response()
    }

    pub fn render_done_page(&self, sid: &str) -> Response {
        match self.session_status(sid) {
            Some(status) => match status.status {
                "completed" => {
                    let count = status.echoes.len();
                    let detail = if count > 0 {
                        let names = status
                            .echoes
                            .iter()
                            .map(|e| escape_html(&e.name))
                            .collect::<Vec<_>>()
                            .join(", ");
                        format!("{count} Echo(s) conectado(s): {names}. Você já pode fechar esta aba e voltar ao Sarau.")
                    } else {
                        "Conta conectada! Nenhum Echo online foi encontrado ainda. Você já pode fechar esta aba.".into()
                    };
                    Html(render_done_html("Alexa conectada!", &detail, true, false)).into_response()
                }
                "failed" | "expired" => {
                    let msg = status
                        .error
                        .unwrap_or_else(|| "Não foi possível concluir a autenticação.".into());
                    Html(render_done_html(
                        "Falha ao conectar Alexa",
                        &escape_html(&msg),
                        false,
                        false,
                    ))
                    .into_response()
                }
                _ => Html(render_done_html(
                    "Finalizando conexão...",
                    "Registrando o Sarau na sua conta Amazon e descobrindo seus Echos.",
                    false,
                    true,
                ))
                .into_response(),
            },
            None => (
                StatusCode::NOT_FOUND,
                Html(render_done_html(
                    "Sessão não encontrada",
                    "Volte ao Sarau e inicie o login novamente.",
                    false,
                    false,
                )),
            )
                .into_response(),
        }
    }

    pub fn has_valid_session_from_headers(&self, headers: &HeaderMap) -> bool {
        let Some(sid) = extract_sid_cookie(headers) else {
            return false;
        };
        let now = now_ms();
        self.sessions
            .lock()
            .ok()
            .and_then(|g| g.get(&sid).map(|s| !s.is_expired(now)))
            .unwrap_or(false)
    }

    #[allow(clippy::too_many_arguments)]
    pub async fn proxy_request(
        self: &Arc<Self>,
        alexa: Arc<AlexaAdapter>,
        coordinator: Arc<SessionCoordinator>,
        store: SessionStore,
        method: Method,
        target_host_override: Option<String>,
        path_and_query: String,
        headers: HeaderMap,
        body: Vec<u8>,
    ) -> Response {
        let Some(sid) = extract_sid_cookie(&headers) else {
            return (StatusCode::NOT_FOUND, "Missing Alexa login session").into_response();
        };

        let proxy_origin = derive_proxy_origin(&headers);
        let now = now_ms();

        let (domain, locale, hosts, initial_target_host, upstream_cookie_str) = {
            let Ok(mut guard) = self.sessions.lock() else {
                return StatusCode::INTERNAL_SERVER_ERROR.into_response();
            };
            let Some(session) = guard.get_mut(&sid) else {
                return (StatusCode::NOT_FOUND, "Alexa login session not found").into_response();
            };
            if session.is_expired(now) {
                return (StatusCode::GONE, "Alexa login session expired").into_response();
            }

            // Merge browser cookies except our own sid cookie.
            if let Some(raw_cookie) = headers.get(COOKIE).and_then(|v| v.to_str().ok()) {
                let mut incoming = parse_cookie_map(raw_cookie);
                incoming.remove(SID_COOKIE_NAME);
                for (k, v) in incoming {
                    session.cookies.insert(k, v);
                }
            }
            session
                .cookies
                .entry("frc".into())
                .or_insert_with(|| session.frc.clone());
            session
                .cookies
                .entry("map-md".into())
                .or_insert_with(|| session.map_md.clone());

            let hosts = proxy_hosts(&session.domain);
            let target = target_host_override
                .map(|h| h.to_ascii_lowercase())
                .or_else(|| {
                    headers
                        .get(REFERER)
                        .and_then(|v| v.to_str().ok())
                        .and_then(|r| extract_host_from_referer(r, &hosts))
                })
                .unwrap_or_else(|| "www.amazon.com".into());

            (
                session.domain.clone(),
                session.locale.clone(),
                hosts,
                target,
                format_cookie_map(&session.cookies),
            )
        };

        if !hosts.iter().any(|h| h == &initial_target_host) {
            return (StatusCode::FORBIDDEN, "Host not allowed").into_response();
        }

        let fixed_path = fix_embedded_proxy_urls(&path_and_query, &proxy_origin, &hosts);

        // Handle client-side GET redirects straight to /ap/maplanding or /spa/index.html.
        if method == Method::GET && is_proxy_success_url(&fixed_path) {
            return self.trigger_completion(
                alexa,
                coordinator,
                store,
                &sid,
                extract_authorization_code(&fixed_path),
            );
        }

        let upstream_url = format!("https://{initial_target_host}{fixed_path}");
        let reqwest_method =
            reqwest::Method::from_bytes(method.as_str().as_bytes()).unwrap_or(reqwest::Method::GET);

        let user_agent = headers
            .get(USER_AGENT)
            .and_then(|v| v.to_str().ok())
            .unwrap_or(DEFAULT_BROWSER_USER_AGENT);
        let accept = headers
            .get(ACCEPT)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("*/*");

        let mut req_builder = self
            .proxy_http
            .request(reqwest_method, &upstream_url)
            .header(USER_AGENT, user_agent)
            .header(ACCEPT, accept)
            .header(ACCEPT_LANGUAGE, &locale)
            .header(COOKIE, &upstream_cookie_str);

        if let Some(raw_ref) = headers.get(REFERER).and_then(|v| v.to_str().ok()) {
            let fixed_ref = rewrite_hosts_back(raw_ref, &proxy_origin, &hosts);
            req_builder = req_builder.header(REFERER, fixed_ref);
        }

        if method == Method::POST {
            req_builder = req_builder.header(ORIGIN, format!("https://{initial_target_host}"));
            let content_type = headers
                .get(CONTENT_TYPE)
                .and_then(|v| v.to_str().ok())
                .unwrap_or("");
            if content_type.contains("application/x-www-form-urlencoded")
                && body.len() <= MAX_FORM_BODY_BYTES
            {
                let mut serializer = url::form_urlencoded::Serializer::new(String::new());
                for (k, v) in url::form_urlencoded::parse(&body) {
                    let fixed_v = rewrite_hosts_back(&v, &proxy_origin, &hosts);
                    serializer.append_pair(&k, &fixed_v);
                }
                let encoded = serializer.finish();
                req_builder = req_builder
                    .header(CONTENT_TYPE, "application/x-www-form-urlencoded")
                    .body(encoded);
            } else {
                if !content_type.is_empty() {
                    req_builder = req_builder.header(CONTENT_TYPE, content_type);
                }
                req_builder = req_builder.body(body);
            }
        }

        let upstream_resp = match req_builder.send().await {
            Ok(resp) => resp,
            Err(err) => {
                warn!(host = %initial_target_host, error = %err, "alexa auth proxy upstream error");
                return (
                    StatusCode::BAD_GATEWAY,
                    format!("Falha ao contactar Amazon ({initial_target_host})"),
                )
                    .into_response();
            }
        };

        let upstream_status = StatusCode::from_u16(upstream_resp.status().as_u16())
            .unwrap_or(StatusCode::BAD_GATEWAY);
        let upstream_headers = upstream_resp.headers().clone();

        // Capture Set-Cookie headers into the session store.
        let mut out_set_cookies = Vec::new();
        for header in upstream_headers.get_all(SET_COOKIE).iter() {
            if let Ok(raw) = header.to_str() {
                out_set_cookies.push(rewrite_set_cookie_for_proxy(raw));
            }
        }
        {
            if let Ok(mut guard) = self.sessions.lock() {
                if let Some(session) = guard.get_mut(&sid) {
                    merge_set_cookies(&mut session.cookies, &upstream_headers);
                }
            }
        }

        // Check Location redirect header.
        if let Some(raw_location) = upstream_headers.get(LOCATION).and_then(|v| v.to_str().ok()) {
            if is_proxy_success_url(raw_location) {
                return self.trigger_completion(
                    alexa,
                    coordinator,
                    store,
                    &sid,
                    extract_authorization_code(raw_location),
                );
            }

            let rewritten_location = if raw_location.starts_with('/') {
                format!("{proxy_origin}{PROXY_PREFIX}/{initial_target_host}{raw_location}")
            } else {
                rewrite_hosts_to_proxy(raw_location, &proxy_origin, &hosts)
            };

            let mut resp_headers = HeaderMap::new();
            for sc in out_set_cookies {
                if let Ok(val) = HeaderValue::from_str(&sc) {
                    resp_headers.append(SET_COOKIE, val);
                }
            }
            if let Ok(val) = HeaderValue::from_str(&rewritten_location) {
                resp_headers.insert(LOCATION, val);
            }
            return (upstream_status, resp_headers).into_response();
        }

        // Regular response: copy safe headers, rewrite CSP & text bodies.
        let content_type = upstream_headers
            .get(CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("")
            .to_owned();

        let bytes = match upstream_resp.bytes().await {
            Ok(b) => b,
            Err(err) => {
                warn!(host = %initial_target_host, error = %err, "alexa auth proxy body read error");
                return (StatusCode::BAD_GATEWAY, "Falha ao ler resposta da Amazon")
                    .into_response();
            }
        };

        let mut resp_headers = HeaderMap::new();
        for sc in out_set_cookies {
            if let Ok(val) = HeaderValue::from_str(&sc) {
                resp_headers.append(SET_COOKIE, val);
            }
        }
        if !content_type.is_empty() {
            if let Ok(val) = HeaderValue::from_str(&content_type) {
                resp_headers.insert(CONTENT_TYPE, val);
            }
        }
        if let Some(csp) = upstream_headers
            .get(CONTENT_SECURITY_POLICY)
            .and_then(|v| v.to_str().ok())
        {
            if let Some(cleaned) = strip_upgrade_insecure_requests(csp) {
                if let Ok(val) = HeaderValue::from_str(&cleaned) {
                    resp_headers.insert(CONTENT_SECURITY_POLICY, val);
                }
            }
        }

        let _ = domain;
        let out_body = if is_rewritable_content_type(&content_type) {
            let text = String::from_utf8_lossy(&bytes);
            rewrite_hosts_to_proxy(&text, &proxy_origin, &hosts).into_bytes()
        } else {
            bytes.to_vec()
        };

        (upstream_status, resp_headers, out_body).into_response()
    }

    fn trigger_completion(
        self: &Arc<Self>,
        alexa: Arc<AlexaAdapter>,
        coordinator: Arc<SessionCoordinator>,
        store: SessionStore,
        sid: &str,
        authorization_code: Option<String>,
    ) -> Response {
        let maybe_input = {
            let Ok(mut guard) = self.sessions.lock() else {
                return StatusCode::INTERNAL_SERVER_ERROR.into_response();
            };
            let Some(session) = guard.get_mut(sid) else {
                return StatusCode::NOT_FOUND.into_response();
            };
            if matches!(session.state, AuthSessionState::Pending) {
                session.state = AuthSessionState::Completing;
                Some(RegistrationInput {
                    sid: session.id.clone(),
                    domain: session.domain.clone(),
                    locale: session.locale.clone(),
                    invocation: session.invocation.clone(),
                    frc: session.frc.clone(),
                    device_id: session.device_id.clone(),
                    device_serial: session.device_serial.clone(),
                    code_verifier: session.code_verifier.clone(),
                    authorization_code,
                    login_cookies: sanitize_amazon_cookies(&session.cookies),
                })
            } else {
                None
            }
        };

        if let Some(input) = maybe_input {
            let manager = Arc::clone(self);
            tokio::spawn(async move {
                manager
                    .complete_registration(alexa, coordinator, store, input)
                    .await;
            });
        }

        let mut headers = HeaderMap::new();
        if let Ok(val) = HeaderValue::from_str(&format!("{SID_COOKIE_NAME}=; Path=/; Max-Age=0")) {
            headers.insert(SET_COOKIE, val);
        }
        if let Ok(val) = HeaderValue::from_str(&format!("/api/alexa/auth/done/{sid}")) {
            headers.insert(LOCATION, val);
        }
        (StatusCode::FOUND, headers).into_response()
    }

    async fn complete_registration(
        self: Arc<Self>,
        alexa: Arc<AlexaAdapter>,
        coordinator: Arc<SessionCoordinator>,
        store: SessionStore,
        input: RegistrationInput,
    ) {
        let sid = input.sid.clone();
        let result = self
            .run_registration_flow(&alexa, &coordinator, &store, input)
            .await;

        let Ok(mut guard) = self.sessions.lock() else {
            return;
        };
        if let Some(session) = guard.get_mut(&sid) {
            match result {
                Ok((domain, echoes)) => {
                    info!(
                        session_id = %sid,
                        domain = %domain,
                        echoes = echoes.len(),
                        "embedded Amazon Alexa login completed"
                    );
                    session.state = AuthSessionState::Completed { domain, echoes };
                }
                Err(err) => {
                    warn!(session_id = %sid, error = %err, "embedded Amazon Alexa login failed");
                    session.state = AuthSessionState::Failed {
                        error: err.to_string(),
                    };
                }
            }
        }
    }

    async fn run_registration_flow(
        &self,
        alexa: &Arc<AlexaAdapter>,
        coordinator: &Arc<SessionCoordinator>,
        store: &SessionStore,
        input: RegistrationInput,
    ) -> Result<(String, Vec<AlexaEchoDevice>)> {
        let remote_cfg = if let Some(auth_code) = input.authorization_code {
            let website_cookies: Vec<Value> = input
                .login_cookies
                .iter()
                .map(|(k, v)| json!({ "Name": k, "Value": v }))
                .collect();

            let register_body = json!({
                "requested_extensions": ["device_info", "customer_info"],
                "cookies": {
                    "website_cookies": website_cookies,
                    "domain": ".amazon.com",
                },
                "registration_data": {
                    "domain": "Device",
                    "app_version": API_CALL_VERSION,
                    "device_type": "A2IVLV5VM2W81",
                    "device_name": "%FIRST_NAME%'s%DUPE_STRATEGY_1ST%Sarau",
                    "os_version": "18.3.1",
                    "device_serial": input.device_serial,
                    "device_model": "iPhone",
                    "app_name": "Sarau",
                    "software_version": "1",
                },
                "auth_data": {
                    "client_id": input.device_id,
                    "authorization_code": auth_code,
                    "code_verifier": input.code_verifier,
                    "code_algorithm": "SHA-256",
                    "client_domain": "DeviceLegacy",
                },
                "user_context_map": {
                    "frc": input.frc,
                },
                "requested_token_type": ["bearer", "mac_dms", "website_cookies"],
            });

            let login_cookie_header = format_cookie_map(&input.login_cookies);
            let reg_resp = self
                .api_http
                .post("https://api.amazon.com/auth/register")
                .header(USER_AGENT, API_CALL_USER_AGENT)
                .header(ACCEPT_LANGUAGE, &input.locale)
                .header(CONTENT_TYPE, "application/json")
                .header(ACCEPT, "application/json")
                .header(COOKIE, &login_cookie_header)
                .header("x-amzn-identity-auth-domain", "api.amazon.com")
                .json(&register_body)
                .send()
                .await
                .context("failed to call Amazon auth/register")?;

            let reg_status = reg_resp.status();
            let mut merged_login = input.login_cookies.clone();
            merge_set_cookies(&mut merged_login, reg_resp.headers());

            if !reg_status.is_success() {
                bail!("Amazon auth/register returned HTTP {reg_status}");
            }

            let reg_json: Value = reg_resp
                .json()
                .await
                .context("failed to parse Amazon auth/register response")?;

            let refresh_token = reg_json["response"]["success"]["tokens"]["bearer"]
                ["refresh_token"]
                .as_str()
                .context("Amazon auth/register did not return a refresh_token")?
                .to_owned();

            if let Some(arr) =
                reg_json["response"]["success"]["tokens"]["website_cookies"].as_array()
            {
                for item in arr {
                    if let (Some(k), Some(v)) = (item["Name"].as_str(), item["Value"].as_str()) {
                        merged_login.insert(k.to_owned(), v.to_owned());
                    }
                }
            }

            // Best-effort marketplace domain detection from /api/users/me.
            let detected_domain = self
                .detect_marketplace_domain(&merged_login, &input.locale)
                .await
                .unwrap_or_else(|| input.domain.clone());

            let local_cookie = exchange_refresh_token_for_cookies(
                &self.api_http,
                &detected_domain,
                &input.locale,
                &refresh_token,
            )
            .await?;
            let (cookie_with_csrf, _) =
                fetch_csrf_and_merge_cookies(&self.api_http, &detected_domain, &local_cookie)
                    .await?;

            AlexaRemoteConfig {
                domain: detected_domain,
                locale: input.locale,
                invocation: input.invocation,
                cookie: cookie_with_csrf,
                refresh_token: Some(refresh_token),
                device_serial: Some(input.device_serial),
                refreshed_at_ms: Some(now_ms()),
            }
        } else {
            let login_cookie = format_cookie_map(&input.login_cookies);
            let (cookie_with_csrf, _) =
                fetch_csrf_and_merge_cookies(&self.api_http, &input.domain, &login_cookie).await?;
            AlexaRemoteConfig {
                domain: input.domain,
                locale: input.locale,
                invocation: input.invocation,
                cookie: cookie_with_csrf,
                refresh_token: None,
                device_serial: None,
                refreshed_at_ms: Some(now_ms()),
            }
        };

        let final_domain = remote_cfg.domain.clone();
        let echoes = alexa.connect_remote(coordinator, store, remote_cfg).await?;
        Ok((final_domain, echoes))
    }

    async fn detect_marketplace_domain(
        &self,
        login_cookies: &BTreeMap<String, String>,
        locale: &str,
    ) -> Option<String> {
        let resp = self
            .api_http
            .get(format!(
                "https://alexa.amazon.com/api/users/me?platform=ios&version={API_CALL_VERSION}"
            ))
            .header(USER_AGENT, API_CALL_USER_AGENT)
            .header(ACCEPT_LANGUAGE, locale)
            .header(ACCEPT, "application/json")
            .header(COOKIE, format_cookie_map(login_cookies))
            .send()
            .await
            .ok()?;

        if !resp.status().is_success() {
            return None;
        }
        let body: Value = resp.json().await.ok()?;
        let market = body["marketPlaceDomainName"].as_str()?;
        let normalized = normalize_amazon_domain(market);
        is_valid_amazon_domain(&normalized).then_some(normalized)
    }
}

pub fn proxy_hosts(domain: &str) -> Vec<String> {
    let d = normalize_amazon_domain(domain);
    let mut hosts = vec![
        format!("www.{d}"),
        format!("alexa.{d}"),
        d,
        "www.amazon.com".into(),
        "alexa.amazon.com".into(),
        "amazon.com".into(),
    ];
    hosts.sort_by(|a, b| b.len().cmp(&a.len()).then_with(|| a.cmp(b)));
    hosts.dedup();
    hosts
}

pub fn rewrite_hosts_to_proxy(input: &str, proxy_origin: &str, hosts: &[String]) -> String {
    let mut out = input.replace("&#x2F;", "/");
    for host in hosts {
        let target = format!("{proxy_origin}{PROXY_PREFIX}/{host}/");
        for scheme in [
            format!("https://{host}:443/"),
            format!("http://{host}:80/"),
            format!("https://{host}/"),
            format!("http://{host}/"),
        ] {
            if out.contains(&scheme) {
                out = out.replace(&scheme, &target);
            }
        }
    }
    out
}

pub fn rewrite_hosts_back(input: &str, proxy_origin: &str, hosts: &[String]) -> String {
    let mut out = input.to_owned();
    for host in hosts {
        let full_prefix = format!("{proxy_origin}{PROXY_PREFIX}/{host}/");
        let rel_prefix = format!("{PROXY_PREFIX}/{host}/");
        let replacement = format!("https://{host}/");
        if out.contains(&full_prefix) {
            out = out.replace(&full_prefix, &replacement);
        }
        if out.contains(&rel_prefix) {
            out = out.replace(&rel_prefix, &replacement);
        }
    }
    out
}

fn fix_embedded_proxy_urls(path_and_query: &str, proxy_origin: &str, hosts: &[String]) -> String {
    let Some((path, query)) = path_and_query.split_once('?') else {
        return path_and_query.to_owned();
    };
    let mut changed = false;
    let mut serializer = url::form_urlencoded::Serializer::new(String::new());
    for (k, v) in url::form_urlencoded::parse(query.as_bytes()) {
        let fixed = rewrite_hosts_back(&v, proxy_origin, hosts);
        if fixed != v.as_ref() {
            changed = true;
        }
        serializer.append_pair(&k, &fixed);
    }
    if changed {
        format!("{path}?{}", serializer.finish())
    } else {
        path_and_query.to_owned()
    }
}

pub fn strip_upgrade_insecure_requests(csp: &str) -> Option<String> {
    let policies: Vec<String> = csp
        .split(',')
        .filter_map(|policy| {
            let directives: Vec<&str> = policy
                .split(';')
                .map(str::trim)
                .filter(|d| {
                    !d.is_empty()
                        && !d
                            .split_whitespace()
                            .next()
                            .map(|first| first.eq_ignore_ascii_case("upgrade-insecure-requests"))
                            .unwrap_or(false)
                })
                .collect();
            if directives.is_empty() {
                None
            } else {
                Some(directives.join("; "))
            }
        })
        .collect();

    if policies.is_empty() {
        None
    } else {
        Some(policies.join(", "))
    }
}

pub fn rewrite_set_cookie_for_proxy(raw: &str) -> String {
    let mut parts = raw.split(';');
    let Some(first) = parts.next() else {
        return String::new();
    };
    let mut kept = vec![first.trim().to_owned()];
    let mut has_path = false;
    for attr in parts {
        let trimmed = attr.trim();
        let lower = trimmed.to_ascii_lowercase();
        if lower == "secure" || lower.starts_with("domain=") || lower.starts_with("samesite=") {
            continue;
        }
        if lower.starts_with("path=") {
            kept.push("Path=/".into());
            has_path = true;
            continue;
        }
        if !trimmed.is_empty() {
            kept.push(trimmed.to_owned());
        }
    }
    if !has_path {
        kept.push("Path=/".into());
    }
    kept.join("; ")
}

fn is_amazon_cookie_name(name: &str) -> bool {
    matches!(
        name,
        "session-id"
            | "session-id-time"
            | "session-token"
            | "frc"
            | "map-md"
            | "csrf"
            | "sid"
            | "csm-hit"
            | "i18n-prefs"
            | "sp-cdn"
            | "skin"
    ) || name.starts_with("ubid-")
        || name.starts_with("lc-")
        || name.starts_with("x-")
        || name.starts_with("at-")
        || name.starts_with("sess-at-")
}

pub fn sanitize_amazon_cookies(map: &BTreeMap<String, String>) -> BTreeMap<String, String> {
    map.iter()
        .filter(|(k, _)| is_amazon_cookie_name(k))
        .map(|(k, v)| (k.clone(), v.clone()))
        .collect()
}

pub fn extract_authorization_code(url_or_path: &str) -> Option<String> {
    if !url_or_path.contains("/ap/maplanding?") {
        return None;
    }
    let (_, query) = url_or_path.split_once('?')?;
    for (k, v) in url::form_urlencoded::parse(query.as_bytes()) {
        if k == "openid.oa2.authorization_code" && !v.trim().is_empty() {
            return Some(v.into_owned());
        }
    }
    None
}

pub fn is_proxy_success_url(url_or_path: &str) -> bool {
    url_or_path.contains("/spa/index.html") || extract_authorization_code(url_or_path).is_some()
}

fn extract_sid_cookie(headers: &HeaderMap) -> Option<String> {
    for header in headers.get_all(COOKIE).iter() {
        if let Ok(raw) = header.to_str() {
            if let Some(val) = parse_cookie_map(raw).remove(SID_COOKIE_NAME) {
                return Some(val);
            }
        }
    }
    None
}

fn derive_proxy_origin(headers: &HeaderMap) -> String {
    let proto = headers
        .get("x-forwarded-proto")
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.split(',').next())
        .map(str::trim)
        .filter(|s| matches!(*s, "http" | "https"))
        .unwrap_or("http");
    let host = headers
        .get(HOST)
        .and_then(|v| v.to_str().ok())
        .unwrap_or("127.0.0.1:4545");
    format!("{proto}://{host}")
}

fn extract_host_from_referer(referer: &str, hosts: &[String]) -> Option<String> {
    let idx = referer.find(PROXY_PREFIX)?;
    let after = &referer[idx + PROXY_PREFIX.len()..];
    let after = after.strip_prefix('/')?;
    let host = after.split('/').next()?.to_ascii_lowercase();
    hosts.iter().find(|h| **h == host).cloned()
}

fn is_rewritable_content_type(ct: &str) -> bool {
    let lower = ct.to_ascii_lowercase();
    lower.starts_with("text/html")
        || lower.starts_with("application/javascript")
        || lower.starts_with("text/javascript")
        || lower.starts_with("application/json")
        || lower.starts_with("application/xml")
        || lower.starts_with("text/xml")
}

fn escape_html(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
}

fn render_done_html(title: &str, body: &str, ok: bool, auto_refresh: bool) -> String {
    let refresh_tag = if auto_refresh {
        r#"<meta http-equiv="refresh" content="2">"#
    } else {
        ""
    };
    let accent = if auto_refresh {
        "#d8a45c"
    } else if ok {
        "#4ec98f"
    } else {
        "#e06c75"
    };
    format!(
        r#"<!doctype html>
<html lang="pt-BR">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  {refresh_tag}
  <title>Sarau — {title}</title>
  <style>
    body {{ margin:0; min-height:100vh; display:grid; place-items:center; background:#141210; color:#f4f0ea; font-family:system-ui,-apple-system,sans-serif; padding:24px; }}
    .card {{ max-width:420px; width:100%; background:#1f1c18; border:1px solid #302b24; border-radius:16px; padding:28px; text-align:center; }}
    .dot {{ width:12px; height:12px; border-radius:999px; background:{accent}; margin:0 auto 14px; }}
    h1 {{ margin:0 0 10px; font-size:20px; font-weight:600; }}
    p {{ margin:0; font-size:14px; line-height:1.5; color:#b8afa3; }}
  </style>
</head>
<body>
  <div class="card">
    <div class="dot"></div>
    <h1>{title}</h1>
    <p>{body}</p>
  </div>
</body>
</html>"#
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rewrites_amazon_hosts_both_directions() {
        let hosts = proxy_hosts("amazon.com.br");
        let origin = "http://sarau.example.local:4545";

        let html = r#"<form action="https://www.amazon.com.br/ap/signin"><a href="https://www.amazon.com/ap/cvf&#x2F;verify">x</a></form>"#;
        let proxied = rewrite_hosts_to_proxy(html, origin, &hosts);
        assert!(proxied.contains(
            "http://sarau.example.local:4545/api/alexa/auth/h/www.amazon.com.br/ap/signin"
        ));
        assert!(proxied.contains(
            "http://sarau.example.local:4545/api/alexa/auth/h/www.amazon.com/ap/cvf/verify"
        ));

        let restored = rewrite_hosts_back(
            "http://sarau.example.local:4545/api/alexa/auth/h/www.amazon.com/ap/maplanding",
            origin,
            &hosts,
        );
        assert_eq!(restored, "https://www.amazon.com/ap/maplanding");
    }

    #[test]
    fn strips_upgrade_insecure_requests_from_csp() {
        assert_eq!(
            strip_upgrade_insecure_requests(
                "default-src 'self'; upgrade-insecure-requests; img-src *"
            ),
            Some("default-src 'self'; img-src *".into())
        );
        assert_eq!(
            strip_upgrade_insecure_requests("upgrade-insecure-requests"),
            None
        );
    }

    #[test]
    fn extracts_auth_code_from_maplanding_url() {
        let url = "https://www.amazon.com/ap/maplanding?openid.oa2.authorization_code=ANqXYZ123&openid.mode=id_res";
        assert_eq!(
            extract_authorization_code(url).as_deref(),
            Some("ANqXYZ123")
        );
        assert!(is_proxy_success_url(url));
        assert!(is_proxy_success_url(
            "https://alexa.amazon.com.br/spa/index.html"
        ));
        assert!(!is_proxy_success_url(
            "https://www.amazon.com/ap/signin?foo=bar"
        ));
    }

    #[test]
    fn rewrites_set_cookie_for_http_proxy() {
        let rewritten = rewrite_set_cookie_for_proxy(
            "session-id=123; Domain=.amazon.com; Path=/ap; Secure; HttpOnly; SameSite=None",
        );
        assert!(rewritten.contains("session-id=123"));
        assert!(rewritten.contains("Path=/"));
        assert!(rewritten.contains("HttpOnly"));
        assert!(!rewritten.to_ascii_lowercase().contains("secure"));
        assert!(!rewritten.to_ascii_lowercase().contains("domain="));
        assert!(!rewritten.to_ascii_lowercase().contains("samesite="));
    }

    #[test]
    fn sanitizes_non_amazon_cookies() {
        let mut map = BTreeMap::new();
        map.insert("session-id".into(), "1".into());
        map.insert("ubid-acbbr".into(), "2".into());
        map.insert("sarau_alexa_sid".into(), "leak".into());
        map.insert("random".into(), "drop".into());
        let cleaned = sanitize_amazon_cookies(&map);
        assert!(cleaned.contains_key("session-id"));
        assert!(cleaned.contains_key("ubid-acbbr"));
        assert!(!cleaned.contains_key("sarau_alexa_sid"));
        assert!(!cleaned.contains_key("random"));
    }
}

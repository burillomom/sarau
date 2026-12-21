use std::collections::{HashMap, VecDeque};
use std::sync::Mutex;

use anyhow::{anyhow, Result};
use qrcode::{Color, QrCode};
use rand::Rng;
use sarau_core::Track;
use serde::{Deserialize, Serialize};

use crate::coordinator::now_ms;
use crate::store::SessionStore;

const SETTINGS_KEY: &str = "party_state";
const CODE_ALPHABET: &[u8] = b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const MAX_RECENT_ADDITIONS: usize = 30;
const RATE_LIMIT_WINDOW_MS: u64 = 30_000;
const RATE_LIMIT_MAX_EVENTS: usize = 5;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PartyAddition {
    pub guest_name: String,
    pub track_id: String,
    pub title: String,
    pub artist: String,
    pub cover_art_id: Option<String>,
    pub added_at_ms: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct PersistedParty {
    active: bool,
    code: Option<String>,
    started_at_ms: Option<u64>,
    added_count: u64,
    recent_additions: Vec<PartyAddition>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PartyStatus {
    pub active: bool,
    pub code: Option<String>,
    pub guest_path: Option<String>,
    pub started_at_ms: Option<u64>,
    pub added_count: u64,
    pub recent_additions: Vec<PartyAddition>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct QrMatrix {
    pub size: usize,
    pub rows: Vec<String>,
}

struct PartyInner {
    state: PersistedParty,
    rate_buckets: HashMap<String, VecDeque<u64>>,
}

pub struct PartyManager {
    inner: Mutex<PartyInner>,
    store: SessionStore,
}

impl PartyManager {
    pub fn new(store: SessionStore) -> Self {
        let state = store
            .get_setting(SETTINGS_KEY)
            .ok()
            .flatten()
            .and_then(|raw| serde_json::from_str::<PersistedParty>(&raw).ok())
            .unwrap_or_default();
        Self {
            inner: Mutex::new(PartyInner {
                state,
                rate_buckets: HashMap::new(),
            }),
            store,
        }
    }

    pub fn status(&self) -> PartyStatus {
        let guard = self.inner.lock().expect("party mutex poisoned");
        Self::to_status(&guard.state)
    }

    pub fn start(&self) -> PartyStatus {
        let mut guard = self.inner.lock().expect("party mutex poisoned");
        if !guard.state.active || guard.state.code.is_none() {
            let code = generate_code();
            guard.state = PersistedParty {
                active: true,
                code: Some(code),
                started_at_ms: Some(now_ms()),
                added_count: 0,
                recent_additions: Vec::new(),
            };
            guard.rate_buckets.clear();
            let _ = self.persist(&guard.state);
        }
        Self::to_status(&guard.state)
    }

    pub fn stop(&self) -> PartyStatus {
        let mut guard = self.inner.lock().expect("party mutex poisoned");
        guard.state.active = false;
        guard.state.code = None;
        guard.state.started_at_ms = None;
        guard.rate_buckets.clear();
        let _ = self.persist(&guard.state);
        Self::to_status(&guard.state)
    }

    pub fn is_valid_code(&self, code: &str) -> bool {
        let guard = self.inner.lock().expect("party mutex poisoned");
        guard.state.active
            && guard
                .state
                .code
                .as_deref()
                .is_some_and(|c| c.eq_ignore_ascii_case(code.trim()))
    }

    pub fn check_rate_limit(&self, key: &str, now: u64) -> bool {
        let mut guard = self.inner.lock().expect("party mutex poisoned");
        let bucket = guard.rate_buckets.entry(key.to_owned()).or_default();
        while let Some(&front) = bucket.front() {
            if now.saturating_sub(front) > RATE_LIMIT_WINDOW_MS {
                bucket.pop_front();
            } else {
                break;
            }
        }
        if bucket.len() >= RATE_LIMIT_MAX_EVENTS {
            return false;
        }
        bucket.push_back(now);
        true
    }

    pub fn record_addition(&self, guest_name: &str, track: &Track) {
        let mut guard = self.inner.lock().expect("party mutex poisoned");
        guard.state.added_count = guard.state.added_count.saturating_add(1);
        let clean_name = sanitize_guest_name(guest_name);
        guard.state.recent_additions.insert(
            0,
            PartyAddition {
                guest_name: clean_name,
                track_id: track.id.clone(),
                title: track.title.clone(),
                artist: track.artist.clone(),
                cover_art_id: track.cover_art_id.clone(),
                added_at_ms: now_ms(),
            },
        );
        guard.state.recent_additions.truncate(MAX_RECENT_ADDITIONS);
        let _ = self.persist(&guard.state);
    }

    fn persist(&self, state: &PersistedParty) -> Result<()> {
        let json = serde_json::to_string(state)?;
        self.store.set_setting(SETTINGS_KEY, &json)
    }

    fn to_status(state: &PersistedParty) -> PartyStatus {
        let guest_path = if state.active {
            state.code.as_deref().map(|c| format!("/party/{c}"))
        } else {
            None
        };
        PartyStatus {
            active: state.active,
            code: if state.active {
                state.code.clone()
            } else {
                None
            },
            guest_path,
            started_at_ms: state.started_at_ms,
            added_count: state.added_count,
            recent_additions: state.recent_additions.clone(),
        }
    }
}

pub fn qr_matrix(data: &str) -> Result<QrMatrix> {
    let trimmed = data.trim();
    if trimmed.is_empty() || trimmed.len() > 1024 {
        return Err(anyhow!("invalid QR payload length"));
    }
    let code = QrCode::new(trimmed.as_bytes()).map_err(|e| anyhow!("QR encode failed: {e}"))?;
    let width = code.width();
    let colors = code.to_colors();
    let mut rows = Vec::with_capacity(width);
    for y in 0..width {
        let mut row = String::with_capacity(width);
        for x in 0..width {
            row.push(if colors[y * width + x] == Color::Dark {
                '1'
            } else {
                '0'
            });
        }
        rows.push(row);
    }
    Ok(QrMatrix { size: width, rows })
}

pub fn qr_svg(data: &str) -> Result<String> {
    let trimmed = data.trim();
    if trimmed.is_empty() || trimmed.len() > 1024 {
        return Err(anyhow!("invalid QR payload length"));
    }
    let code = QrCode::new(trimmed.as_bytes()).map_err(|e| anyhow!("QR encode failed: {e}"))?;
    let svg = code
        .render::<qrcode::render::svg::Color>()
        .min_dimensions(280, 280)
        .dark_color(qrcode::render::svg::Color("#111114"))
        .light_color(qrcode::render::svg::Color("#FFFFFF"))
        .quiet_zone(true)
        .build();
    Ok(svg)
}

pub fn sanitize_guest_name(raw: &str) -> String {
    let trimmed: String = raw
        .trim()
        .chars()
        .filter(|c| !c.is_control())
        .take(32)
        .collect();
    if trimmed.is_empty() {
        "Convidado".to_owned()
    } else {
        trimmed
    }
}

fn generate_code() -> String {
    let mut rng = rand::thread_rng();
    (0..6)
        .map(|_| {
            let idx = rng.gen_range(0..CODE_ALPHABET.len());
            CODE_ALPHABET[idx] as char
        })
        .collect()
}

pub fn render_guest_html(code: &str) -> String {
    let safe_code: String = code
        .chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .take(12)
        .collect();
    GUEST_HTML_TEMPLATE.replace("__PARTY_CODE__", &safe_code)
}

const GUEST_HTML_TEMPLATE: &str = r#"<!doctype html>
<html lang="pt-BR">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
<title>Sarau Party</title>
<style>
  :root {
    --bg: #0b0b0e;
    --surface: #141419;
    --surface-2: #1d1d25;
    --border: rgba(255,255,255,0.09);
    --ink: #f4f4f6;
    --muted: #9898a6;
    --accent: #e06d9e;
    --accent-soft: rgba(224,109,158,0.16);
    --ok: #46c98e;
  }
  * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  html, body {
    margin: 0; padding: 0;
    background: var(--bg); color: var(--ink);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
    min-height: 100dvh;
  }
  body {
    background-image: radial-gradient(circle at 50% -10%, rgba(224,109,158,0.22), transparent 55%);
  }
  .wrap { max-width: 560px; margin: 0 auto; padding: 18px 16px 48px; }
  header {
    display: flex; align-items: center; justify-content: space-between;
    margin-bottom: 16px;
  }
  .brand { display: flex; align-items: center; gap: 10px; font-weight: 700; letter-spacing: -0.02em; font-size: 18px; }
  .brand-dot { width: 8px; height: 8px; border-radius: 3px; background: var(--accent); display: inline-block; }
  .pill {
    font-size: 11px; font-weight: 600; letter-spacing: 0.08em; text-transform: uppercase;
    padding: 5px 10px; border-radius: 999px; background: var(--accent-soft); color: var(--accent);
    border: 1px solid rgba(224,109,158,0.3);
  }
  .card {
    background: var(--surface); border: 1px solid var(--border);
    border-radius: 18px; padding: 14px; margin-bottom: 14px;
  }
  .now { display: flex; gap: 14px; align-items: center; }
  .cover {
    width: 68px; height: 68px; border-radius: 12px; object-fit: cover;
    background: var(--surface-2); flex-shrink: 0;
  }
  .now-meta { min-width: 0; flex: 1; }
  .eyebrow { font-size: 10px; text-transform: uppercase; letter-spacing: 0.12em; color: var(--accent); font-weight: 700; }
  .title { font-size: 16px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; margin-top: 2px; }
  .sub { font-size: 13px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .row { display: flex; gap: 8px; margin-bottom: 12px; }
  input {
    width: 100%; background: var(--surface-2); color: var(--ink);
    border: 1px solid var(--border); border-radius: 12px;
    padding: 12px 14px; font-size: 15px; outline: none;
  }
  input:focus { border-color: var(--accent); }
  .section-label {
    font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.1em;
    color: var(--muted); margin: 16px 2px 8px;
  }
  .item {
    display: flex; align-items: center; gap: 12px; padding: 10px;
    border-radius: 14px; background: var(--surface); border: 1px solid var(--border);
    margin-bottom: 8px;
  }
  .item img { width: 46px; height: 46px; border-radius: 9px; object-fit: cover; background: var(--surface-2); flex-shrink: 0; }
  .item-info { min-width: 0; flex: 1; }
  .item-title { font-size: 14px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .item-sub { font-size: 12px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  button.add {
    background: var(--accent); color: #0c0c0f; border: none; border-radius: 999px;
    padding: 8px 13px; font-size: 12px; font-weight: 700; cursor: pointer; flex-shrink: 0;
    transition: transform 0.12s ease, opacity 0.15s ease;
  }
  button.add:active { transform: scale(0.94); }
  button.add:disabled { opacity: 0.5; cursor: default; }
  button.album-btn {
    background: var(--surface-2); color: var(--ink); border: 1px solid var(--border);
    border-radius: 999px; padding: 7px 12px; font-size: 12px; font-weight: 600; cursor: pointer; flex-shrink: 0;
  }
  .queue-item {
    display: flex; align-items: center; gap: 10px; padding: 8px 4px;
    border-bottom: 1px solid rgba(255,255,255,0.05);
  }
  .queue-item:last-child { border-bottom: none; }
  .queue-num { width: 20px; text-align: center; color: var(--muted); font-size: 12px; font-variant-numeric: tabular-nums; }
  .empty { text-align: center; padding: 20px 10px; color: var(--muted); font-size: 13px; }
  .toast {
    position: fixed; bottom: 20px; left: 50%; transform: translateX(-50%) translateY(80px);
    background: #1d1d25; border: 1px solid rgba(255,255,255,0.14); color: var(--ink);
    padding: 11px 16px; border-radius: 999px; font-size: 13px; font-weight: 600;
    box-shadow: 0 12px 32px rgba(0,0,0,0.45); opacity: 0;
    transition: transform 0.25s cubic-bezier(0.22,1,0.36,1), opacity 0.2s ease;
    pointer-events: none; z-index: 99; max-width: 90vw; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
  }
  .toast.show { transform: translateX(-50%) translateY(0); opacity: 1; }
  .toast.ok { border-color: rgba(70,201,142,0.45); }
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="brand">sarau<span class="brand-dot"></span></div>
    <span class="pill">Festa · __PARTY_CODE__</span>
  </header>

  <div id="nowCard" class="card now">
    <img id="nowCover" class="cover" alt="" />
    <div class="now-meta">
      <div id="nowStatus" class="eyebrow">Tocando agora</div>
      <div id="nowTitle" class="title">Carregando...</div>
      <div id="nowArtist" class="sub"></div>
    </div>
  </div>

  <div class="row">
    <input id="guestName" type="text" maxlength="32" placeholder="Seu nome (ex: Ana)" autocomplete="nickname" />
  </div>
  <div class="row">
    <input id="searchInput" type="search" placeholder="Buscar música, artista ou álbum..." autocomplete="off" />
  </div>

  <div id="resultsWrap"></div>

  <div class="section-label">Próximas na fila</div>
  <div id="queueWrap" class="card"></div>
</div>
<div id="toast" class="toast"></div>
<script>
(function(){
  const CODE = "__PARTY_CODE__";
  const base = "/api/party/" + encodeURIComponent(CODE);
  const nameInput = document.getElementById("guestName");
  const searchInput = document.getElementById("searchInput");
  const resultsWrap = document.getElementById("resultsWrap");
  const queueWrap = document.getElementById("queueWrap");
  const nowCover = document.getElementById("nowCover");
  const nowStatus = document.getElementById("nowStatus");
  const nowTitle = document.getElementById("nowTitle");
  const nowArtist = document.getElementById("nowArtist");
  const toastEl = document.getElementById("toast");

  nameInput.value = localStorage.getItem("sarau_party_guest") || "";
  nameInput.addEventListener("input", () => localStorage.setItem("sarau_party_guest", nameInput.value));

  let toastTimer = null;
  function toast(msg, ok) {
    toastEl.textContent = msg;
    toastEl.className = "toast show" + (ok ? " ok" : "");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { toastEl.className = "toast"; }, 2600);
  }

  function coverUrl(id, size) {
    return id ? (base + "/cover/" + encodeURIComponent(id) + "?size=" + (size || 120)) : "";
  }

  function esc(s) {
    return String(s || "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"}[c]));
  }

  async function loadState() {
    try {
      const r = await fetch(base + "/state");
      if (!r.ok) {
        nowStatus.textContent = "Festa encerrada";
        nowTitle.textContent = "Sessão indisponível";
        nowArtist.textContent = "Peça um novo QR Code ao anfitrião";
        return;
      }
      const d = await r.json();
      if (d.current_track) {
        nowStatus.textContent = d.status === "playing" ? "Tocando agora" : "Pausado";
        nowTitle.textContent = d.current_track.title;
        nowArtist.textContent = d.current_track.artist + " · " + d.current_track.album;
        nowCover.src = coverUrl(d.current_track.cover_art_id, 180);
      } else {
        nowStatus.textContent = "Fila vazia";
        nowTitle.textContent = "Escolha a primeira música!";
        nowArtist.textContent = "Busque acima para adicionar";
      }
      if (!d.upcoming || d.upcoming.length === 0) {
        queueWrap.innerHTML = '<div class="empty">Nenhuma música na sequência ainda.</div>';
      } else {
        queueWrap.innerHTML = d.upcoming.map((t, i) => `
          <div class="queue-item">
            <div class="queue-num">${i + 1}</div>
            <div class="item-info">
              <div class="item-title">${esc(t.title)}</div>
              <div class="item-sub">${esc(t.artist)}</div>
            </div>
          </div>
        `).join("");
      }
    } catch (_) {}
  }

  async function addTrack(track, btn) {
    btn.disabled = true;
    const prev = btn.textContent;
    btn.textContent = "...";
    try {
      const r = await fetch(base + "/queue", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ track_id: track.id, guest_name: nameInput.value || "Convidado" }),
      });
      if (r.status === 429) {
        toast("Calma aí! Aguarde uns segundos.", false);
        btn.disabled = false; btn.textContent = prev;
        return;
      }
      if (!r.ok) {
        toast("Não foi possível adicionar.", false);
        btn.disabled = false; btn.textContent = prev;
        return;
      }
      btn.textContent = "✓ Na fila";
      toast("Adicionada: " + track.title, true);
      loadState();
    } catch (_) {
      toast("Erro de conexão", false);
      btn.disabled = false; btn.textContent = prev;
    }
  }

  function renderTracks(tracks, label) {
    const wrap = document.createElement("div");
    if (label) {
      const h = document.createElement("div");
      h.className = "section-label";
      h.textContent = label;
      wrap.appendChild(h);
    }
    tracks.forEach(t => {
      const row = document.createElement("div");
      row.className = "item";
      row.innerHTML = `
        <img src="${coverUrl(t.cover_art_id, 100)}" alt="" loading="lazy" />
        <div class="item-info">
          <div class="item-title">${esc(t.title)}</div>
          <div class="item-sub">${esc(t.artist)} · ${esc(t.album)}</div>
        </div>
      `;
      const btn = document.createElement("button");
      btn.className = "add";
      btn.textContent = "+ Fila";
      btn.onclick = () => addTrack(t, btn);
      row.appendChild(btn);
      wrap.appendChild(row);
    });
    return wrap;
  }

  async function openAlbum(album) {
    try {
      const r = await fetch(base + "/album/" + encodeURIComponent(album.id));
      if (!r.ok) return;
      const d = await r.json();
      resultsWrap.innerHTML = "";
      const back = document.createElement("button");
      back.className = "album-btn";
      back.style.marginBottom = "8px";
      back.textContent = "← Voltar à busca";
      back.onclick = () => doSearch(searchInput.value);
      resultsWrap.appendChild(back);
      resultsWrap.appendChild(renderTracks(d.tracks || [], d.album.name));
    } catch (_) {}
  }

  let searchTimer = null;
  async function doSearch(q) {
    const query = (q || "").trim();
    if (query.length < 2) { resultsWrap.innerHTML = ""; return; }
    try {
      const r = await fetch(base + "/search?q=" + encodeURIComponent(query));
      if (!r.ok) return;
      const d = await r.json();
      resultsWrap.innerHTML = "";
      if (d.tracks && d.tracks.length > 0) {
        resultsWrap.appendChild(renderTracks(d.tracks.slice(0, 15), "Músicas"));
      }
      if (d.albums && d.albums.length > 0) {
        const h = document.createElement("div");
        h.className = "section-label";
        h.textContent = "Álbuns";
        resultsWrap.appendChild(h);
        d.albums.slice(0, 8).forEach(a => {
          const row = document.createElement("div");
          row.className = "item";
          row.innerHTML = `
            <img src="${coverUrl(a.cover_art_id, 100)}" alt="" loading="lazy" />
            <div class="item-info">
              <div class="item-title">${esc(a.name)}</div>
              <div class="item-sub">${esc(a.artist)}${a.year ? " · " + a.year : ""}</div>
            </div>
          `;
          const btn = document.createElement("button");
          btn.className = "album-btn";
          btn.textContent = "Abrir";
          btn.onclick = () => openAlbum(a);
          row.appendChild(btn);
          resultsWrap.appendChild(row);
        });
      }
      if ((!d.tracks || !d.tracks.length) && (!d.albums || !d.albums.length)) {
        resultsWrap.innerHTML = '<div class="empty">Nada encontrado para "' + esc(query) + '".</div>';
      }
    } catch (_) {}
  }

  searchInput.addEventListener("input", () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => doSearch(searchInput.value), 260);
  });

  loadState();
  setInterval(loadState, 5000);
})();
</script>
</body>
</html>
"#;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn party_start_stop_code_and_qr() {
        let store = SessionStore::in_memory().unwrap();
        let mgr = PartyManager::new(store);
        assert!(!mgr.status().active);

        let started = mgr.start();
        assert!(started.active);
        let code = started.code.clone().unwrap();
        assert_eq!(code.len(), 6);
        assert!(mgr.is_valid_code(&code));
        assert!(mgr.is_valid_code(&code.to_lowercase()));
        assert!(!mgr.is_valid_code("WRONG1"));

        let matrix = qr_matrix(&format!("http://example.local/party/{code}")).unwrap();
        assert!(matrix.size >= 21);
        assert_eq!(matrix.rows.len(), matrix.size);

        let svg = qr_svg(&format!("http://example.local/party/{code}")).unwrap();
        assert!(svg.contains("<svg"));

        // Rate limiting allows up to 5 requests in window.
        for i in 0..5 {
            assert!(mgr.check_rate_limit("guest-1", 1000 + i));
        }
        assert!(!mgr.check_rate_limit("guest-1", 2000));
        assert!(mgr.check_rate_limit("guest-1", 40_000));

        let stopped = mgr.stop();
        assert!(!stopped.active);
        assert!(!mgr.is_valid_code(&code));
    }
}

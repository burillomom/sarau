<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./docs/assets/sarau-lockup-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="./docs/assets/sarau-lockup-light.svg" />
    <img src="./docs/assets/sarau-lockup-dark.svg" alt="Sarau" height="56" />
  </picture>
</p>

<p>
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-E2AC62?style=flat-square&labelColor=141419" alt="MIT License" /></a>
  <a href="https://github.com/burillomom/sarau/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/burillomom/sarau/ci.yml?branch=main&style=flat-square&labelColor=141419&label=CI" alt="CI" /></a>
  <a href="https://github.com/burillomom/sarau/releases/latest"><img src="https://img.shields.io/github/v/release/burillomom/sarau?style=flat-square&labelColor=141419&color=52CF9C&label=release" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/backend-Rust%20%2B%20Axum-F4EDE2?style=flat-square&labelColor=141419" alt="Rust + Axum" />
  <img src="https://img.shields.io/badge/desktop-Tauri%20v2-F4EDE2?style=flat-square&labelColor=141419" alt="Tauri v2" />
  <img src="https://img.shields.io/badge/mobile%20%26%20tv-Jetpack%20Compose-52CF9C?style=flat-square&labelColor=141419" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/source-OpenSubsonic-78A6F0?style=flat-square&labelColor=141419" alt="OpenSubsonic" />
</p>

<p>
  <strong>English</strong> · <a href="./README.pt-BR.md">Português (BR)</a> · <a href="./README.es.md">Español</a>
</p>

A **sarau** is an intimate Brazilian gathering where music flows naturally from room to room.

**Sarau** is an open-source, self-hosted music player with **Spotify Connect-style multi-device handoff** for **OpenSubsonic** servers (such as [Navidrome](https://www.navidrome.org/)). Instead of casting raw audio from your phone, a lightweight **Rust Hub** holds the authoritative playback session and hands off playback instantaneously across your desktop, web/PWA, Android phone/tablet, Android Auto, Fire TV Stick, headless Linux speakers, and Amazon Echo (Alexa).

![Sarau across devices](./docs/assets/en/devices-showcase.png)

## Highlights

| Feature | How it works |
| :--- | :--- |
| **Instant handoff (Connect v1)** | Start on your desktop, pick up on your phone, or throw playback to your TV or Echo without losing a second. |
| **External discovery + `slskd` (1-click)** | Discovers missing albums, EPs, and singles (iTunes/MusicBrainz), downloads via Soulseek (`slskd`), cleans up partials, and watches Navidrome until ready to play. |
| **Navidrome stays 100% private** | Credentials and media stay on your LAN; clients and Alexa stream through HMAC-signed proxies on the Hub. |
| **Android, Tablet, Auto & Fire TV** | Single Jetpack Compose + Media3 app with **offline downloads**, **Android Auto**, **widget**, **Samsung Modes & Routines (`MediaButtonReceiver`)**, **Party Mode**, **Sleep Timer**, **9:16 Stories share cards** (*Vinyl*, *Poster*, *Glass*, *Obi*), and 10-foot TV visualizer. |
| **Desktop Tauri v2 + Dynamic Island** | Windows, macOS, and Linux — with a **Wayland Dynamic Island** overlay (`zwlr_layer_shell_v1`) on Linux and Web/PWA client. |
| **Multi-profile portable DAP sync** | Copy-only USB rules for **iPod (Rockbox)**, **FiiO Snowsky Echo Mini (EchoPod)**, **Sony Walkman**, and custom players: audio format, baseline JPEG artwork, ID3v2.3 & single-genre hygiene, **album device badges** on PC & Android, and **1-click custom themes** (`Gabinete` / `VFD Deck` / `Sarau K7`). |
| **Genre hierarchy & tag editing** | Organize genres into parent/child trees with custom genres, album locks, and optional in-place FLAC/MP3 tag editing (`SARAU_MUSIC_DIR`). |
| **ListenBrainz & offline Wrapped** | Submit live plays to ListenBrainz (or compatible APIs) and import offline Rockbox `.scrobbler.log` entries into monthly Wrapped & 9:16 Stories cards. |
| **Direct Alexa (no Home Assistant)** | Built-in Amazon PKCE sign-in proxy + continuous `ffmpeg` MP3 live flow so Play/Pause/Next/Seek run locally with zero `HTTP 429` throttling. |
| **Dynamic album tinting & lyrics** | 6 curated palettes plus live **dominant-color extraction** from album art, synced LRC lyrics, and floating dock UI. |
| **Multilingual out of the box** | Built-in **English**, **Português (BR)**, and **Español** across apps, docs, and Alexa skill models. |

## Portable Players & Custom Themes

![Sarau Portables showcase](./docs/assets/en/portables-showcase.png)

Keep your Navidrome library completely untouched while syncing copy-only subsets to classic and modern DAPs — with custom Rockbox (`320×240`) and EchoPod (`320×170`) themes bundled right inside Sarau Desktop. See **[`docs/PORTABLES.md`](./docs/PORTABLES.md)**.

## How It Works

![Sarau Connect Architecture](./docs/assets/en/architecture.png)

## Quick Start (Docker in 2 minutes)

Using the prebuilt image from GitHub Container Registry (`ghcr.io`):

```bash
mkdir -p ~/sarau && cd ~/sarau

cat > .env <<'EOF'
NAVIDROME_URL=http://192.168.1.10:4533
NAVIDROME_USER=your_navidrome_user
NAVIDROME_PASSWORD=your_navidrome_password
EOF

cat > docker-compose.yml <<'EOF'
services:
  sarau-hub:
    image: ghcr.io/burillomom/sarau:latest
    container_name: sarau-hub
    restart: unless-stopped
    ports:
      - "4545:4545"
    env_file: [.env]
    environment:
      - TZ=UTC
      - SARAU_BIND=0.0.0.0:4545
      - SARAU_DATA_DIR=/data
      - SARAU_WEB_DIR=/app/web
    volumes:
      - ./data:/data
EOF

# Edit .env with your Navidrome details, then run:
docker compose up -d
```

Open `http://<your-server-ip>:4545` on two devices (e.g. PC and phone), press play, and switch playback between them from the Device Picker.

> For **`slskd` auto-downloading**, building from source, or **Samsung Modes & Routines**, see [**`docs/SETUP.md`**](./docs/SETUP.md).
>
> Prebuilt **Windows (`.exe`/`.msi`)**, **macOS Universal (`.dmg`)**, **Linux Desktop**, **Android / Tablet / Android Auto / Fire TV APK**, and **headless `sarau-daemon`** downloads are published on the [**Releases page**](https://github.com/burillomom/sarau/releases/latest), alongside the Docker image `ghcr.io/burillomom/sarau:latest`.

## Guides & Docs

- **[`docs/SETUP.md`](./docs/SETUP.md)** — Copy-paste step-by-step guide: Docker (GHCR or source build), **`slskd` auto-downloader & external discovery**, Web/PWA, Desktop (Tauri v2 + Wayland Dynamic Island), Android / Tablet / Auto / Fire TV / Samsung Routines, **ListenBrainz**, **Genre Hierarchy & tag editing**, headless daemon, security, and FAQ.
- **[`docs/PORTABLES.md`](./docs/PORTABLES.md)** — Multi-profile USB DAP sync (iPod Rockbox, Echo Mini EchoPod, Sony Walkman), album device badges, bundled theme installers, theme rebuilding, and `.scrobbler.log` import.
- **[`docs/ALEXA_SETUP.md`](./docs/ALEXA_SETUP.md)** — Direct Amazon Echo setup (Tailscale Funnel, Caddy or Nginx, free Custom Skill, and 1-click PKCE sign-in).
- **[`docs/PROTOCOL.md`](./docs/PROTOCOL.md)** — Sarau Connect WebSocket protocol v1 specification.
- **[`docs/adr/`](./docs/adr/)** — Architecture Decision Records.

## Repository Layout

```text
├── crates/
│   ├── sarau-core/    # Domain model, Connect v1 protocol, SessionEngine, OpenSubsonic client
│   ├── sarau-hub/     # Axum server: WebSocket hub, SQLite store, HMAC proxy, slskd, portables, genres, ListenBrainz & Alexa
│   └── sarau-daemon/  # Lightweight headless Rust player for dedicated speakers (Linux / Raspberry Pi)
├── apps/
│   ├── desktop/       # Tauri v2 + React 19 + TypeScript + Tailwind v4 + Motion (Desktop, Portables, Wayland Island & Web PWA)
│   └── android/       # Single Kotlin + Jetpack Compose + Media3 app (120Hz Phone, Tablet, Auto & 10-foot Fire TV UI)
├── extras/
│   └── echopod-themes/# Editable Sarau K7 & Sarau K7 VFD EchoPod theme sources + static Satoshi TTFs
├── tools/
│   └── rockbox-theme/ # Python generator for Sarau Gabinete & VFD Deck Rockbox themes (5 phosphor tints)
├── infra/
│   ├── alexa/         # Custom Skill interaction models (en-US, pt-BR, es-ES)
│   └── systemd/       # Sample systemd --user unit for sarau-daemon
└── docs/
    ├── assets/        # Pure vector brand SVGs, mockups & diagrams (EN & PT-BR)
    ├── adr/           # Architecture Decision Records
    ├── SETUP.md       # Complete installation & configuration guide (EN / PT-BR / ES)
    ├── PORTABLES.md   # Portable DAP sync, device badges & custom themes guide (EN / PT-BR)
    ├── ALEXA_SETUP.md # Direct Alexa setup guide (EN / PT-BR / ES)
    └── PROTOCOL.md    # Connect v1 specification
```

## Status & Roadmap

- **Ready today (`v0.10.0`):** `sarau-core`, `sarau-hub` (Docker + `ffmpeg`), **`slskd` auto-downloader & external album/EP/single discovery**, **multi-profile portable DAP sync** (iPod Rockbox, Echo Mini EchoPod, Walkman, custom) with **PC/Android device badges** and **bundled Rockbox & EchoPod themes**, **Genre Hierarchy & optional tag editing**, **ListenBrainz scrobbling & offline `.scrobbler.log` Wrapped import**, synced LRC lyrics, dynamic album-art tinting, Desktop Tauri v2 (**Wayland Dynamic Island**) & Web/PWA, **120Hz Android with offline caching, Android Auto, widget, Party Mode, Sleep Timer, Samsung Modes & Routines, and 9:16 Album/Wrapped Stories cards**, Fire TV 10-foot UI with fullscreen visualizer, headless `sarau-daemon`, Direct Alexa with continuous MP3 flow & PKCE sign-in, and EN/PT-BR/ES localization.
- **Next up:** ReplayGain and Chromecast/DLNA adapters.

## License

Licensed under the [MIT License](./LICENSE).

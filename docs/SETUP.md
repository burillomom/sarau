# Complete Installation & Configuration Guide

> **English** · [Português (BR)](./SETUP.pt-BR.md) · [Español](./SETUP.es.md)

This guide walks you from zero to **Sarau** playing across every room — while keeping **Navidrome** 100% private on your local network, with optional **1-click album auto-downloading via `slskd` (Soulseek)**.

![Sarau 5-step setup map](./assets/en/setup-steps.png)

## Contents

1. [Prerequisites](#1-prerequisites)
2. [Run `sarau-hub` with Docker (recommended)](#2-run-sarau-hub-with-docker-recommended)
3. [Auto-Download with `slskd` & External Discovery (optional)](#3-auto-download-with-slskd--external-discovery-optional)
4. [Web Client & PWA Installation](#4-web-client--pwa-installation)
5. [Native Desktop App (Tauri v2)](#5-native-desktop-app-tauri-v2)
6. [Android, Tablet, Android Auto & Fire TV Stick (single APK)](#6-android-tablet-android-auto--fire-tv-stick-single-apk)
7. [Headless Daemon (`sarau-daemon`)](#7-headless-daemon-sarau-daemon)
8. [Direct Alexa Integration](#8-direct-alexa-integration)
9. [Security & Privacy](#9-security--privacy)
10. [Troubleshooting (FAQ)](#10-troubleshooting-faq)

---

## 1. Prerequisites

To run the central **Hub** and use Sarau from a browser:

- An **OpenSubsonic** server (e.g. [Navidrome](https://www.navidrome.org/), Gonic, or Subsonic).
- **Docker** and **Docker Compose** (v2).
- `git` and `curl` (optional, useful for local builds and health checks).

Optional (only if you want to build native clients from source instead of downloading from [Releases](https://github.com/burillomom/sarau/releases/latest)):

- **Desktop (Tauri v2):** Node.js 22+, Rust (`rustup`), and platform WebKit dependencies.
- **Android / Fire TV:** JDK 17, Android SDK, and `adb` (`android-tools`).
- **Headless daemon:** Rust (`rustup`) and a Linux audio player backend (`mpv`, `ffplay`, or ALSA/PipeWire).
- **Auto-download:** a **Soulseek** account and the `slskd/slskd` container.

---

## 2. Run `sarau-hub` with Docker (recommended)

The `sarau-hub` container bundles the Rust backend, `ffmpeg` (for continuous Alexa streaming), and the compiled Web/PWA client.

### Option A — Fastest: prebuilt GHCR image (no build step)

```bash
mkdir -p ~/sarau && cd ~/sarau

cat > .env <<'EOF'
# Required (replace with your LAN IP and Navidrome credentials)
NAVIDROME_URL=http://192.168.1.10:4533
NAVIDROME_USER=your_navidrome_user
NAVIDROME_PASSWORD=your_navidrome_password

# Optional
SARAU_AUTH_TOKEN=
SARAU_ALEXA_ENABLED=false
SARAU_ALEXA_DEVICE_NAME=Alexa
SARAU_ALEXA_PUBLIC_URL=
SARAU_ALEXA_SECRET=
SARAU_ALEXA_DOMAIN=amazon.com
SARAU_ALEXA_LOCALE=en-US
SARAU_ALEXA_INVOCATION=sarau

# Optional — slskd integration (see section 3)
SARAU_SLSKD_URL=
SARAU_SLSKD_API_KEY=
EOF

cat > docker-compose.yml <<'EOF'
services:
  sarau-hub:
    image: ghcr.io/burillomom/sarau:latest
    container_name: sarau-hub
    restart: unless-stopped
    ports:
      - "4545:4545"
    env_file:
      - .env
    environment:
      - TZ=UTC
      - SARAU_BIND=0.0.0.0:4545
      - SARAU_DATA_DIR=/data
      - SARAU_WEB_DIR=/app/web
    volumes:
      - ./data:/data
EOF

docker compose up -d
```

Edit `.env` (`nano .env`) with your real Navidrome credentials and run `docker compose up -d`.

To update later:

```bash
cd ~/sarau
docker compose pull && docker compose up -d
```

### Option B — Build from source

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
nano .env   # set NAVIDROME_URL, NAVIDROME_USER, NAVIDROME_PASSWORD
docker compose up -d --build
```

To update later:

```bash
cd sarau
git pull && docker compose up -d --build
```

### 2.1 Full `.env` reference

| Variable | Required | Default | Purpose |
| :--- | :---: | :--- | :--- |
| `NAVIDROME_URL` | **Yes** | — | URL of your Navidrome server reachable from the container (e.g. `http://192.168.1.10:4533`). Avoid `localhost` inside Docker unless sharing network namespace. |
| `NAVIDROME_USER` | **Yes** | — | Your Navidrome username. |
| `NAVIDROME_PASSWORD` | **Yes** | — | Your Navidrome password. |
| `SARAU_BIND` | No | `0.0.0.0:4545` | HTTP/WebSocket bind address and port. |
| `SARAU_DATA_DIR` | No | `/data` | Persistent volume path for SQLite (session state, history, cache, and local Alexa refresh tokens). |
| `SARAU_WEB_DIR` | No | `/app/web` *(in Docker)* | Directory holding the built Web/PWA SPA bundle (`./apps/desktop/dist` outside Docker). |
| `SARAU_AUTH_TOKEN` | No | *(empty)* | Optional bearer/query token protecting all `/api/*` routes. |
| `SARAU_ALEXA_ENABLED` | No | `false` | Enables the Alexa adapter (`true`/`false`). See [`ALEXA_SETUP.md`](./ALEXA_SETUP.md). |
| `SARAU_ALEXA_DEVICE_NAME` | No | `Alexa` | Fallback virtual device name before Echo discovery. |
| `SARAU_ALEXA_PUBLIC_URL` | No | *(empty)* | Public HTTPS URL pointing **only** to `/api/alexa` (e.g. `https://your-host.ts.net/sarau-alexa`). |
| `SARAU_ALEXA_SECRET` | No | *(ephemeral)* | HMAC-SHA256 signing key for Alexa media URLs. Generate with `openssl rand -hex 32`. |
| `SARAU_ALEXA_DOMAIN` | No | `amazon.com.br` | Amazon marketplace (`amazon.com`, `amazon.co.uk`, `amazon.de`, `amazon.com.br`, etc.). |
| `SARAU_ALEXA_LOCALE` | No | `pt-BR` | Skill & wake-phrase locale (`en-US`, `en-GB`, `pt-BR`, `es-ES`, etc.). |
| `SARAU_ALEXA_INVOCATION` | No | `sarau` | Invocation name configured on your Alexa Skill. |
| `SARAU_ALEXA_COOKIE` | No | *(empty)* | Optional Alexa Remote cookie (normally filled automatically via the built-in PKCE sign-in UI). |
| `SARAU_SLSKD_URL` | No | *(empty)* | URL of your `slskd` instance reachable from the container (e.g. `http://192.168.1.10:5030`). |
| `SARAU_SLSKD_API_KEY` | No | *(empty)* | API key matching `SLSKD_API_KEY` on your `slskd` container. |

### 2.2 Verify the Hub

```bash
curl -sSf http://<server-ip>:4545/api/health
echo ""
docker logs -f --tail 50 sarau-hub
```

---

## 3. Auto-Download with `slskd` & External Discovery (optional)

Since **v0.7.0**, Sarau queries **iTunes / MusicBrainz** to surface albums, EPs, and singles missing from your library (on artist pages and in external search). With [`slskd`](https://github.com/slskd/slskd) connected, you can download missing releases in **1 click**:

- Searches Soulseek while rejecting unwanted variants (`live`, `acoustic`, `remix`, etc., unless requested).
- Strictly validates album folder names and track counts, automatically rotating peers when stalled or failing.
- **Cleans up partial files** from failed attempts (requires `SLSKD_REMOTE_FILE_MANAGEMENT=true`).
- Watches **Navidrome** in the background (even across Hub restarts) until the album is indexed and ready to play, with live progress in the **Downloads** view.

### 3.1 Generate an API key and start `slskd`

```bash
mkdir -p ~/slskd && cd ~/slskd
SLSKD_KEY=$(openssl rand -hex 24)
echo "Save this API key: $SLSKD_KEY"

cat > docker-compose.yml <<EOF
services:
  slskd:
    image: slskd/slskd:latest
    container_name: slskd
    restart: unless-stopped
    ports:
      - "5030:5030"      # Web UI & API used by Sarau
      - "50300:50300"    # Soulseek P2P port
    environment:
      - TZ=UTC
      - SLSKD_REMOTE_CONFIGURATION=true
      - SLSKD_REMOTE_FILE_MANAGEMENT=true
      - SLSKD_API_KEY=${SLSKD_KEY}
      - SLSKD_SLSK_USERNAME=your_soulseek_user
      - SLSKD_SLSK_PASSWORD=your_soulseek_password
    volumes:
      - ./slskd-data:/app
      # IMPORTANT: mount the SAME music directory that Navidrome indexes!
      - /path/to/your/music:/downloads
EOF

nano docker-compose.yml   # set Soulseek credentials and /path/to/your/music
docker compose up -d
```

> [!IMPORTANT]
> **`SLSKD_REMOTE_FILE_MANAGEMENT=true` is required** so Sarau can delete partial files and folders left behind by failed or canceled attempts.
>
> Also make sure `/downloads` in `slskd` points to the **same host music folder** indexed by Navidrome so the watcher detects completed albums automatically.

### 3.2 Connect `slskd` to `sarau-hub`

```bash
cat >> ~/sarau/.env <<'EOF'
SARAU_SLSKD_URL=http://192.168.1.10:5030
SARAU_SLSKD_API_KEY=paste_your_SLSKD_KEY_here
EOF

cd ~/sarau
docker compose up -d
docker logs sarau-hub 2>&1 | grep -i slskd
```

Look for `slskd auto-downloader enabled` in the logs. The **Downloads** view and 1-click download buttons are now active on Desktop/Web and Android.

---

## 4. Web Client & PWA Installation

1. Open `http://<server-ip>:4545` in your browser.
2. Open **Settings** (gear icon):
   - **Hub URL** is auto-filled from the page origin.
   - **Device name** identifies this tab/device (e.g. `Laptop`, `Office PC`).
   - **Language** follows your browser by default (`Auto`), or switch manually between **English**, **Português (BR)**, and **Español**.
   - **Accent color** lets you choose among 5 static palettes or **`Cover`** (automatic dominant-color tinting).
3. Install as a standalone **PWA**:
   - **Chrome / Edge / Brave (Desktop):** click the *Install* icon in the address bar.
   - **Android (Chrome):** menu `⋮` → **Add to Home screen / Install app**.

---

## 5. Native Desktop App (Tauri v2)

Prebuilt **Windows (`.exe`/`.msi`)**, **macOS Universal (`.dmg`)**, and **Linux** binaries are available on [**Releases**](https://github.com/burillomom/sarau/releases/latest).

On **Linux Wayland** compositors supporting `zwlr_layer_shell_v1` (e.g. Hyprland, Sway, Niri), the desktop app includes a compact **Dynamic Island** overlay pill with spring morphing, dynamic click-through input region, and automatic rebinding after output sleep/DPMS.

### 5.1 System dependencies (Linux — source builds only)

- **Fedora:**
  ```bash
  sudo dnf install webkit2gtk4.1-devel gtk3-devel libappindicator-gtk3-devel librsvg2-devel openssl-devel
  ```
- **Ubuntu / Debian:**
  ```bash
  sudo apt install libwebkit2gtk-4.1-dev libgtk-3-dev libayatana-appindicator3-dev librsvg2-dev libssl-dev
  ```

### 5.2 Build

```bash
cd apps/desktop
npm ci
npm run build

cd src-tauri
cargo build --release
```

The binary is emitted at `apps/desktop/src-tauri/target/release/sarau-desktop`.

### 5.3 Add to Linux application menu

```bash
mkdir -p ~/.local/bin ~/.local/share/applications ~/.local/share/icons/hicolor/scalable/apps
ln -sf "$(pwd)/target/release/sarau-desktop" ~/.local/bin/sarau
cp ../../../docs/assets/sarau-icon.svg ~/.local/share/icons/hicolor/scalable/apps/sarau.svg

cat > ~/.local/share/applications/sarau.desktop <<'EOF'
[Desktop Entry]
Type=Application
Name=Sarau
Comment=Self-hosted music player with multi-device handoff
Exec=sarau
Icon=sarau
Terminal=false
Categories=AudioVideo;Audio;Player;
StartupWMClass=sarau-desktop
EOF

gtk-update-icon-cache -f -t ~/.local/share/icons/hicolor 2>/dev/null || true
update-desktop-database ~/.local/share/applications 2>/dev/null || true
```

---

## 6. Android, Tablet, Android Auto & Fire TV Stick (single APK)

A single APK powers:
- **Android phones (120Hz):** floating dock, swipe-down mini-player, **offline downloads/cache**, **home-screen widget**, **Party Mode**, **Sleep Timer**, **`slskd` Downloads** screen, **Stats / monthly Wrapped**, and **9:16 Stories share cards** (Album & Wrapped in *Vinyl*, *Poster*, *Glass*, and *Obi* styles, light/dark).
- **Tablets:** dedicated wide-screen layout.
- **Android Auto:** native `MediaLibraryService` (`SarauPlaybackService`) browsing Home, Albums, Artists, Genres, Search, and custom Favorite / Shuffle / Repeat actions.
- **Samsung Modes & Routines / Bluetooth resume (`v0.7.1+`):** declares `MediaButtonReceiver`, `appCategory="audio"`, and `APP_MUSIC` so Samsung Routines lists Sarau under **"Play music"** and resumes playback when headphones connect, even when closed.
- **Fire TV Stick:** 10-foot D-pad UI with a 5-column catalog and fullscreen 16:9 visualizer.

### 6.1 Download or build the APK

- **Download the latest release APK:**
  ```bash
  gh release download -R burillomom/sarau --pattern 'sarau-android-firetv-*.apk'
  ```
- **Or build from source:**
  ```bash
  cd apps/android
  ./gradlew assembleRelease --no-daemon
  # Output: apps/android/app/build/outputs/apk/release/app-release.apk
  ```

> [!NOTE]
> The default `release` build uses the debug keystore so self-hosters can upgrade smoothly via `adb install -r`. Use your own keystore for store or third-party distribution.

### 6.2 Install on Android phone / tablet

- **USB:** enable *USB debugging* and run:
  ```bash
  adb install -r sarau-android-firetv-*.apk
  ```
- **Wi-Fi (Android 11+):** enable *Wireless debugging* and run:
  ```bash
  adb connect <phone-ip>:<port>
  adb -s <phone-ip>:<port> install -r sarau-android-firetv-*.apk
  ```

> [!TIP]
> **Samsung One UI (Modes & Routines / Bluetooth):** after installing **v0.7.1+**, go to **Settings → Apps → Sarau → Battery → Unrestricted** so One UI never blocks `MediaButtonReceiver` from waking the playback service when the app has been closed.

### 6.3 Install on Fire TV Stick

1. Go to **Settings → My Fire TV → About** and click the device name **7 times** to unlock *Developer Options*.
2. Enable **ADB debugging**.
3. Note the IP address under **Network**, then run:
   ```bash
   adb connect <firetv-ip>:5555
   adb -s <firetv-ip>:5555 install -r sarau-android-firetv-*.apk
   ```

### 6.4 First launch

Open **Sarau** → **Settings** (gear icon) → enter your **Hub URL** (e.g. `http://192.168.1.10:4545`), pick a **Device name**, and save. The UI language follows your Android / Fire TV system locale automatically (**English**, **Português**, **Español**).

---

## 7. Headless Daemon (`sarau-daemon`)

Turn a Raspberry Pi or spare Linux box wired to speakers into a first-class Sarau Connect endpoint:

```bash
cargo build --release -p sarau-daemon
cp target/release/sarau-daemon ~/.local/bin/
mkdir -p ~/.config/systemd/user
cp infra/systemd/sarau-daemon.service ~/.config/systemd/user/
nano ~/.config/systemd/user/sarau-daemon.service   # edit SARAU_HUB_URL and SARAU_DEVICE_NAME
systemctl --user daemon-reload
systemctl --user enable --now sarau-daemon
journalctl --user -u sarau-daemon -f
```

---

## 8. Direct Alexa Integration

For Echo playback with no Home Assistant, 1-click Amazon PKCE sign-in, and continuous `ffmpeg` MP3 control, see **[`docs/ALEXA_SETUP.md`](./ALEXA_SETUP.md)**.

---

## 9. Security & Privacy

- Never commit `.env` or `./data/` (both are gitignored).
- Never expose Navidrome (`:4533`) or `slskd` (`:5030`) to the internet. Only `/api/alexa` is exposed publicly, and media URLs use **6-hour HMAC-SHA256 signatures**.
- Set `SARAU_AUTH_TOKEN` when serving over untrusted networks, and prefer [Tailscale](https://tailscale.com/) or WireGuard for remote access.

---

## 10. Troubleshooting (FAQ)

| Symptom | Likely cause | Fix |
| :--- | :--- | :--- |
| `connection refused` on `:4545` | Container stopped or firewall blocking port. | Check `docker ps` / `docker logs sarau-hub` and allow TCP `4545` on your LAN. |
| Empty library / auth error | `NAVIDROME_URL` uses `localhost` inside Docker or wrong credentials. | Use your LAN IP (`http://192.168.1.10:4533`) or shared Docker service hostname. |
| Download button / **Downloads** view missing | `SARAU_SLSKD_URL` or `SARAU_SLSKD_API_KEY` empty in Hub `.env`. | Set both, run `docker compose up -d`, and confirm `slskd auto-downloader enabled` in `docker logs sarau-hub`. |
| Partial files left behind by `slskd` | `SLSKD_REMOTE_FILE_MANAGEMENT` is not enabled. | Set `SLSKD_REMOTE_FILE_MANAGEMENT=true` on the `slskd` container and restart it. |
| Album downloaded by `slskd` never appears in Navidrome | `slskd` `/downloads` mount doesn't match Navidrome's music folder. | Mount the exact same host music directory to `/downloads` in `slskd` and verify file permissions. |
| Sarau missing from **Samsung Modes & Routines → Play music** | APK older than `v0.7.1` or restricted battery mode. | Install `v0.7.1+`, open Sarau once, and set **Settings → Apps → Sarau → Battery → Unrestricted**. |
| Browser doesn't start audio on handoff | Autoplay policy blocked unmuted playback. | Click **Play** once in that browser tab to unlock audio. |
| `adb: device offline` on Fire TV | Device went to sleep. | Wake TV and run `adb disconnect <ip>:5555 && adb connect <ip>:5555`. |
| Alexa controls stall or hit `HTTP 429` | Old image missing `ffmpeg`. | Rebuild/pull the latest image and verify `docker exec sarau-hub ffmpeg -version`. |

# Complete Installation & Configuration Guide

> **English** · [Português (BR)](./SETUP.pt-BR.md) · [Español](./SETUP.es.md)

This guide walks you from zero to **Sarau** playing across every room — while keeping **Navidrome** 100% private on your local network.

![Sarau 4-step setup map](./assets/en/setup-steps.png)

## Contents

1. [Prerequisites](#1-prerequisites)
2. [Run `sarau-hub` with Docker (recommended)](#2-run-sarau-hub-with-docker-recommended)
3. [Web Client & PWA Installation](#3-web-client--pwa-installation)
4. [Native Desktop App (Tauri v2)](#4-native-desktop-app-tauri-v2)
5. [Android & Fire TV Stick (single APK)](#5-android--fire-tv-stick-single-apk)
6. [Headless Daemon (`sarau-daemon`)](#6-headless-daemon-sarau-daemon)
7. [Direct Alexa Integration](#7-direct-alexa-integration)
8. [Security & Privacy](#8-security--privacy)
9. [Troubleshooting (FAQ)](#9-troubleshooting-faq)

---

## 1. Prerequisites

To run the central **Hub** and use Sarau from a browser:

- An **OpenSubsonic** server (e.g. [Navidrome](https://www.navidrome.org/), Gonic, or Subsonic).
- **Docker** and **Docker Compose** (v2).
- `git` to clone the repository.

Optional (only if you want to build native clients from source instead of downloading from [Releases](https://github.com/burillomom/sarau/releases/latest)):

- **Desktop (Tauri v2):** Node.js 22+, Rust (`rustup`), and platform WebKit dependencies.
- **Android / Fire TV:** JDK 17, Android SDK, and `adb` (`android-tools`).
- **Headless daemon:** Rust (`rustup`) and a Linux audio player backend (`mpv`, `ffplay`, or ALSA/PipeWire).

---

## 2. Run `sarau-hub` with Docker (recommended)

The `sarau-hub` container bundles the Rust backend, `ffmpeg` (for continuous Alexa streaming), and the compiled Web/PWA client.

### 2.1 Clone and create `.env`

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
```

### 2.2 Configure `.env`

| Variable | Required | Default | Purpose |
| :--- | :---: | :--- | :--- |
| `NAVIDROME_URL` | **Yes** | — | URL of your Navidrome server reachable from the container (e.g. `http://192.168.1.10:4533`). Avoid `localhost` inside Docker unless sharing network namespace. |
| `NAVIDROME_USER` | **Yes** | — | Your Navidrome username. |
| `NAVIDROME_PASSWORD` | **Yes** | — | Your Navidrome password. |
| `SARAU_BIND` | No | `0.0.0.0:4545` | HTTP/WebSocket bind address and port. |
| `SARAU_DATA_DIR` | No | `/data` | Persistent volume path for SQLite (session state and local Alexa refresh tokens). |
| `SARAU_AUTH_TOKEN` | No | *(empty)* | Optional bearer/query token protecting all `/api/*` routes. |
| `SARAU_ALEXA_ENABLED` | No | `false` | Enables the Alexa adapter (`true`/`false`). See [`ALEXA_SETUP.md`](./ALEXA_SETUP.md). |
| `SARAU_ALEXA_DEVICE_NAME` | No | `Alexa` | Fallback virtual device name before Echo discovery. |
| `SARAU_ALEXA_PUBLIC_URL` | No | *(empty)* | Public HTTPS URL pointing **only** to `/api/alexa` (e.g. `https://your-host.ts.net/sarau-alexa`). |
| `SARAU_ALEXA_SECRET` | No | *(ephemeral)* | HMAC-SHA256 signing key for Alexa media URLs. Generate with `openssl rand -hex 32`. |
| `SARAU_ALEXA_DOMAIN` | No | `amazon.com.br` | Amazon marketplace (`amazon.com`, `amazon.co.uk`, `amazon.de`, `amazon.com.br`, etc.). |
| `SARAU_ALEXA_LOCALE` | No | `pt-BR` | Skill & wake-phrase locale (`en-US`, `en-GB`, `pt-BR`, `es-ES`, etc.). |
| `SARAU_ALEXA_INVOCATION` | No | `sarau` | Invocation name configured on your Alexa Skill. |

> [!TIP]
> Alternatively, you can pull the prebuilt multi-stage image directly from GitHub Container Registry: `ghcr.io/burillomom/sarau:latest`.

### 2.3 Start and verify

```bash
docker compose up -d --build
curl -sSf http://<server-ip>:4545/api/health
```

View logs anytime with:

```bash
docker logs -f sarau-hub
```

---

## 3. Web Client & PWA Installation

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

## 4. Native Desktop App (Tauri v2)

Prebuilt Linux binaries are available on [**Releases**](https://github.com/burillomom/sarau/releases/latest). To build from source:

### 4.1 System dependencies (Linux)

- **Fedora:**
  ```bash
  sudo dnf install webkit2gtk4.1-devel gtk3-devel libappindicator-gtk3-devel librsvg2-devel openssl-devel
  ```
- **Ubuntu / Debian:**
  ```bash
  sudo apt install libwebkit2gtk-4.1-dev libgtk-3-dev libayatana-appindicator3-dev librsvg2-dev libssl-dev
  ```

### 4.2 Build

```bash
cd apps/desktop
npm ci
npm run build

cd src-tauri
cargo build --release
```

The binary is emitted at `apps/desktop/src-tauri/target/release/sarau-desktop`.

### 4.3 Add to Linux application menu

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

## 5. Android & Fire TV Stick (single APK)

Download the latest `sarau-android-firetv-*.apk` from [**Releases**](https://github.com/burillomom/sarau/releases/latest), or build it yourself:

```bash
cd apps/android
./gradlew assembleRelease --no-daemon
```

> [!NOTE]
> The default `release` build uses the debug keystore so self-hosters can upgrade smoothly via `adb install -r`. Use your own keystore for store or third-party distribution.

### 5.1 Install on Android phone

- **USB:** enable *USB debugging* and run:
  ```bash
  adb install -r sarau-android-firetv-*.apk
  ```
- **Wi-Fi (Android 11+):** enable *Wireless debugging* and run:
  ```bash
  adb connect <phone-ip>:<port>
  adb -s <phone-ip>:<port> install -r sarau-android-firetv-*.apk
  ```

### 5.2 Install on Fire TV Stick

1. Go to **Settings → My Fire TV → About** and click the device name **7 times** to unlock *Developer Options*.
2. Enable **ADB debugging**.
3. Note the IP address under **Network**, then run:
   ```bash
   adb connect <firetv-ip>:5555
   adb -s <firetv-ip>:5555 install -r sarau-android-firetv-*.apk
   ```

### 5.3 First launch

Open **Sarau** → **Settings** (gear icon) → enter your **Hub URL** (e.g. `http://192.168.1.10:4545`), pick a **Device name**, and save. The UI language follows your Android / Fire TV system locale automatically (**English**, **Português**, **Español**).

---

## 6. Headless Daemon (`sarau-daemon`)

Turn a Raspberry Pi or spare Linux box wired to speakers into a first-class Sarau Connect endpoint:

```bash
cargo build --release -p sarau-daemon
cp target/release/sarau-daemon ~/.local/bin/
mkdir -p ~/.config/systemd/user
cp infra/systemd/sarau-daemon.service ~/.config/systemd/user/
# Edit SARAU_HUB_URL and SARAU_DEVICE_NAME
systemctl --user daemon-reload
systemctl --user enable --now sarau-daemon
```

---

## 7. Direct Alexa Integration

For Echo playback with no Home Assistant, 1-click Amazon PKCE sign-in, and continuous `ffmpeg` MP3 control, see **[`docs/ALEXA_SETUP.md`](./ALEXA_SETUP.md)**.

---

## 8. Security & Privacy

- Never commit `.env` or `./data/` (both are gitignored).
- Never expose Navidrome (`:4533`) to the internet. Only `/api/alexa` is exposed publicly, and media URLs use **6-hour HMAC-SHA256 signatures**.
- Set `SARAU_AUTH_TOKEN` when serving over untrusted networks, and prefer [Tailscale](https://tailscale.com/) or WireGuard for remote access.

---

## 9. Troubleshooting (FAQ)

| Symptom | Likely cause | Fix |
| :--- | :--- | :--- |
| `connection refused` on `:4545` | Container stopped or firewall blocking port. | Check `docker ps` / `docker logs sarau-hub` and allow TCP `4545` on your LAN. |
| Empty library / auth error | `NAVIDROME_URL` uses `localhost` inside Docker or wrong credentials. | Use your LAN IP (`http://192.168.1.10:4533`) or shared Docker service hostname. |
| Browser doesn't start audio on handoff | Autoplay policy blocked unmuted playback. | Click **Play** once in that browser tab to unlock audio. |
| `adb: device offline` on Fire TV | Device went to sleep. | Wake TV and run `adb disconnect <ip>:5555 && adb connect <ip>:5555`. |
| Alexa controls stall or hit `HTTP 429` | Old image missing `ffmpeg`. | Rebuild with `docker compose up -d --build` and verify `docker exec sarau-hub ffmpeg -version`. |

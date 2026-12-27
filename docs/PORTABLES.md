# Portable Players, Multi-Profile Sync & Custom Themes

> **English** · [Português (BR)](./PORTABLES.pt-BR.md)

The **Sarau Desktop** app includes a dedicated **Portables** workspace for syncing music to USB digital audio players (DAPs) with per-device rules, installing custom bundled themes for **Rockbox** and **EchoPod**, tracking album presence across your PC and Android devices, and importing offline listening logs back into **Sarau Wrapped**.

![Sarau Portables showcase](./assets/en/portables-showcase.png)

## Contents

1. [Safety & Architecture](#1-safety--architecture)
2. [Built-in & Custom Profiles](#2-built-in--custom-profiles)
3. [Per-Profile Rules Explained](#3-per-profile-rules-explained)
4. [Device Presence Badges (PC & Android)](#4-device-presence-badges-pc--android)
5. [iPod / Rockbox Custom Themes](#5-ipod--rockbox-custom-themes)
6. [FiiO Snowsky Echo Mini & EchoPod Themes](#6-fiio-snowsky-echo-mini--echopod-themes)
7. [Offline Scrobbles (`.scrobbler.log` → Wrapped)](#7-offline-scrobbles-scrobblerlog--wrapped)
8. [Storage & Artwork Hygiene](#8-storage--artwork-hygiene)
9. [Troubleshooting](#9-troubleshooting)

---

## 1. Safety & Architecture

![Sarau Portables 4-step pipeline](./assets/en/portable-sync-flow.png)

Every portable sync follows strict non-destructive rules:

- **Copy-only:** Sarau never renames, retags, transcodes, or deletes anything in your Navidrome / server music library. Every audio conversion, artwork resize, and tag adjustment happens strictly on the copy written to your portable player.
- **Dry-run first:** Before copying files, inspect the exact sync plan (albums to copy, estimated bytes, skipped duplicates, and target format).
- **Safe flush on Linux / macOS / Windows:** The desktop sync invokes `sync` before finishing so cached writes are flushed to FAT32/exFAT storage. Always eject the device in your OS before unplugging.
- **No lyrics clutter by default:** Lyric sidecar files (`.lrc`) are excluded from portable copies to save I/O and keep folder listings clean.

---

## 2. Built-in & Custom Profiles

Open **Portables** in the Sarau Desktop sidebar. Three profiles ship ready to use, and you can edit them or create unlimited custom profiles for any USB mass-storage player:

| Profile ID | Target Hardware | Default Audio | Default Artwork | Tag Hygiene | Folder |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `ipod-rockbox` | iPod Video 5.5G / Classic running Rockbox | `FLAC 16/44` | `cover.jpg` (300 px) | Preserve clean tags | `/Music` |
| `echo-mini` | FiiO Snowsky Echo Mini (stock or EchoPod) | `MP3 320 CBR` | Embedded baseline JPEG (500 px) | **ID3v2.3** + **single genre** | `/SD/Music` |
| `sony-walkman` | USB stick / Sony Walkman MP3-only players | `MP3 320 CBR` | Embedded baseline JPEG (300 px) | **ID3v2.3** + **single genre** | `/MUSIC` |

Each profile is stored on **Sarau Hub**, so your queues and synced album records stay available across restarts and visible on every client.

---

## 3. Per-Profile Rules Explained

When editing or creating a profile in **Portables**, you can tune every detail:

| Setting | Options | Why it matters |
| :--- | :--- | :--- |
| **Audio format** | `FLAC 16/44`, `MP3 320 CBR`, `MP3 192 CBR` | Match hardware codec support and storage size. Transcoding happens on the fly through the Hub stream proxy. |
| **Artwork mode** | `Folder (cover.jpg)`, `Embedded (ID3)`, `Both`, `None` | Rockbox reads `cover.jpg` quickly from each album folder; stock DAPs and Echo Mini expect embedded artwork inside each track. |
| **Max artwork size** | e.g. `300 px`, `500 px`, `600 px` | Oversized progressive JPEGs can stall or crash older DAP screens. Sarau converts covers to **baseline JPEG** and resizes them to your cap. |
| **ID3v2.3 compatibility** | On / Off | Many hardware MP3 players fail to read UTF-8 ID3v2.4 frames. Enabling this writes widely compatible ID3v2.3 tags on the copy. |
| **Collapse to single genre** | On / Off | Some firmwares split multi-value tags into broken genre entries. This keeps only the primary genre on the portable copy. |
| **Music folder path** | e.g. `/Music`, `/SD/Music`, `/MUSIC` | Lets you place tracks exactly where each firmware scans (internal storage or microSD card). |
| **Exclude lyrics** | On / Off | Skips `.lrc` sidecars to keep DAP storage and database scans lean. |

---

## 4. Device Presence Badges (PC & Android)

Once a profile finishes syncing (or when you run a library scan on a connected DAP), Sarau Desktop pushes the list of present album IDs to **Sarau Hub**:

- `PUT /api/portable/profiles/{id}/synced` — updates the Hub record of albums currently stored on that player.
- `GET /api/portable/album-devices` — returns a map of album IDs to device badges (`On iPod`, `On Echo Mini`, `Queued`, etc.).

Both **Sarau Desktop** and **Sarau Android (Phone & Tablet)** show compact badges on album cards and album detail pages so you never accidentally queue an album that is already sitting in your pocket.

---

## 5. iPod / Rockbox Custom Themes

Sarau ships two original **320×240** Rockbox themes designed for iPod Video 5.5G / Classic (each in **5 accent tints**: `brass`, `mint`, `coral`, `indigo`, and `berry`):

1. **`Sarau Gabinete`** — Warm obsidian cabinet UI matching the desktop app, rounded cards, Satoshi bitmap fonts (`.fnt`), and a custom USB Connected screen.
2. **`Sarau VFD Deck`** — Y2K vacuum-fluorescent phosphor deck with segmented progress bar, **dynamic volume bar** (replaces the bitrate readout dynamically when adjusting volume), LED status rail (`SHF` / `RPT` / `HOLD`), and a matching custom USB Connected screen.

### 5.1 One-click install from Sarau Desktop

1. Connect your Rockbox iPod over USB so it mounts with a `.rockbox/` directory at the root.
2. Open **Portables** in Sarau Desktop and pick the `ipod-rockbox` profile.
3. Choose your preferred family (`Gabinete` or `VFD Deck`) and accent tint.
4. Click **Install Theme**.
5. Safely eject the iPod. On the device: **Settings → Theme Settings → Browse Theme Files** and pick `sarau-vfd-brass` (or any tint you installed).

### 5.2 Rebuild or customize the theme pack

Source files live in [`tools/rockbox-theme/build_theme.py`](../tools/rockbox-theme/build_theme.py) and compiled outputs are committed under `apps/desktop/src-tauri/rockbox-theme/`.

Requires Python 3 and Pillow (`pip install pillow`):

```bash
# Rebuild all 10 theme variants (5 Gabinete + 5 VFD Deck) and fonts
python3 tools/rockbox-theme/build_theme.py

# Also render 2x verification PNG previews using any sample cover image
python3 tools/rockbox-theme/build_theme.py \
  --preview-dir ./previews \
  --cover /path/to/any/album-cover.jpg
```

You can also pass `SARAU_PREVIEW_COVER=/path/to/cover.jpg` instead of `--cover`. If omitted, the preview generator draws a clean procedural vinyl disc placeholder.

---

## 6. FiiO Snowsky Echo Mini & EchoPod Themes

The **FiiO Snowsky Echo Mini** (`320×170` IPS) can run either its stock firmware or [**EchoPod**](https://github.com/justinmunger/echopod) (an open-source custom firmware with smoother navigation, Cover Flow, and custom `.echotheme` support).

> [!WARNING]
> **Flashing alternative firmware carries risk.** Always verify your exact Echo Mini hardware revision and storage capacity, back up your music/microSD first, verify the firmware image checksum (`sha256sum`), and keep the official FiiO stock firmware on hand if you ever want to revert. Sarau never flashes firmware automatically — only theme files are copied when you click **Install Themes**.

### 6.1 Directory layout on EchoPod

EchoPod looks for themes inside `.echo/Themes/` on the mounted device or microSD card:

```text
<ECHO_ROOT>/
├── .echo/
│   └── Themes/
│       ├── sarau-k7.echotheme
│       └── sarau-k7-vfd.echotheme
└── SD/
    └── Music/
```

### 6.2 Bundled Sarau EchoPod themes

Two custom themes are built for EchoPod (`v0.16+`):

- **`Sarau K7`** — Full-screen symmetrical 1980s cassette deck with edge-to-edge album artwork, overlaid 6-tooth spinning motor reels, crisp Satoshi typography, and a brass-tinted Cover Flow.
- **`Sarau K7 VFD`** — Upright 7-segment phosphor deck inspired by vintage Hi-Fi displays.

### 6.3 One-click install from Sarau Desktop

1. Mount your Echo Mini (or its microSD card) over USB so `.echo/Themes/` is visible.
2. Open **Portables** in Sarau Desktop and select the `echo-mini` profile.
3. Click **Install EchoPod Themes**.
4. Safely eject and select **`Sarau K7`** or **`Sarau K7 VFD`** inside EchoPod's theme menu.

### 6.4 Customize & repack `.echotheme` files

Editable theme sources and static Satoshi TTF fonts live in [`extras/echopod-themes/`](../extras/echopod-themes/):

- `sarau-k7.toml`, `sarau-k7-home.scene`, `sarau-k7-np.scene`
- `sarau-k7-vfd.toml`, `sarau-k7-vfd-home.scene`, `sarau-k7-vfd-np.scene`
- `satoshi_bold.ttf`, `satoshi_medium.ttf`, `satoshi_regular.ttf`

After editing any `.toml` or `.scene` file, pack it into a `.echotheme` bundle using EchoPod's official `tools/theme_pack.py` script and test it in EchoPod's `echo_preview.wasm` previewer before copying it to `.echo/Themes/`.

---

## 7. Offline Scrobbles (`.scrobbler.log` → Wrapped)

Listening on the road with no Wi-Fi doesn't have to leave gaps in your stats.

1. On Rockbox, enable **Settings → Playback Settings → Last.fm Log** (`Yes`). Rockbox writes plays to `.scrobbler.log` at the root of the player.
2. Plug your iPod into your PC and open **Portables** in Sarau Desktop.
3. Click **Import `.scrobbler.log`**.
4. Sarau parses every completed play, **deduplicates** entries against previously imported logs, matches tracks against your Hub library, and folds them into **Stats & monthly Wrapped**.

> [!TIP]
> If you also configured **ListenBrainz** in Settings (see [`SETUP.md`](./SETUP.md#8-listenbrainz-scrobbling--monthly-wrapped)), live plays from Sarau clients are submitted automatically too.

---

## 8. Storage & Artwork Hygiene

Inside **Portables**, you can run quick non-destructive checks against a connected DAP before copying more albums:

- **Duplicate album detection:** Spots albums that exist twice (e.g., an older MP3 folder alongside a newer FLAC folder) so you can free space safely.
- **Oversized embedded art scan:** Flags tracks with huge embedded PNG/JPEG covers that slow down older DAPs.
- **Disk usage overview:** Shows free vs. used space and estimated queue size before starting a sync.

---

## 9. Troubleshooting

| Symptom | Likely cause | Fix |
| :--- | :--- | :--- |
| Device not detected on Linux | Automount path differs or drive not mounted yet. | Sarau scans `/run/media/$USER`, `/media/$USER`, and `/mnt`. Mount the player in your file manager and click **Refresh**. |
| `.echo/Themes` not found on Echo Mini | EchoPod hasn't initialized its folder yet or wrong partition selected. | Boot EchoPod once with the microSD inserted, or mount the microSD root directly and ensure `.echo/Themes/` exists. |
| Broken genres on stock Echo Mini / Walkman | Multi-value genre tags (`Rock / Alternative / Indie`). | Edit the profile and enable **Collapse to single genre** + **ID3v2.3**, then re-sync the affected albums. |
| Album artwork missing on Echo Mini / stock player | Artwork stored as `cover.jpg` only or progressive JPEG. | Set **Artwork mode** to `Embedded (ID3)` or `Both` with max size `300–500 px` (Sarau writes baseline JPEGs automatically). |
| Device badges not showing on Android | Desktop hasn't synced yet or phone hasn't refreshed Hub data. | Complete a sync (or scan the connected player in Desktop) and pull-to-refresh in the Android app. |
| Rockbox theme looks stretched or uses default font | Installed onto a non-320×240 model or theme not selected. | The bundled themes target `320×240` (iPod Video 5.5G / Classic). Re-check **Settings → Theme Settings → Browse Theme Files**. |

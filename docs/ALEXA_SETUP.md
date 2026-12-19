# Direct Alexa Setup (No Home Assistant)

> **English** · [Português (BR)](./ALEXA_SETUP.pt-BR.md) · [Español](./ALEXA_SETUP.es.md)

**Sarau Hub** ships with a built-in **Alexa Device Adapter** and an **embedded Amazon PKCE sign-in proxy**:

- **Skill webhook:** `POST /api/alexa/skill`
- **Continuous live MP3 stream (`ffmpeg`):** `GET /api/alexa/live/{gen}.mp3?exp=...&sig=...`
- **Per-track signed MP3 proxy:** `GET /api/alexa/stream/{track_id}?exp=...&sig=...`
- **Signed cover art proxy:** `GET /api/alexa/cover/{cover_id}?exp=...&sig=...`
- **Health check:** `GET /api/alexa/health`

![Direct Alexa flow diagram](./assets/en/alexa-flow.png)

## Why this architecture works so well

- **Navidrome stays 100% private:** audio/cover URLs carry short-lived **HMAC-SHA256 signatures (6 h)**.
- **No Home Assistant required:** Amazon sign-in runs directly inside `sarau-hub` (no extra ports, no DevTools).
- **No `HTTP 429` throttling:** after a single initial wake (`open sarau`), your Echo attaches to one continuous `ffmpeg` MP3 stream. Play, Pause (digital silence), Next, Previous, and Seek then run **100% locally** inside the Hub.

---

## Step 1 — Expose only `/api/alexa` over HTTPS

Amazon requires a valid HTTPS endpoint. Expose **only** `/api/alexa` — never the rest of Sarau or Navidrome.

### Option A — Tailscale Funnel (easiest)

```bash
tailscale funnel --bg --set-path=/sarau-alexa http://127.0.0.1:4545/api/alexa
curl -sSf https://your-host.ts.net/sarau-alexa/health
```

### Option B — Caddy

```caddyfile
sarau.example.com {
    handle_path /sarau-alexa/* {
        reverse_proxy 127.0.0.1:4545 {
            rewrite * /api/alexa{uri}
        }
    }
}
```

### Option C — Nginx

```nginx
location /sarau-alexa/ {
    proxy_pass http://127.0.0.1:4545/api/alexa/;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_buffering off;
}
```

---

## Step 2 — Enable Alexa in `.env`

Generate a signing secret:

```bash
openssl rand -hex 32
```

Add to `.env`:

```dotenv
SARAU_ALEXA_ENABLED=true
SARAU_ALEXA_DEVICE_NAME=Alexa
SARAU_ALEXA_PUBLIC_URL=https://your-host.ts.net/sarau-alexa
SARAU_ALEXA_SECRET=paste_generated_secret_here
SARAU_ALEXA_DOMAIN=amazon.com
SARAU_ALEXA_LOCALE=en-US
SARAU_ALEXA_INVOCATION=sarau
```

| Country / Region | `SARAU_ALEXA_DOMAIN` | `SARAU_ALEXA_LOCALE` | Wake phrase sent by Hub |
| :--- | :--- | :--- | :--- |
| United States | `amazon.com` | `en-US` | `open sarau` |
| United Kingdom | `amazon.co.uk` | `en-GB` | `open sarau` |
| Brazil | `amazon.com.br` | `pt-BR` | `abrir sarau` |
| Spain | `amazon.es` | `es-ES` | `abrir sarau` |
| France | `amazon.fr` | `fr-FR` | `ouvre sarau` |
| Germany | `amazon.de` | `de-DE` | `öffne sarau` |
| Italy | `amazon.it` | `it-IT` | `apri sarau` |

Restart the container:

```bash
docker compose up -d --build
```

---

## Step 3 — Create a free Custom Skill

1. Open [developer.amazon.com/alexa/console/ask](https://developer.amazon.com/alexa/console/ask) with the **same Amazon account** linked to your Echo.
2. Click **Create Skill**:
   - **Name:** `Sarau`
   - **Primary locale:** match your Echo language (e.g. `English (US)`, `Portuguese (BR)`, or `Spanish (ES)`)
   - **Type:** `Other` → **Custom**
   - **Hosting:** `Provision your own`
3. Under **Interfaces**, enable **Audio Player** and click **Save Interfaces**.
4. Under **Interaction Model → JSON Editor**, paste the matching file:
   - English: [`infra/alexa/interaction-model-en-US.json`](../infra/alexa/interaction-model-en-US.json)
   - Português (BR): [`infra/alexa/interaction-model-pt-BR.json`](../infra/alexa/interaction-model-pt-BR.json)
   - Español: [`infra/alexa/interaction-model-es-ES.json`](../infra/alexa/interaction-model-es-ES.json)
   - Click **Save Model** → **Build Model**.
5. Under **Endpoint**:
   - Select **HTTPS**.
   - **Default Region:** `https://your-host.ts.net/sarau-alexa/skill`
   - **SSL certificate type:** `My development endpoint is a sub-domain of a domain that has a wildcard certificate from a certificate authority`
   - Click **Save Endpoints**.
6. Under **Test**, switch from `Off` to **Development** (immediately active on your real Echo without publishing to the store).

---

## Step 4 — 1-Click Amazon Sign-In (Plug & Play)

1. In **Sarau** (Desktop, Web, or Android), open **Settings → Direct Alexa**.
2. Click **Sign in with Amazon**.
3. Complete sign-in (including 2FA if enabled) through the embedded PKCE proxy inside `sarau-hub`.
4. Sarau saves the `refresh_token` locally in SQLite, auto-refreshes cookies when needed, and discovers your online Echo speakers.

<details>
<summary>Advanced fallback: paste session cookie manually</summary>

If Amazon displays an extra anti-bot challenge in the proxy, open **Use cookie manually**, copy the full `Cookie` header from an authenticated request to your country's Alexa web portal in DevTools (**F12 → Network**), paste it, and click **Connect & discover Echos**.

</details>

---

## Step 5 — Daily Use

- **From any Sarau app:** start playing a track, open the **Device Picker**, and select your Echo.
- **By voice:**
  - *"Alexa, open Sarau"*
  - *"Alexa, next"* / *"Alexa, previous"* / *"Alexa, pause"* / *"Alexa, resume"*

---

## Step 6 — Troubleshooting

| Issue | Fix |
| :--- | :--- |
| `/sarau-alexa/health` does not return `200` | Verify Funnel/proxy points to `http://127.0.0.1:4545/api/alexa` and `SARAU_ALEXA_ENABLED=true`. |
| Skill endpoint error | Ensure valid HTTPS, URL ends with `/skill`, and wildcard subdomain SSL option is selected. |
| "I can't find the skill Sarau" | Confirm **Test** tab is set to **Development** and locale matches your Echo. |
| Controls lag or hit `429` | Verify container has `ffmpeg` (`docker exec sarau-hub ffmpeg -version`) and check `docker logs --tail 100 sarau-hub`. |

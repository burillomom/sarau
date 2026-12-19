# Configurar Alexa directa con Sarau (sin Home Assistant)

> [English](./ALEXA_SETUP.md) · [Português (BR)](./ALEXA_SETUP.pt-BR.md) · **Español**

![Flujo de Alexa directa](./assets/en/alexa-flow.png)

## Paso 1 — Exponer solo `/api/alexa` por HTTPS

- **Tailscale Funnel:**
  ```bash
  tailscale funnel --bg --set-path=/sarau-alexa http://127.0.0.1:4545/api/alexa
  curl -sSf https://tu-host.ts.net/sarau-alexa/health
  ```
- **Caddy / Nginx:** haz proxy únicamente de `/sarau-alexa/` → `http://127.0.0.1:4545/api/alexa/` con `proxy_buffering off`.

## Paso 2 — Activar Alexa en `.env`

```bash
openssl rand -hex 32
```

```dotenv
SARAU_ALEXA_ENABLED=true
SARAU_ALEXA_DEVICE_NAME=Alexa
SARAU_ALEXA_PUBLIC_URL=https://tu-host.ts.net/sarau-alexa
SARAU_ALEXA_SECRET=tu_secreto_generado
SARAU_ALEXA_DOMAIN=amazon.es
SARAU_ALEXA_LOCALE=es-ES
SARAU_ALEXA_INVOCATION=sarau
```

Reinicia con `docker compose up -d --build`.

## Paso 3 — Crear la Custom Skill gratuita

1. Entra en [developer.amazon.com/alexa/console/ask](https://developer.amazon.com/alexa/console/ask).
2. Crea una skill **Custom** (`Provision your own`) en tu idioma (**Spanish (ES)** / **English (US)** / **Portuguese (BR)**).
3. En **Interfaces**, activa **Audio Player** y guarda.
4. En **Interaction Model → JSON Editor**, pega [`infra/alexa/interaction-model-es-ES.json`](../infra/alexa/interaction-model-es-ES.json), guarda y pulsa **Build Model**.
5. En **Endpoint**, elige **HTTPS**, URL `https://tu-host.ts.net/sarau-alexa/skill`, certificado *sub-domain wildcard certificate*, y guarda.
6. En **Test**, cambia de `Off` a **Development**.

## Paso 4 — Inicio de sesión en 1 clic

En Sarau (**Configuración → Alexa Directa**), pulsa **Iniciar sesión con Amazon** para completar el proxy PKCE integrado, guardar el `refresh_token` en SQLite y descubrir tus altavoces Echo automáticamente.

## Paso 5 — Uso diario

Elige tu Echo en el selector de dispositivos de cualquier app o di *"Alexa, abrir Sarau"*. Tras el primer wake, Play/Pause/Siguiente/Anterior/Seek funcionan localmente mediante el stream continuo `ffmpeg` sin errores `HTTP 429`.

<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./docs/assets/sarau-lockup-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="./docs/assets/sarau-lockup-light.svg" />
    <img src="./docs/assets/sarau-lockup-dark.svg" alt="Sarau" height="56" />
  </picture>
</p>

<p>
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-E2AC62?style=flat-square&labelColor=141419" alt="Licencia MIT" /></a>
  <a href="https://github.com/burillomom/sarau/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/burillomom/sarau/ci.yml?branch=main&style=flat-square&labelColor=141419&label=CI" alt="CI" /></a>
  <a href="https://github.com/burillomom/sarau/releases/latest"><img src="https://img.shields.io/github/v/release/burillomom/sarau?style=flat-square&labelColor=141419&color=52CF9C&label=release" alt="Última versión" /></a>
  <img src="https://img.shields.io/badge/backend-Rust%20%2B%20Axum-F4EDE2?style=flat-square&labelColor=141419" alt="Rust + Axum" />
  <img src="https://img.shields.io/badge/desktop-Tauri%20v2-F4EDE2?style=flat-square&labelColor=141419" alt="Tauri v2" />
  <img src="https://img.shields.io/badge/mobile%20%26%20tv-Jetpack%20Compose-52CF9C?style=flat-square&labelColor=141419" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/source-OpenSubsonic-78A6F0?style=flat-square&labelColor=141419" alt="OpenSubsonic" />
</p>

<p>
  <a href="./README.md">English</a> · <a href="./README.pt-BR.md">Português (BR)</a> · <strong>Español</strong>
</p>

Un **sarau** es un encuentro íntimo brasileño donde la música fluye de forma natural de una habitación a otra.

**Sarau** es un reproductor de música de código abierto y autohospedado con **handoff multidispositivo al estilo Spotify Connect** para servidores **OpenSubsonic** (como [Navidrome](https://www.navidrome.org/)). En lugar de transmitir audio desde tu teléfono, un **Hub en Rust** mantiene la sesión oficial y transfiere la reproducción al instante entre PC, navegador/PWA, Android (120Hz), Fire TV Stick, altavoces Linux y Amazon Echo (Alexa).

![Sarau en múltiples dispositivos](./docs/assets/en/devices-showcase.png)

## Características destacadas

| Función | Cómo funciona |
| :--- | :--- |
| **Handoff instantáneo (Connect v1)** | Empieza en el PC, sigue en el móvil o envía el audio a la TV/Echo sin perder el segundo exacto. |
| **Navidrome 100% privado** | Credenciales y archivos permanecen en tu LAN; clientes y Alexa acceden mediante proxies firmados con HMAC. |
| **Clientes nativos dedicados** | Desktop (**Tauri v2**), Web/PWA, **Android 120Hz** (Jetpack Compose + Media3), **Fire TV 10-foot UI** y **daemon headless** en Rust. |
| **Alexa directa (sin Home Assistant)** | Inicio de sesión Amazon PKCE integrado + flujo continuo MP3 con `ffmpeg` para controles locales sin `HTTP 429`. |
| **Tema dinámico y letras LRC** | 6 paletas + extracción automática del color dominante de la portada y letras sincronizadas. |
| **Multilingüe** | **English**, **Português (BR)** y **Español** en apps, documentación y modelos Alexa. |

## Arquitectura

![Arquitectura Sarau Connect](./docs/assets/en/architecture.png)

## Inicio rápido (Docker en 3 minutos)

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
# Edita .env con NAVIDROME_URL (ej. http://192.168.1.10:4533), usuario y contraseña
docker compose up -d --build
```

Abre `http://<ip-del-servidor>:4545` en dos dispositivos, reproduce una canción y cambia de salida desde el selector de dispositivos.

> Descargas listas (**Windows `.exe`/`.msi`**, **macOS Universal `.dmg`**, **Linux Desktop**, APK **Android / Tablet / Fire TV** y **`sarau-daemon`**) en [**Releases**](https://github.com/burillomom/sarau/releases/latest) e imagen Docker `ghcr.io/burillomom/sarau:latest`.

## Guías completas

- **[`docs/SETUP.es.md`](./docs/SETUP.es.md)** — Tutorial paso a paso (Docker, Web/PWA, Desktop, Android/Fire TV, daemon y FAQ).
- **[`docs/ALEXA_SETUP.es.md`](./docs/ALEXA_SETUP.es.md)** — Configuración directa de Amazon Echo / Alexa.
- **[`docs/PROTOCOL.md`](./docs/PROTOCOL.md)** — Especificación del protocolo WebSocket Connect v1.

## Licencia

Distribuido bajo la licencia [MIT](./LICENSE).

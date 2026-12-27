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

**Sarau** es un reproductor de música de código abierto y autohospedado con **handoff multidispositivo al estilo Spotify Connect** para servidores **OpenSubsonic** (como [Navidrome](https://www.navidrome.org/)). En lugar de transmitir audio desde tu teléfono, un **Hub en Rust** mantiene la sesión oficial y transfiere la reproducción al instante entre PC, navegador/PWA, Android/tablet (120Hz), Android Auto, Fire TV Stick, altavoces Linux y Amazon Echo (Alexa).

![Sarau en múltiples dispositivos](./docs/assets/en/devices-showcase.png)

## Características destacadas

| Función | Cómo funciona |
| :--- | :--- |
| **Handoff instantáneo (Connect v1)** | Empieza en el PC, sigue en el móvil o envía el audio a la TV/Echo sin perder el segundo exacto. |
| **Descubrimiento externo + `slskd` (1 clic)** | Encuentra álbumes, EPs y singles ausentes (iTunes/MusicBrainz), los descarga con Soulseek (`slskd`), limpia parciales y vigila Navidrome hasta que estén listos. |
| **Navidrome 100% privado** | Credenciales y archivos permanecen en tu LAN; clientes y Alexa acceden mediante proxies firmados con HMAC. |
| **Android, Tablet, Auto & Fire TV** | App única Jetpack Compose + Media3 con **descargas offline**, **Android Auto**, **widget**, **Samsung Modes & Routines (`MediaButtonReceiver`)**, **Party Mode**, **Sleep Timer**, **tarjetas 9:16 para Stories (Álbum & Wrapped)** y UI 10-foot con visualizador. |
| **Desktop Tauri v2 + Dynamic Island** | Windows, macOS y Linux — con **Dynamic Island** en overlay Wayland (`zwlr_layer_shell_v1`) y cliente Web/PWA. |
| **Reproductores portátiles (DAP Sync)** | Perfiles USB copy-only para **iPod (Rockbox)**, **FiiO Snowsky Echo Mini (EchoPod)**, **Sony Walkman** y reproductores personalizados: formato de audio, portadas JPEG baseline, limpieza `ID3v2.3` + género único, **etiquetas de dispositivo** en PC y Android, y **temas en 1 clic** (`Gabinete` / `VFD Deck` / `Sarau K7`). |
| **Árbol de Géneros y tags** | Organiza géneros en jerarquía padre/hijo y edita etiquetas FLAC/MP3 opcionalmente (`SARAU_MUSIC_DIR`). |
| **ListenBrainz y Wrapped offline** | Envía reproducciones a ListenBrainz e importa `.scrobbler.log` de Rockbox al Wrapped mensual. |
| **Alexa directa (sin Home Assistant)** | Inicio de sesión Amazon PKCE integrado + flujo continuo MP3 con `ffmpeg` para controles locales sin `HTTP 429`. |
| **Tema dinámico y letras LRC** | 6 paletas + extracción automática del color dominante de la portada y letras sincronizadas. |
| **Multilingüe** | **English**, **Português (BR)** y **Español** en apps, documentación y modelos Alexa. |

## Reproductores Portátiles y Temas

![Sarau Portables](./docs/assets/en/portables-showcase.png)

Sincroniza sin tocar tu biblioteca de Navidrome e instala temas personalizados para Rockbox (`320×240`) y EchoPod (`320×170`) desde Sarau Desktop. Consulta **[`docs/PORTABLES.md`](./docs/PORTABLES.md)**.

## Arquitectura

![Arquitectura Sarau Connect](./docs/assets/en/architecture.png)

## Inicio rápido (Docker en 2 minutos)

```bash
mkdir -p ~/sarau && cd ~/sarau

cat > .env <<'EOF'
NAVIDROME_URL=http://192.168.1.10:4533
NAVIDROME_USER=tu_usuario
NAVIDROME_PASSWORD=tu_contrasena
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

# Edita .env con tus datos de Navidrome y levanta el servicio:
docker compose up -d
```

Abre `http://<ip-del-servidor>:4545` en dos dispositivos, reproduce una canción y cambia de salida desde el selector de dispositivos.

> Para configurar **`slskd`**, compilación desde código fuente o **Samsung Modes & Routines**, consulta [**`docs/SETUP.es.md`**](./docs/SETUP.es.md).
>
> Descargas listas (**Windows `.exe`/`.msi`**, **macOS Universal `.dmg`**, **Linux Desktop**, APK **Android / Tablet / Android Auto / Fire TV** y **`sarau-daemon`**) en [**Releases**](https://github.com/burillomom/sarau/releases/latest) e imagen Docker `ghcr.io/burillomom/sarau:latest`.

## Guías completas

- **[`docs/SETUP.es.md`](./docs/SETUP.es.md)** — Tutorial paso a paso (Docker, **`slskd`**, Web/PWA, Desktop + Wayland Dynamic Island, Android/Auto/Fire TV/Samsung, **Portátiles**, **ListenBrainz**, **Árbol de Géneros**, daemon y FAQ).
- **[`docs/PORTABLES.md`](./docs/PORTABLES.md)** — Guía completa de sincronización USB, etiquetas de dispositivo y temas Rockbox/EchoPod.
- **[`docs/ALEXA_SETUP.es.md`](./docs/ALEXA_SETUP.es.md)** — Configuración directa de Amazon Echo / Alexa.
- **[`docs/PROTOCOL.md`](./docs/PROTOCOL.md)** — Especificación del protocolo WebSocket Connect v1.

## Licencia

Distribuido bajo la licencia [MIT](./LICENSE).

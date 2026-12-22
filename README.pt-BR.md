<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./docs/assets/sarau-lockup-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="./docs/assets/sarau-lockup-light.svg" />
    <img src="./docs/assets/sarau-lockup-dark.svg" alt="Sarau" height="56" />
  </picture>
</p>

<p>
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-E2AC62?style=flat-square&labelColor=141419" alt="Licença MIT" /></a>
  <a href="https://github.com/burillomom/sarau/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/burillomom/sarau/ci.yml?branch=main&style=flat-square&labelColor=141419&label=CI" alt="CI" /></a>
  <a href="https://github.com/burillomom/sarau/releases/latest"><img src="https://img.shields.io/github/v/release/burillomom/sarau?style=flat-square&labelColor=141419&color=52CF9C&label=release" alt="Última Release" /></a>
  <img src="https://img.shields.io/badge/backend-Rust%20%2B%20Axum-F4EDE2?style=flat-square&labelColor=141419" alt="Rust + Axum" />
  <img src="https://img.shields.io/badge/desktop-Tauri%20v2-F4EDE2?style=flat-square&labelColor=141419" alt="Tauri v2" />
  <img src="https://img.shields.io/badge/mobile%20%26%20tv-Jetpack%20Compose-52CF9C?style=flat-square&labelColor=141419" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/source-OpenSubsonic-78A6F0?style=flat-square&labelColor=141419" alt="OpenSubsonic" />
</p>

<p>
  <a href="./README.md">English</a> · <strong>Português (BR)</strong> · <a href="./README.es.md">Español</a>
</p>

Um **sarau** é um encontro íntimo onde a música circula naturalmente de cômodo em cômodo.

O **Sarau** é um player de música open-source e self-hosted com **handoff multi-dispositivo estilo Spotify Connect** para servidores **OpenSubsonic** (como [Navidrome](https://www.navidrome.org/)). Em vez de ficar espelhando áudio pelo celular, um **Hub em Rust** mantém a sessão oficial e transfere a reprodução instantaneamente entre PC, navegador/PWA, celular/tablet Android, Android Auto, Fire TV Stick, caixas Linux headless e Amazon Echo (Alexa).

![Sarau em múltiplos dispositivos](./docs/assets/devices-showcase.png)

## Destaques

| Recurso | Como funciona |
| :--- | :--- |
| **Handoff instantâneo (Connect v1)** | Comece no PC, continue no celular ou mande para a TV/Echo sem perder o segundo da faixa. |
| **Descoberta externa + `slskd` (1 clique)** | Encontra álbuns, EPs e singles que faltam (iTunes/MusicBrainz), baixa via Soulseek (`slskd`), limpa parciais automaticamente e monitora o Navidrome até ficar pronto. |
| **Navidrome 100% privado** | Credenciais e arquivos ficam só na sua rede local; clientes e Alexa acessam via proxy assinado no Hub. |
| **Android, Tablet, Auto & Fire TV** | App único Jetpack Compose + Media3 com **cache offline**, **Android Auto**, **widget**, **Samsung Modos e Rotinas (`MediaButtonReceiver`)**, **Party Mode**, **Sleep Timer**, **Wrapped / cards 9:16 para Stories** (*Vinil*, *Poster*, *Glass*, *Obi*) e UI 10-foot com visualizador na TV. |
| **Desktop Tauri v2 + Dynamic Island** | Windows, macOS e Linux — com **Dynamic Island** em overlay Wayland (`zwlr_layer_shell_v1`) no Linux e player Web/PWA. |
| **Alexa direta (sem Home Assistant)** | Login Amazon PKCE embutido no Hub + fluxo contínuo MP3 via `ffmpeg` para Play/Pause/Next/Seek locais sem `HTTP 429`. |
| **Visual refinado e adaptável** | 6 paletas de destaque + extração automática da **cor dominante da capa**, letras sincronizadas (LRC) e dock flutuante. |
| **Multilíngue** | **English**, **Português (BR)** e **Español** nos apps, documentação e modelos da Skill Alexa. |

## Como funciona

![Arquitetura Sarau Connect](./docs/assets/architecture.png)

## Início Rápido (Docker em 2 minutos)

Usando a imagem pronta do GitHub Container Registry (`ghcr.io`), sem precisar compilar:

```bash
mkdir -p ~/sarau && cd ~/sarau

cat > .env <<'EOF'
NAVIDROME_URL=http://192.168.1.10:4533
NAVIDROME_USER=seu_usuario
NAVIDROME_PASSWORD=sua_senha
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
      - TZ=America/Sao_Paulo
      - SARAU_BIND=0.0.0.0:4545
      - SARAU_DATA_DIR=/data
      - SARAU_WEB_DIR=/app/web
    volumes:
      - ./data:/data
EOF

# Edite .env com seus dados do Navidrome e suba:
docker compose up -d
```

Abra `http://<ip-do-seu-servidor>:4545` em dois dispositivos (ex.: PC e celular), dê play e teste trocar a saída no seletor de dispositivos.

> Para configurar **auto-download com `slskd`**, build a partir do código-fonte ou **Samsung Modos e Rotinas**, veja [**`docs/SETUP.pt-BR.md`**](./docs/SETUP.pt-BR.md).
>
> Downloads prontos (**Windows `.exe`/`.msi`**, **macOS Universal `.dmg`**, **Linux Desktop**, **APK Android / Tablet / Android Auto / Fire TV** e **`sarau-daemon`**) em [**Releases**](https://github.com/burillomom/sarau/releases/latest), além da imagem Docker `ghcr.io/burillomom/sarau:latest`.

## Guias Completos

- **[`docs/SETUP.pt-BR.md`](./docs/SETUP.pt-BR.md)** — Tutorial passo a passo pronto para copiar e colar: Docker (GHCR ou build), **`slskd` + descoberta externa**, Web/PWA, Desktop nativo (Linux/Win/Mac + Wayland Dynamic Island), Android / Tablet / Auto / Fire TV / Samsung Rotinas, daemon headless e FAQ.
- **[`docs/ALEXA_SETUP.pt-BR.md`](./docs/ALEXA_SETUP.pt-BR.md)** — Integração direta com Amazon Echo (Tailscale Funnel, Caddy ou Nginx, Custom Skill gratuita e login em 1 clique).
- **[`docs/PROTOCOL.md`](./docs/PROTOCOL.md)** — Especificação do protocolo WebSocket Sarau Connect v1.
- **[`docs/adr/`](./docs/adr/)** — Decisões de arquitetura (ADRs).

## Estrutura do Repositório

```text
├── crates/
│   ├── sarau-core/    # Modelo de domínio, protocolo Connect v1, SessionEngine e cliente OpenSubsonic
│   ├── sarau-hub/     # Servidor Axum: WebSocket hub, SQLite, proxy HMAC, slskd, login Amazon PKCE e live MP3 (ffmpeg)
│   └── sarau-daemon/  # Player headless leve em Rust para caixas dedicadas (Linux / Raspberry Pi)
├── apps/
│   ├── desktop/       # Cliente Tauri v2 + React 19 + TypeScript + Tailwind v4 + Motion (Desktop, Dynamic Island Wayland & Web PWA)
│   └── android/       # App único Kotlin + Jetpack Compose + Media3 (Android 120Hz, Tablet, Auto & Fire TV 10-foot UI)
├── infra/
│   ├── alexa/         # Modelos de interação da Custom Skill (en-US, pt-BR, es-ES)
│   └── systemd/       # Unidade systemd --user de exemplo para o sarau-daemon
└── docs/
    ├── assets/        # Marca (SVGs puros), mockups e diagramas
    ├── adr/           # Architecture Decision Records
    ├── SETUP.pt-BR.md # Guia completo de instalação e configuração (PT-BR / EN / ES)
    ├── ALEXA_SETUP.pt-BR.md # Guia passo a passo da Alexa Direta
    └── PROTOCOL.md    # Especificação Connect v1
```

## Status & Roadmap

- **Pronto:** `sarau-core`, `sarau-hub` (Docker + `ffmpeg`), **auto-download `slskd` + descoberta externa (álbuns, EPs e singles)**, catálogo com gêneros/ano/artistas, letras sincronizadas (LRC), tema dinâmico pela capa, Desktop Tauri v2 (com **Dynamic Island Wayland**) & Web/PWA, **Android 120Hz com cache offline, Android Auto, widget, Party Mode, Sleep Timer, Samsung Modos e Rotinas (`MediaButtonReceiver`) e cards 9:16 (Álbum & Wrapped)**, Fire TV 10-foot UI + visualizador, `sarau-daemon` headless e Alexa Direta com fluxo contínuo MP3 e login PKCE embutido.
- **Próximos passos:** Scrobbling centralizado, ReplayGain e adaptadores Chromecast/DLNA.

## Licença

Distribuído sob a licença [MIT](./LICENSE).

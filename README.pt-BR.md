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
  <img src="https://img.shields.io/badge/backend-Rust%20%2B%20Axum-F4EDE2?style=flat-square&labelColor=141419" alt="Rust + Axum" />
  <img src="https://img.shields.io/badge/desktop-Tauri%20v2-F4EDE2?style=flat-square&labelColor=141419" alt="Tauri v2" />
  <img src="https://img.shields.io/badge/mobile%20%26%20tv-Jetpack%20Compose-52CF9C?style=flat-square&labelColor=141419" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/source-OpenSubsonic-78A6F0?style=flat-square&labelColor=141419" alt="OpenSubsonic" />
</p>

<p>
  <a href="./README.md">English</a> · <strong>Português (BR)</strong> · <a href="./README.es.md">Español</a>
</p>

Um **sarau** é um encontro íntimo onde a música circula naturalmente de cômodo em cômodo.

O **Sarau** é um player de música open-source e self-hosted com **handoff multi-dispositivo estilo Spotify Connect** para servidores **OpenSubsonic** (como [Navidrome](https://www.navidrome.org/)). Em vez de ficar espelhando áudio pelo celular, um **Hub em Rust** mantém a sessão oficial e transfere a reprodução instantaneamente entre PC, navegador/PWA, celular Android, Fire TV Stick, caixas Linux headless e Amazon Echo (Alexa).

![Sarau em múltiplos dispositivos](./docs/assets/devices-showcase.png)

## Destaques

| Recurso | Como funciona |
| :--- | :--- |
| **Handoff instantâneo (Connect v1)** | Comece no PC, continue no celular ou mande para a TV/Echo sem perder o segundo da faixa. |
| **Navidrome 100% privado** | Credenciais e arquivos ficam só na sua rede local; clientes e Alexa acessam via proxy assinado no Hub. |
| **Clientes nativos dedicados** | Desktop (**Tauri v2**), Web/PWA, **Android 120Hz** (Jetpack Compose + Media3), **Fire TV 10-foot UI** e **daemon headless** em Rust. |
| **Alexa direta (sem Home Assistant)** | Login Amazon PKCE embutido no Hub + fluxo contínuo MP3 via `ffmpeg` para Play/Pause/Next/Seek locais sem `HTTP 429`. |
| **Visual refinado e adaptável** | 6 paletas de destaque + extração automática da **cor dominante da capa**, letras sincronizadas (LRC) e dock flutuante. |
| **Catálogo completo** | Ordenação por ano/lançamento, artistas, gêneros, busca rápida, fila reordenável e visualizador em tela cheia na TV. |

## Como funciona

![Arquitetura Sarau Connect](./docs/assets/architecture.png)

## Início Rápido (Docker em 3 minutos)

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
# Edite .env com NAVIDROME_URL (ex.: http://192.168.1.10:4533), usuário e senha
docker compose up -d --build
```

Abra `http://<ip-do-seu-servidor>:4545` em dois dispositivos (ex.: PC e celular), dê play e teste trocar a saída no seletor de dispositivos.

> Downloads prontos (**Windows `.exe`/`.msi`**, **macOS Universal `.dmg`**, **Linux Desktop**, **APK Android / Tablet / Fire TV** e **`sarau-daemon`**) em [**Releases**](https://github.com/burillomom/sarau/releases/latest), além da imagem Docker `ghcr.io/burillomom/sarau:latest`.

## Guias Completos

- **[`docs/SETUP.pt-BR.md`](./docs/SETUP.pt-BR.md)** — Tutorial passo a passo com ilustrações: Docker, variáveis `.env`, Web/PWA, Desktop nativo (Linux/Win/Mac), Android & Fire TV via ADB, daemon headless e FAQ.
- **[`docs/ALEXA_SETUP.pt-BR.md`](./docs/ALEXA_SETUP.pt-BR.md)** — Integração direta com Amazon Echo (Tailscale Funnel, Caddy ou Nginx, Custom Skill gratuita e login em 1 clique).
- **[`docs/PROTOCOL.md`](./docs/PROTOCOL.md)** — Especificação do protocolo WebSocket Sarau Connect v1.
- **[`docs/adr/`](./docs/adr/)** — Decisões de arquitetura (ADRs).

## Estrutura do Repositório

```text
├── crates/
│   ├── sarau-core/    # Modelo de domínio, protocolo Connect v1, SessionEngine e cliente OpenSubsonic
│   ├── sarau-hub/     # Servidor Axum: WebSocket hub, SQLite, proxy HMAC, login Amazon PKCE e live MP3 (ffmpeg)
│   └── sarau-daemon/  # Player headless leve em Rust para caixas dedicadas (Linux / Raspberry Pi)
├── apps/
│   ├── desktop/       # Cliente Tauri v2 + React 19 + TypeScript + Tailwind v4 + Motion (Desktop & Web PWA)
│   └── android/       # App único Kotlin + Jetpack Compose + Media3 (Android 120Hz & Fire TV 10-foot UI)
├── infra/
│   ├── alexa/         # Modelo de interação da Custom Skill (pt-BR)
│   └── systemd/       # Unidade systemd --user de exemplo para o sarau-daemon
└── docs/
    ├── assets/        # Marca (SVGs puros), mockups e diagramas
    ├── adr/           # Architecture Decision Records
    ├── SETUP.md       # Guia completo de instalação e configuração
    ├── ALEXA_SETUP.md # Guia passo a passo da Alexa Direta
    └── PROTOCOL.md    # Especificação Connect v1
```

## Status & Roadmap

- **Pronto:** `sarau-core`, `sarau-hub` (Docker + `ffmpeg`), catálogo com gêneros/ano/artistas, letras sincronizadas (LRC), tema dinâmico pela capa, Desktop Tauri v2 & Web/PWA, Android 120Hz + Fire TV 10-foot UI + visualizador, `sarau-daemon` headless e Alexa Direta com fluxo contínuo MP3 e login PKCE embutido.
- **Próximos passos:** Cache offline no Android, scrobbling centralizado, ReplayGain e adaptadores Chromecast/DLNA.

## Licença

Distribuído sob a licença [MIT](./LICENSE).

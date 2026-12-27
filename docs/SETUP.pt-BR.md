# Guia Completo de Instalação e Configuração

> [English](./SETUP.md) · **Português (BR)** · [Español](./SETUP.es.md)

Este tutorial leva você do zero até o **Sarau** tocando em todos os seus dispositivos — com o **Navidrome** 100% privado na sua rede local e, opcionalmente, **auto-download de álbuns em 1 clique via `slskd` (Soulseek)**.

![Mapa de instalação do Sarau em 5 etapas](./assets/setup-steps.png)

## Sumário

1. [Pré-requisitos](#1-pré-requisitos)
2. [Subindo o `sarau-hub` com Docker (recomendado)](#2-subindo-o-sarau-hub-com-docker-recomendado)
3. [Auto-download com `slskd` e Descoberta Externa (opcional)](#3-auto-download-com-slskd-e-descoberta-externa-opcional)
4. [Usando pela Web e instalando como PWA](#4-usando-pela-web-e-instalando-como-pwa)
5. [App Desktop Nativo (Tauri v2)](#5-app-desktop-nativo-tauri-v2)
6. [Android, Tablet, Android Auto e Fire TV Stick (APK único)](#6-android-tablet-android-auto-e-fire-tv-stick-apk-único)
7. [Players Portáteis, Sync DAP e Temas Personalizados](#7-players-portáteis-sync-dap-e-temas-personalizados)
8. [ListenBrainz Scrobbling e Wrapped Mensal](#8-listenbrainz-scrobbling-e-wrapped-mensal)
9. [Árvore de Gêneros e Edição Direta de Tags](#9-árvore-de-gêneros-e-edição-direta-de-tags)
10. [Daemon Headless (`sarau-daemon`)](#10-daemon-headless-sarau-daemon)
11. [Integrando com a Alexa](#11-integrando-com-a-alexa)
12. [Segurança e Privacidade](#12-segurança-e-privacidade)
13. [Solução de Problemas (FAQ)](#13-solução-de-problemas-faq)

---

## 1. Pré-requisitos

Para rodar o servidor central (**Hub**) e usar no navegador:

- Um servidor **OpenSubsonic** já rodando (ex.: [Navidrome](https://www.navidrome.org/), Gonic ou Subsonic).
- **Docker** e **Docker Compose** (v2).
- `git` e `curl` (opcionais, mas úteis para build local e checagem).

Opcionais (somente se você for compilar os clientes nativos em vez de baixar em [**Releases**](https://github.com/burillomom/sarau/releases/latest)):

- **Desktop (Tauri v2):** Node.js 22+, Rust (`rustup`) e dependências do WebKit da sua plataforma.
- **Android / Fire TV:** JDK 17, Android SDK e `adb` (`android-tools`).
- **Daemon headless:** Rust (`rustup`) e um backend de áudio no Linux (`mpv`, `ffplay` ou ALSA/PipeWire).
- **Auto-download:** uma conta no **Soulseek** e o container `slskd/slskd`.

---

## 2. Subindo o `sarau-hub` com Docker (recomendado)

O container `sarau-hub` já inclui o backend em Rust, o `ffmpeg` (necessário para o fluxo contínuo da Alexa) e o cliente Web/PWA compilado.

### Opção A — Mais rápida: imagem pronta do GHCR (sem compilar)

Ideal para subir em menos de 2 minutos em qualquer servidor Linux / NAS / Raspberry Pi:

```bash
mkdir -p ~/sarau && cd ~/sarau

cat > .env <<'EOF'
# Obrigatórias (troque pelo IP da LAN e credenciais do seu Navidrome)
NAVIDROME_URL=http://192.168.1.10:4533
NAVIDROME_USER=seu_usuario
NAVIDROME_PASSWORD=sua_senha

# Opcionais
SARAU_AUTH_TOKEN=
SARAU_ALEXA_ENABLED=false
SARAU_ALEXA_DEVICE_NAME=Alexa
SARAU_ALEXA_PUBLIC_URL=
SARAU_ALEXA_SECRET=
SARAU_ALEXA_DOMAIN=amazon.com.br
SARAU_ALEXA_LOCALE=pt-BR
SARAU_ALEXA_INVOCATION=sarau

# Opcionais — integração slskd (veja a seção 3)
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
      - TZ=America/Sao_Paulo
      - SARAU_BIND=0.0.0.0:4545
      - SARAU_DATA_DIR=/data
      - SARAU_WEB_DIR=/app/web
    volumes:
      - ./data:/data
EOF

docker compose up -d
```

Edite o `.env` (`nano .env`) com seu `NAVIDROME_URL`, `NAVIDROME_USER` e `NAVIDROME_PASSWORD` reais e aplique com `docker compose up -d`.

Para atualizar no futuro:

```bash
cd ~/sarau
docker compose pull && docker compose up -d
```

### Opção B — Build a partir do código-fonte

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
nano .env   # preencha NAVIDROME_URL, NAVIDROME_USER e NAVIDROME_PASSWORD
docker compose up -d --build
```

Para atualizar no futuro:

```bash
cd sarau
git pull && docker compose up -d --build
```

### 2.1 Referência completa do `.env`

| Variável | Obrigatória | Padrão | Para que serve |
| :--- | :---: | :--- | :--- |
| `NAVIDROME_URL` | **Sim** | — | Endereço do seu Navidrome acessível pelo container (ex.: `http://192.168.1.10:4533`). **Não** use `localhost` se o Navidrome estiver fora do container. |
| `NAVIDROME_USER` | **Sim** | — | Usuário da sua conta no Navidrome. |
| `NAVIDROME_PASSWORD` | **Sim** | — | Senha da sua conta no Navidrome. |
| `SARAU_BIND` | Não | `0.0.0.0:4545` | Interface e porta HTTP/WebSocket do Hub. |
| `SARAU_DATA_DIR` | Não | `/data` | Pasta persistida para o SQLite (sessão, histórico, cache e credenciais Alexa). |
| `SARAU_WEB_DIR` | Não | `/app/web` *(no Docker)* | Diretório com o bundle estático do cliente Web/PWA (`./apps/desktop/dist` fora do Docker). |
| `SARAU_AUTH_TOKEN` | Não | *(vazio)* | Token opcional para proteger todas as rotas `/api/*`. Recomendado se o Hub estiver acessível fora da LAN. |
| `SARAU_ALEXA_ENABLED` | Não | `false` | Ativa o adaptador Alexa (`true`/`false`). Veja [`ALEXA_SETUP.pt-BR.md`](./ALEXA_SETUP.pt-BR.md). |
| `SARAU_ALEXA_DEVICE_NAME` | Não | `Alexa` | Nome de fallback exibido no seletor antes da descoberta dos Echos. |
| `SARAU_ALEXA_PUBLIC_URL` | Não | *(vazio)* | URL pública HTTPS apontando **somente** para `/api/alexa` (ex.: `https://seu-host.ts.net/sarau-alexa`). |
| `SARAU_ALEXA_SECRET` | Não | *(gerado por boot)* | Chave HMAC-SHA256 das URLs de áudio. Gere com `openssl rand -hex 32`. |
| `SARAU_ALEXA_DOMAIN` | Não | `amazon.com` | Marketplace Amazon da sua conta (`amazon.com`, `amazon.co.uk`, `amazon.de`, `amazon.com.br`, `amazon.es`, etc.). |
| `SARAU_ALEXA_LOCALE` | Não | `en-US` | Idioma da Skill e dos comandos de wake (`en-US`, `pt-BR`, `es-ES`, etc.). |
| `SARAU_ALEXA_INVOCATION` | Não | `sarau` | Nome de invocação configurado na Skill Alexa. |
| `SARAU_ALEXA_COOKIE` | Não | *(vazio)* | Cookie opcional do Alexa Remote (normalmente preenchido automaticamente pelo login PKCE na UI). |
| `SARAU_SLSKD_URL` | Não | *(vazio)* | URL da API/web do seu `slskd` acessível pelo container (ex.: `http://192.168.1.10:5030`). |
| `SARAU_SLSKD_API_KEY` | Não | *(vazio)* | Chave de API definida em `SLSKD_API_KEY` no container do `slskd`. |
| `SARAU_MUSIC_DIR` | Não | *(vazio)* | Pasta opcional montada em escrita (ex.: `/music`) para editar tags de gênero diretamente pela Árvore de Gêneros. |
| `TZ` | Não | `UTC` | Fuso horário do container (ex.: `America/Sao_Paulo`) para relógio, logs e virada mensal do Wrapped. |

> [!TIP]
> Se o Navidrome roda no **mesmo servidor Docker** que o Sarau, você pode usar o IP da LAN (`http://192.168.1.10:4533`) ou colocar os containers na mesma rede Docker e usar `http://navidrome:4533`.

### 2.2 Verifique se o Hub subiu bem

```bash
curl -sSf http://<ip-do-servidor>:4545/api/health
echo ""
docker logs -f --tail 50 sarau-hub
```

---

## 3. Auto-download com `slskd` e Descoberta Externa (opcional)

A partir da **v0.7.0**, o Sarau consulta **iTunes / MusicBrainz** para exibir álbuns, EPs e singles que **ainda não estão** na sua biblioteca (tanto na página do artista quanto na busca externa). Com o [`slskd`](https://github.com/slskd/slskd) conectado, você pode baixar qualquer lançamento com **1 clique**:

- O Hub busca o álbum no Soulseek filtrando versões indesejadas (`live`, `acoustic`, `remix`, etc., a menos que você peça).
- Verifica rigorosamente a pasta e a contagem de faixas, trocando automaticamente de fonte se o peer travar ou falhar.
- **Limpa arquivos parciais** de tentativas falhas automaticamente (usando `SLSKD_REMOTE_FILE_MANAGEMENT=true`).
- Monitora o **Navidrome** em segundo plano (inclusive após reiniciar o Hub) até o álbum aparecer pronto para tocar — acompanhável pela tela **Downloads**.

### 3.1 Gere uma API key e suba o `slskd`

```bash
mkdir -p ~/slskd && cd ~/slskd
SLSKD_KEY=$(openssl rand -hex 24)
echo "Guarde esta API key: $SLSKD_KEY"

cat > docker-compose.yml <<EOF
services:
  slskd:
    image: slskd/slskd:latest
    container_name: slskd
    restart: unless-stopped
    ports:
      - "5030:5030"      # Web UI e API usada pelo Sarau
      - "50300:50300"    # Porta Soulseek P2P
    environment:
      - TZ=America/Sao_Paulo
      - SLSKD_REMOTE_CONFIGURATION=true
      - SLSKD_REMOTE_FILE_MANAGEMENT=true
      - SLSKD_API_KEY=${SLSKD_KEY}
      - SLSKD_SLSK_USERNAME=seu_usuario_soulseek
      - SLSKD_SLSK_PASSWORD=sua_senha_soulseek
    volumes:
      - ./slskd-data:/app
      # IMPORTANTE: aponte para a MESMA pasta de músicas que o Navidrome indexa!
      - /caminho/para/suas/musicas:/downloads
EOF

nano docker-compose.yml   # troque usuário/senha Soulseek e o caminho /caminho/para/suas/musicas
docker compose up -d
```

> [!IMPORTANT]
> **`SLSKD_REMOTE_FILE_MANAGEMENT=true` é essencial** para que o Sarau consiga remover arquivos parciais e pastas de tentativas que falharam ou foram canceladas.
>
> Além disso, o volume `/downloads` do `slskd` **precisa apontar para a mesma pasta de músicas** monitorada pelo Navidrome (para que o watcher detecte o álbum assim que o download terminar).

### 3.2 Conecte o `slskd` ao `sarau-hub`

Adicione as duas variáveis ao `.env` do Sarau (substitua pelo IP da LAN ou nome do serviço se estiverem na mesma rede Docker):

```bash
cat >> ~/sarau/.env <<'EOF'
SARAU_SLSKD_URL=http://192.168.1.10:5030
SARAU_SLSKD_API_KEY=cole_aqui_a_SLSKD_KEY
EOF

cd ~/sarau
docker compose up -d
```

Confirme nos logs que a integração foi ativada:

```bash
docker logs sarau-hub 2>&1 | grep -i slskd
```

Você deve ver a mensagem `slskd auto-downloader enabled`. A partir daí, o menu **Downloads** aparece no Desktop/Web e no Android, e álbuns ausentes mostram o botão de download direto.

---

## 4. Usando pela Web e instalando como PWA

1. No navegador do PC ou celular, acesse:
   ```text
   http://<ip-do-servidor>:4545
   ```
2. Na primeira abertura, clique em **Configurações** (ícone de engrenagem):
   - **Endereço do Hub:** já vem preenchido automaticamente com a origem da página.
   - **Nome deste dispositivo:** escolha um nome fácil de reconhecer (ex.: `Notebook`, `PC Escritório`).
   - **Token de acesso:** só preencha se você definiu `SARAU_AUTH_TOKEN` no `.env`.
   - **Idioma:** segue o navegador (`Auto`) ou pode ser fixado em **English**, **Português (BR)** ou **Español**.
   - **Cor de destaque:** escolha entre `Âmbar`, `Mata`, `Terracota`, `Anil`, `Açaí` ou **`Capa`** (extrai automaticamente a cor predominante do álbum atual).
3. Para instalar como **PWA** (janela dedicada sem barras do navegador):
   - **Chrome / Edge / Brave (Desktop):** ícone de *Instalar* no canto direito da barra de endereços.
   - **Android (Chrome):** menu `⋮` → **Adicionar à tela inicial** / **Instalar app**.

---

## 5. App Desktop Nativo (Tauri v2)

Downloads prontos (**Windows `.exe`/`.msi`**, **macOS Universal `.dmg`** e **Linux**) estão disponíveis em [**Releases**](https://github.com/burillomom/sarau/releases/latest).

No **Linux com Wayland** (compositors compatíveis com `zwlr_layer_shell_v1`, como Hyprland/Sway/Niri), o app desktop inclui uma **Dynamic Island** compacta em overlay (com animação *spring* e região de clique dinâmica, que se reconecta automaticamente após suspensão/DPMS do monitor).

### 5.1 Dependências de sistema (Linux — apenas para compilar)

- **Fedora:**
  ```bash
  sudo dnf install webkit2gtk4.1-devel gtk3-devel libappindicator-gtk3-devel librsvg2-devel openssl-devel
  ```
- **Ubuntu / Debian:**
  ```bash
  sudo apt install libwebkit2gtk-4.1-dev libgtk-3-dev libayatana-appindicator3-dev librsvg2-dev libssl-dev
  ```

### 5.2 Compilar

```bash
cd apps/desktop
npm ci
npm run build

cd src-tauri
cargo build --release
```

O binário final fica em `apps/desktop/src-tauri/target/release/sarau-desktop`.

### 5.3 Instalar no menu de aplicativos (Linux)

```bash
mkdir -p ~/.local/bin ~/.local/share/applications ~/.local/share/icons/hicolor/scalable/apps

ln -sf "$(pwd)/target/release/sarau-desktop" ~/.local/bin/sarau
cp ../../../docs/assets/sarau-icon.svg ~/.local/share/icons/hicolor/scalable/apps/sarau.svg

cat > ~/.local/share/applications/sarau.desktop <<'EOF'
[Desktop Entry]
Type=Application
Name=Sarau
Comment=Player de música self-hosted com handoff entre dispositivos
Exec=sarau
Icon=sarau
Terminal=false
Categories=AudioVideo;Audio;Player;
StartupWMClass=sarau-desktop
EOF

gtk-update-icon-cache -f -t ~/.local/share/icons/hicolor 2>/dev/null || true
update-desktop-database ~/.local/share/applications 2>/dev/null || true
```

> [!NOTE]
> Se o seu ambiente de desktop (ex.: KDE Plasma) continuar exibindo um ícone antigo em cache, defina `Icon=/caminho/absoluto/para/sarau.svg` no arquivo `.desktop` e rode `kbuildsycoca6 --noincremental`.

Ao abrir pela primeira vez, informe o endereço do Hub (ex.: `http://192.168.1.10:4545`) e clique em **Salvar**.

---

## 6. Android, Tablet, Android Auto e Fire TV Stick (APK único)

Um único APK serve:
- **Celular Android (120Hz):** dock flutuante, gesto de arrastar para baixo no player, **downloads/cache offline**, **widget na tela inicial**, **Party Mode**, **Sleep Timer**, tela de **Downloads (`slskd`)**, **Estatísticas / Retrospectiva mensal (Wrapped)** e **cards para Stories 9:16** (álbum e Wrapped nos estilos *Vinil*, *Poster*, *Glass* e *Obi*, claro/escuro).
- **Tablet:** layout dedicado em tela ampla.
- **Android Auto:** integração nativa via `MediaLibraryService` (`SarauPlaybackService`), com navegação por início, álbuns, artistas, gêneros, busca e controles de favoritos/aleatório/repetir.
- **Samsung Modos e Rotinas / Bluetooth (`v0.7.1+`):** `MediaButtonReceiver`, categoria `audio` e `APP_MUSIC` declarados no manifest para aparecer em **"Reproduzir música"** e retomar a reprodução ao conectar fones Bluetooth mesmo com o app fechado.
- **Fire TV Stick:** interface 10-foot navegável por D-pad com catálogo em 5 colunas e visualizador em tela cheia.

### 6.1 Baixar o APK pronto ou compilar

- **Baixar a última release direto pelo terminal:**
  ```bash
  # Usando GitHub CLI (ou baixe manualmente em https://github.com/burillomom/sarau/releases/latest)
  gh release download -R burillomom/sarau --pattern 'sarau-android-firetv-*.apk'
  ```
- **Ou compilar do código-fonte:**
  ```bash
  cd apps/android
  ./gradlew assembleRelease --no-daemon
  # Saída: apps/android/app/build/outputs/apk/release/app-release.apk
  ```

> [!NOTE]
> No `build.gradle.kts` padrão, o build `release` é assinado com a keystore de `debug` para facilitar upgrades locais com `adb install -r`. Se for distribuir publicamente, configure sua própria keystore de release.

### 6.2 Instalar no celular / tablet Android

- **Por USB:** ative **Depuração USB** em *Opções do desenvolvedor*, conecte o cabo e rode:
  ```bash
  adb devices
  adb install -r sarau-android-firetv-*.apk
  ```
- **Por Wi-Fi (Android 11+):** ative **Depuração sem fio** em *Opções do desenvolvedor* e conecte usando o `IP:porta` exibido na tela:
  ```bash
  adb connect <ip-do-celular>:<porta>
  adb -s <ip-do-celular>:<porta> install -r sarau-android-firetv-*.apk
  ```

> [!TIP]
> **Samsung One UI (Modos e Rotinas / fones Bluetooth):** após instalar a **v0.7.1+**, vá em **Configurações → Aplicativos → Sarau → Bateria → Sem restrições**. Isso evita que o gerenciamento de energia da Samsung impeça o `MediaButtonReceiver` de acordar o serviço quando o app estiver fechado há muito tempo.

### 6.3 Instalar na Fire TV Stick

1. Na Fire TV, vá em **Configurações → Meu Fire TV → Sobre**.
2. Pressione o botão central do controle **7 vezes** sobre o nome do dispositivo para liberar *Opções do desenvolvedor*.
3. Em **Opções do desenvolvedor**, ative **Depuração ADB** (e **Apps de fontes desconhecidas**, se solicitado).
4. Anote o IP da Fire TV em **Configurações → Meu Fire TV → Sobre → Rede**.
5. No computador:
   ```bash
   adb connect <ip-da-firetv>:5555
   adb -s <ip-da-firetv>:5555 install -r sarau-android-firetv-*.apk
   ```

### 6.4 Primeira configuração no app

1. Abra o **Sarau** e toque no ícone de **Configurações** (engrenagem).
2. Informe **URL do Hub** (ex.: `http://192.168.1.10:4545`), **Nome do dispositivo** (ex.: `Celular`, `Fire TV Sala`) e o token (se configurado).
3. Salve. O app se conecta via WebSocket automaticamente e já sincroniza a biblioteca e a sessão ativa.

**Atalhos úteis:**
- No **celular**, o tema padrão **`Capa`** extrai a cor predominante da capa do álbum com transição suave. Arraste a capa do player para baixo para recolher à barra flutuante.
- Para compartilhar um álbum ou sua retrospectiva mensal nos **Stories (9:16)**, use o ícone de compartilhar dentro do álbum ou na tela de **Estatísticas / Wrapped**.
- Na **Fire TV**, abra a tela **Tocando agora** e selecione **Tela cheia** para ativar o visualizador imersivo 16:9 com letra sincronizada (pressione *Voltar* para sair).

---

## 7. Players Portáteis, Sync DAP e Temas Personalizados

Envie álbuns do Hub para players USB (DAPs) com **perfis copy-only** — sua biblioteca do Navidrome nunca é modificada:

- Perfis prontos para **iPod 5.5G / Classic (Rockbox)**, **FiiO Snowsky Echo Mini (original e EchoPod)** e **Sony Walkman USB**, além de perfis personalizados.
- Conversão por perfil (`FLAC 16/44`, `MP3 320 CBR`, `MP3 192 CBR`), capa JPEG baseline redimensionada (`Pasta`, `ID3`, `Ambos`, `Nenhuma`), **ID3v2.3** e **gênero único**.
- Temas inclusos com instalação em 1 clique: Rockbox **`Gabinete` + `VFD Deck`** (5 cores fósforo, barra dinâmica de volume e tela USB) e EchoPod **`Sarau K7` + `Sarau K7 VFD`**.
- **Selos de presença** (`No iPod`, `No Echo Mini`, `Na fila`) sincronizados entre PC e Android.

Para o tutorial completo, personalização de temas e importação de `.scrobbler.log`, veja **[`docs/PORTABLES.pt-BR.md`](./PORTABLES.pt-BR.md)**.

---

## 8. ListenBrainz Scrobbling e Wrapped Mensal

O Sarau registra seus plays localmente no SQLite para montar **Estatísticas** e o **Wrapped mensal** (com cards 9:16 para Stories). Se quiser enviar também para o [ListenBrainz](https://listenbrainz.org/) (ou servidor compatível como Maloja/Koito):

1. Abra **Configurações → Hub → ListenBrainz**.
2. Mantenha `https://api.listenbrainz.org` (ou informe sua URL compatível).
3. Cole seu **User Token** (em *Settings → User token* no ListenBrainz) e clique em **Salvar**.
4. Plays feitos offline no Rockbox entram pelo botão **Importar `.scrobbler.log`** na aba **Portáteis** (sem duplicar).

---

## 9. Árvore de Gêneros e Edição Direta de Tags

A **Árvore de Gêneros** permite agrupar gêneros em hierarquia pai/filho (ex.: `Rock` → `Post-Punk` → `Shoegaze`), criar gêneros customizados, travar álbuns já curados e, se quiser, gravar as tags de gênero direto nos arquivos FLAC/MP3.

Para liberar a gravação em disco, crie um `docker-compose.override.yml` ao lado do `docker-compose.yml` (ignorado pelo Git) montando sua pasta de músicas em leitura e escrita (`/music:rw`) e defina `SARAU_MUSIC_DIR=/music`:

```yaml
services:
  sarau-hub:
    volumes:
      - /caminho/para/suas/musicas:/music:rw
```

Depois reinicie:

```bash
echo "SARAU_MUSIC_DIR=/music" >> ~/sarau/.env
docker compose up -d
```

> [!WARNING]
> Só ative `SARAU_MUSIC_DIR` se quiser que o Sarau altere tags de gênero diretamente nos arquivos originais. Mantenha backup da biblioteca. Sem essa variável, a árvore continua funcionando em modo virtual/leitura.

---

## 10. Daemon Headless (`sarau-daemon`)

Ideal para transformar um **Raspberry Pi**, mini-PC ou servidor Linux ligado em caixas de som dedicadas em um dispositivo oficial do Sarau Connect.

```bash
cargo build --release -p sarau-daemon
cp target/release/sarau-daemon ~/.local/bin/

mkdir -p ~/.config/systemd/user
cp infra/systemd/sarau-daemon.service ~/.config/systemd/user/
nano ~/.config/systemd/user/sarau-daemon.service   # edite SARAU_HUB_URL e SARAU_DEVICE_NAME

systemctl --user daemon-reload
systemctl --user enable --now sarau-daemon
```

Acompanhe os logs com:

```bash
journalctl --user -u sarau-daemon -f
```

---

## 11. Integrando com a Alexa

Para tocar músicas diretamente nos seus alto-falantes **Amazon Echo** (sem Home Assistant, com login em 1 clique e controle local contínuo via `ffmpeg`), siga o guia dedicado:

👉 **[`docs/ALEXA_SETUP.pt-BR.md`](./ALEXA_SETUP.pt-BR.md)**

---

## 12. Segurança e Privacidade

- **Nunca faça commit do `.env`:** `.env`, `docker-compose.override.yml` e `/data` já estão no `.gitignore`.
- **Mantenha o Navidrome e o `slskd` privados:** nunca abra as portas `4533` ou `5030` para a internet. O Hub faz proxy com assinaturas **HMAC-SHA256 temporárias (6 h)** somente para a Alexa.
- **Proteja redes não confiáveis:** preencha `SARAU_AUTH_TOKEN` com uma senha forte se expuser o Hub além da LAN.
- **Acesso remoto recomendado:** use [Tailscale](https://tailscale.com/) ou WireGuard para acessar seus apps fora de casa sem abrir portas no roteador.

---

## 13. Solução de Problemas (FAQ)

| Sintoma | Causa provável | Como resolver |
| :--- | :--- | :--- |
| `connection refused` ao abrir `:4545` | Container parado ou firewall bloqueando a porta. | Cheque `docker ps` e `docker logs sarau-hub`; libere a porta TCP `4545` no firewall da LAN. |
| Biblioteca vazia / erro de login no Navidrome | `NAVIDROME_URL` apontando para `localhost` dentro do Docker ou credenciais erradas. | Use o IP da LAN (`http://192.168.1.10:4533`) ou nome do serviço na mesma rede Docker; confira usuário/senha no `.env`. |
| Botão de download / menu **Downloads** não aparece | `SARAU_SLSKD_URL` ou `SARAU_SLSKD_API_KEY` vazios no `.env` do Hub. | Preencha ambos, rode `docker compose up -d` e confirme `slskd auto-downloader enabled` em `docker logs sarau-hub`. |
| `slskd` baixa mas ficam arquivos parciais ou não limpa falhas | `SLSKD_REMOTE_FILE_MANAGEMENT` não está habilitado no `slskd`. | Defina `SLSKD_REMOTE_FILE_MANAGEMENT=true` no container do `slskd` e reinicie-o. |
| `slskd` termina o download mas o álbum não aparece no Navidrome | Volume `/downloads` do `slskd` diferente da pasta de músicas do Navidrome. | Monte exatamente a mesma pasta do host em `/downloads` no `slskd` e confira as permissões de leitura/escrita. |
| Edição de tags desativada na Árvore de Gêneros | `SARAU_MUSIC_DIR` vazio ou montado somente leitura. | Monte sua pasta de músicas como `/music:rw`, defina `SARAU_MUSIC_DIR=/music` e confira permissões do container. |
| Player USB não aparece em **Portáteis** | Volume não montado em `/run/media/$USER`, `/media/$USER` ou `/mnt`. | Monte o aparelho no gerenciador de arquivos e clique em **Atualizar**. |
| Botão de tema EchoPod diz que `.echo/Themes` não existe | EchoPod ainda não criou a pasta ou partição errada. | Ligue o EchoPod uma vez com o microSD inserido ou monte a raiz que contém `.echo/Themes/`. |
| Scrobbles do ListenBrainz falhando | Token inválido ou URL incorreta. | Gere um novo token nas configurações do ListenBrainz e salve em **Configurações → Hub → ListenBrainz**. |
| Sarau não aparece em **Samsung Modos e Rotinas → Reproduzir música** | APK anterior à `v0.7.1` (sem `MediaButtonReceiver`) ou bateria restrita. | Atualize para a `v0.7.1+`, abra o app uma vez e defina **Configurações → Aplicativos → Sarau → Bateria → Sem restrições**. |
| Áudio não inicia no navegador após handoff | Política de autoplay do navegador bloqueou o primeiro som. | Clique em **Play** uma vez na aba do navegador para liberar o contexto de áudio. |
| `adb: device offline` na Fire TV | Fire TV entrou em repouso ou conexão TCP antiga caiu. | Acorde a TV e rode `adb disconnect <ip>:5555 && adb connect <ip>:5555`. |
| Celular não aparece no `adb devices` | Porta da Depuração sem fio mudou ao trocar de rede. | Desligue e ligue **Depuração sem fio** no Android e reconecte com o novo `IP:porta`. |
| Controle na Alexa demora ou dá erro 429 | Skill sem fluxo contínuo ou container antigo sem `ffmpeg`. | Atualize/reconstrua o container e verifique `docker exec sarau-hub ffmpeg -version`. |
| Ícone do Desktop não atualiza (Linux KDE) | Cache do Plasma (`icon-cache.kcache`). | Aponte `Icon=` para o arquivo SVG absoluto em `~/.local/share/applications/sarau.desktop`, remova `~/.cache/icon-cache.kcache` e rode `kbuildsycoca6 --noincremental`. |

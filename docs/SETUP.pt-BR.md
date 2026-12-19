# Guia Completo de Instalação e Configuração

> [English](./SETUP.md) · **Português (BR)** · [Español](./SETUP.es.md)

Este tutorial leva você do zero até o **Sarau** tocando em todos os seus dispositivos — com o **Navidrome** 100% privado na sua rede local.

![Mapa de instalação do Sarau em 4 etapas](./assets/setup-steps.png)

## Sumário

1. [Pré-requisitos](#1-pré-requisitos)
2. [Subindo o `sarau-hub` com Docker (recomendado)](#2-subindo-o-sarau-hub-com-docker-recomendado)
3. [Usando pela Web e instalando como PWA](#3-usando-pela-web-e-instalando-como-pwa)
4. [App Desktop Nativo (Tauri v2)](#4-app-desktop-nativo-tauri-v2)
5. [Android e Fire TV Stick (APK único)](#5-android-e-fire-tv-stick-apk-único)
6. [Daemon Headless (`sarau-daemon`)](#6-daemon-headless-sarau-daemon)
7. [Integrando com a Alexa](#7-integrando-com-a-alexa)
8. [Segurança e Privacidade](#8-segurança-e-privacidade)
9. [Solução de Problemas (FAQ)](#9-solução-de-problemas-faq)

---

## 1. Pré-requisitos

Para rodar o servidor central (**Hub**) e usar no navegador:

- Um servidor **OpenSubsonic** já rodando (ex.: [Navidrome](https://www.navidrome.org/), Gonic ou Subsonic).
- **Docker** e **Docker Compose** (v2).
- `git` para clonar o repositório.

Opcionais (somente se você for compilar os clientes nativos):

- **Desktop (Tauri v2):** Node.js 22+, Rust (`rustup`) e dependências do WebKit da sua plataforma.
- **Android / Fire TV:** JDK 17, Android SDK e `adb` (`android-tools`).
- **Daemon headless:** Rust (`rustup`) e um backend de áudio no Linux (`mpv`, `ffplay` ou ALSA/PipeWire).

---

## 2. Subindo o `sarau-hub` com Docker (recomendado)

O container `sarau-hub` já inclui o backend em Rust, o `ffmpeg` (necessário para o fluxo contínuo da Alexa) e o cliente Web/PWA compilado.

### 2.1 Clone e crie o `.env`

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
```

### 2.2 Preencha as variáveis do `.env`

| Variável | Obrigatória | Padrão | Para que serve |
| :--- | :---: | :--- | :--- |
| `NAVIDROME_URL` | **Sim** | — | Endereço do seu Navidrome acessível pelo container (ex.: `http://192.168.1.10:4533`). **Não** use `localhost` se o Navidrome estiver fora do container. |
| `NAVIDROME_USER` | **Sim** | — | Usuário da sua conta no Navidrome. |
| `NAVIDROME_PASSWORD` | **Sim** | — | Senha da sua conta no Navidrome. |
| `SARAU_BIND` | Não | `0.0.0.0:4545` | Interface e porta HTTP/WebSocket do Hub. |
| `SARAU_DATA_DIR` | Não | `/data` | Pasta persistida para o SQLite (sessão atual e credenciais Alexa criptografadas/locais). |
| `SARAU_AUTH_TOKEN` | Não | *(vazio)* | Token opcional para proteger todas as rotas `/api/*`. Recomendado se o Hub estiver acessível fora da LAN. |
| `SARAU_ALEXA_ENABLED` | Não | `false` | Ativa o adaptador Alexa (`true`/`false`). Veja [`ALEXA_SETUP.pt-BR.md`](./ALEXA_SETUP.pt-BR.md). |
| `SARAU_ALEXA_DEVICE_NAME` | Não | `Alexa` | Nome de fallback exibido no seletor antes da descoberta dos Echos. |
| `SARAU_ALEXA_PUBLIC_URL` | Não | *(vazio)* | URL pública HTTPS apontando **somente** para `/api/alexa` (ex.: `https://seu-host.ts.net/sarau-alexa`). |
| `SARAU_ALEXA_SECRET` | Não | *(gerado por boot)* | Chave HMAC-SHA256 das URLs de áudio. Gere com `openssl rand -hex 32`. |
| `SARAU_ALEXA_DOMAIN` | Não | `amazon.com.br` | Marketplace Amazon da sua conta (`amazon.com`, `amazon.co.uk`, `amazon.de`, etc.). |
| `SARAU_ALEXA_LOCALE` | Não | `pt-BR` | Idioma da Skill e dos comandos de wake. |
| `SARAU_ALEXA_INVOCATION` | Não | `sarau` | Nome de invocação configurado na Skill Alexa. |

> [!TIP]
> Se o Navidrome roda no **mesmo servidor Docker** que o Sarau, você pode usar o IP da LAN (`http://192.168.1.10:4533`) ou adicionar ambos na mesma rede Docker e apontar para `http://navidrome:4533`.

### 2.3 Suba e verifique

```bash
docker compose up -d --build
```

Teste se o Hub respondeu:

```bash
curl -sSf http://<ip-do-servidor>:4545/api/health
```

Acompanhe os logs quando precisar diagnosticar algo:

```bash
docker logs -f sarau-hub
```

---

## 3. Usando pela Web e instalando como PWA

1. No navegador do PC ou celular, acesse:
   ```text
   http://<ip-do-servidor>:4545
   ```
2. Na primeira abertura, clique em **Configurações** (ícone de engrenagem):
   - **Endereço do Hub:** já vem preenchido automaticamente com a origem da página.
   - **Nome deste dispositivo:** escolha um nome fácil de reconhecer (ex.: `Notebook`, `PC Escritório`).
   - **Token de acesso:** só preencha se você definiu `SARAU_AUTH_TOKEN` no `.env`.
   - **Cor de destaque:** escolha entre `Âmbar`, `Mata`, `Terracota`, `Anil`, `Açaí` ou **`Capa`** (extrai automaticamente a cor predominante do álbum atual).
3. Para instalar como **PWA** (janela dedicada sem barras do navegador):
   - **Chrome / Edge / Brave (Desktop):** ícone de *Instalar* no canto direito da barra de endereços.
   - **Android (Chrome):** menu `⋮` → **Adicionar à tela inicial** / **Instalar app**.

---

## 4. App Desktop Nativo (Tauri v2)

O app desktop usa **Tauri v2** (WebView nativa do sistema, super leve) e oferece a mesma interface fluida com ícone próprio na bandeja/launcher.

### 4.1 Dependências de sistema (Linux)

- **Fedora:**
  ```bash
  sudo dnf install webkit2gtk4.1-devel gtk3-devel libappindicator-gtk3-devel librsvg2-devel openssl-devel
  ```
- **Ubuntu / Debian:**
  ```bash
  sudo apt install libwebkit2gtk-4.1-dev libgtk-3-dev libayatana-appindicator3-dev librsvg2-dev libssl-dev
  ```

### 4.2 Compilar

```bash
cd apps/desktop
npm ci
npm run build

cd src-tauri
cargo build --release
```

O binário final fica em `apps/desktop/src-tauri/target/release/sarau-desktop`.

### 4.3 Instalar no menu de aplicativos (Linux)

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

## 5. Android e Fire TV Stick (APK único)

Um único APK serve tanto **celular Android** (interface 120Hz com dock flutuante e gesto de arrastar para baixo no player) quanto **Fire TV Stick** (interface 10-foot navegável por controle D-pad com catálogo em 5 colunas e visualizador em tela cheia).

### 5.1 Compilar o APK

```bash
cd apps/android
./gradlew assembleRelease --no-daemon
```

O APK gerado fica em:

```text
apps/android/app/build/outputs/apk/release/app-release.apk
```

> [!NOTE]
> No `build.gradle.kts` padrão, o build `release` é assinado com a keystore de `debug` para facilitar upgrades locais com `adb install -r`. Se for distribuir publicamente, configure sua própria keystore de release.

### 5.2 Instalar no celular Android

- **Por USB:** ative **Depuração USB** em *Opções do desenvolvedor*, conecte o cabo e rode:
  ```bash
  adb devices
  adb install -r apps/android/app/build/outputs/apk/release/app-release.apk
  ```
- **Por Wi-Fi (Android 11+):** ative **Depuração sem fio** em *Opções do desenvolvedor* e conecte usando o `IP:porta` exibido na tela:
  ```bash
  adb connect <ip-do-celular>:<porta>
  adb -s <ip-do-celular>:<porta> install -r apps/android/app/build/outputs/apk/release/app-release.apk
  ```

### 5.3 Instalar na Fire TV Stick

1. Na Fire TV, vá em **Configurações → Meu Fire TV → Sobre**.
2. Pressione o botão central do controle **7 vezes** sobre o nome do dispositivo para liberar *Opções do desenvolvedor*.
3. Em **Opções do desenvolvedor**, ative **Depuração ADB** (e **Apps de fontes desconhecidas**, se solicitado).
4. Anote o IP da Fire TV em **Configurações → Meu Fire TV → Sobre → Rede**.
5. No computador:
   ```bash
   adb connect <ip-da-firetv>:5555
   adb -s <ip-da-firetv>:5555 install -r apps/android/app/build/outputs/apk/release/app-release.apk
   ```

### 5.4 Primeira configuração no app

1. Abra o **Sarau** e toque no ícone de **Configurações** (engrenagem).
2. Informe **URL do Hub** (ex.: `http://192.168.1.10:4545`), **Nome do dispositivo** (ex.: `Celular`, `Fire TV Sala`) e o token (se configurado).
3. Salve. O app se conecta via WebSocket automaticamente e já sincroniza a biblioteca e a sessão ativa.

**Atalhos úteis:**
- No **celular**, o tema padrão **`Capa`** extrai a cor predominante da capa do álbum com transição suave. Arraste a capa do player para baixo para recolher à barra flutuante.
- Na **Fire TV**, abra a tela **Tocando agora** e selecione **Tela cheia** para ativar o visualizador imersivo 16:9 com letra sincronizada (pressione *Voltar* para sair).

---

## 6. Daemon Headless (`sarau-daemon`)

Ideal para transformar um **Raspberry Pi**, mini-PC ou servidor Linux ligado em caixas de som dedicadas em um dispositivo oficial do Sarau Connect.

```bash
cargo build --release -p sarau-daemon
cp target/release/sarau-daemon ~/.local/bin/
```

Configure o serviço systemd de usuário usando o modelo em [`infra/systemd/sarau-daemon.service`](../infra/systemd/sarau-daemon.service):

```bash
mkdir -p ~/.config/systemd/user
cp infra/systemd/sarau-daemon.service ~/.config/systemd/user/
# Edite SARAU_HUB_URL e SARAU_DEVICE_NAME no arquivo copiado
systemctl --user daemon-reload
systemctl --user enable --now sarau-daemon
```

Acompanhe os logs com:

```bash
journalctl --user -u sarau-daemon -f
```

---

## 7. Integrando com a Alexa

Para tocar músicas diretamente nos seus alto-falantes **Amazon Echo** (sem Home Assistant, com login em 1 clique e controle local contínuo via `ffmpeg`), siga o guia dedicado:

👉 **[`docs/ALEXA_SETUP.pt-BR.md`](./ALEXA_SETUP.pt-BR.md)**

---

## 8. Segurança e Privacidade

- **Nunca faça commit do `.env`:** o arquivo `.env` e a pasta `/data` já estão no `.gitignore`.
- **Mantenha o Navidrome privado:** nunca abra a porta `4533` para a internet. O Hub faz proxy com assinaturas **HMAC-SHA256 temporárias (6 h)** somente para a Alexa.
- **Proteja redes não confiáveis:** preencha `SARAU_AUTH_TOKEN` com uma senha forte se expuser o Hub além da LAN.
- **Acesso remoto recomendado:** use [Tailscale](https://tailscale.com/) ou WireGuard para acessar seus apps fora de casa sem abrir portas no roteador.

---

## 9. Solução de Problemas (FAQ)

| Sintoma | Causa provável | Como resolver |
| :--- | :--- | :--- |
| `connection refused` ao abrir `:4545` | Container parado ou firewall bloqueando a porta. | Cheque `docker ps` e `docker logs sarau-hub`; libere a porta TCP `4545` no firewall da LAN. |
| Biblioteca vazia / erro de login no Navidrome | `NAVIDROME_URL` apontando para `localhost` dentro do Docker ou credenciais erradas. | Use o IP da LAN (`http://192.168.1.10:4533`) ou nome do serviço na mesma rede Docker; confira usuário/senha no `.env`. |
| Áudio não inicia no navegador após handoff | Política de autoplay do navegador bloqueou o primeiro som. | Clique em **Play** uma vez na aba do navegador para liberar o contexto de áudio. |
| `adb: device offline` na Fire TV | Fire TV entrou em repouso ou conexão TCP antiga caiu. | Acorde a TV e rode `adb disconnect <ip>:5555 && adb connect <ip>:5555`. |
| Celular não aparece no `adb devices` | Porta da Depuração sem fio mudou ao trocar de rede. | Desligue e ligue **Depuração sem fio** no Android e reconecte com o novo `IP:porta`. |
| Controle na Alexa demora ou dá erro 429 | Skill sem fluxo contínuo ou container antigo sem `ffmpeg`. | Reconstrua com `docker compose up -d --build` e verifique `docker exec sarau-hub ffmpeg -version`. |
| Ícone do Desktop não atualiza (Linux KDE) | Cache do Plasma (`icon-cache.kcache`). | Aponte `Icon=` para o arquivo SVG absoluto em `~/.local/share/applications/sarau.desktop`, remova `~/.cache/icon-cache.kcache` e rode `kbuildsycoca6 --noincremental`. |

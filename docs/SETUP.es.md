# Guía Completa de Instalación y Configuración

> [English](./SETUP.md) · [Português (BR)](./SETUP.pt-BR.md) · **Español**

![Mapa de instalación en 5 pasos](./assets/en/setup-steps.png)

## 1. Requisitos previos

- Un servidor **OpenSubsonic** (ej. [Navidrome](https://www.navidrome.org/)).
- **Docker** y **Docker Compose** v2.
- `git` y `curl` (opcionales, útiles para compilación local y diagnóstico).
- Opcional para descargas automáticas: una cuenta **Soulseek** y el contenedor `slskd/slskd`.

## 2. Levantar `sarau-hub` con Docker

### Opción A — Imagen lista de GHCR (sin compilar)

```bash
mkdir -p ~/sarau && cd ~/sarau

cat > .env <<'EOF'
NAVIDROME_URL=http://192.168.1.10:4533
NAVIDROME_USER=tu_usuario
NAVIDROME_PASSWORD=tu_contrasena
SARAU_AUTH_TOKEN=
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
      - TZ=UTC
      - SARAU_BIND=0.0.0.0:4545
      - SARAU_DATA_DIR=/data
      - SARAU_WEB_DIR=/app/web
    volumes:
      - ./data:/data
EOF

docker compose up -d
curl -sSf http://<ip-del-servidor>:4545/api/health
```

Para actualizar: `cd ~/sarau && docker compose pull && docker compose up -d`.

### Opción B — Compilar desde el código fuente

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
nano .env   # completa NAVIDROME_URL, NAVIDROME_USER y NAVIDROME_PASSWORD
docker compose up -d --build
```

## 3. Descarga automática con `slskd` (opcional)

Desde la **v0.7.0**, Sarau muestra álbumes, EPs y singles ausentes (vía iTunes / MusicBrainz) y permite descargarlos en **1 clic** con `slskd` (Soulseek), limpiando archivos parciales automáticamente y vigilando Navidrome hasta que aparezcan listos.

```bash
mkdir -p ~/slskd && cd ~/slskd
SLSKD_KEY=$(openssl rand -hex 24)
echo "Guarda esta API key: $SLSKD_KEY"

cat > docker-compose.yml <<EOF
services:
  slskd:
    image: slskd/slskd:latest
    container_name: slskd
    restart: unless-stopped
    ports:
      - "5030:5030"
      - "50300:50300"
    environment:
      - SLSKD_REMOTE_CONFIGURATION=true
      - SLSKD_REMOTE_FILE_MANAGEMENT=true
      - SLSKD_API_KEY=${SLSKD_KEY}
      - SLSKD_SLSK_USERNAME=tu_usuario_soulseek
      - SLSKD_SLSK_PASSWORD=tu_contrasena_soulseek
    volumes:
      - ./slskd-data:/app
      - /ruta/a/tu/musica:/downloads   # misma carpeta que indexa Navidrome
EOF

nano docker-compose.yml
docker compose up -d
```

> [!IMPORTANT]
> `SLSKD_REMOTE_FILE_MANAGEMENT=true` es necesario para que Sarau limpie archivos parciales de intentos fallidos, y `/downloads` debe coincidir con la carpeta de música indexada por Navidrome.

Luego añade al `.env` de Sarau y reinicia:

```bash
cat >> ~/sarau/.env <<'EOF'
SARAU_SLSKD_URL=http://192.168.1.10:5030
SARAU_SLSKD_API_KEY=pega_aqui_tu_SLSKD_KEY
EOF

cd ~/sarau && docker compose up -d
docker logs sarau-hub 2>&1 | grep -i slskd
```

## 4. Web y PWA

Abre `http://<ip-del-servidor>:4545` en el navegador, abre **Configuración**, elige el nombre del dispositivo, idioma (**Auto / English / Português / Español**) y color de acento (`Cover` extrae el color dominante de la portada). Puedes instalarla como PWA desde el menú del navegador.

## 5. Desktop Nativo (Tauri v2)

Descarga el binario desde [**Releases**](https://github.com/burillomom/sarau/releases/latest) (**Windows**, **macOS Universal** y **Linux**). En Linux con **Wayland** (`zwlr_layer_shell_v1`), incluye la cápsula overlay **Dynamic Island**. Para compilar desde el código fuente:

```bash
cd apps/desktop
npm ci && npm run build
cd src-tauri
cargo build --release
```

## 6. Android, Tablet, Android Auto y Fire TV Stick (APK único)

Incluye caché/descargas **offline**, **Android Auto**, widget, **Party Mode**, **Sleep Timer**, vista **Downloads (`slskd`)**, **Wrapped / tarjetas 9:16 para Stories** y soporte para **Samsung Modes & Routines / Bluetooth** (`MediaButtonReceiver`, `v0.7.1+`).

Descarga `sarau-android-firetv-*.apk` desde [**Releases**](https://github.com/burillomom/sarau/releases/latest) (o `gh release download -R burillomom/sarau --pattern 'sarau-android-firetv-*.apk'`) o compila con `./gradlew assembleRelease --no-daemon` dentro de `apps/android`.

- **Android:** `adb install -r sarau-android-firetv-*.apk`
- **Fire TV:** activa *Depuración ADB* en Opciones de desarrollador y ejecuta:
  ```bash
  adb connect <ip-firetv>:5555
  adb -s <ip-firetv>:5555 install -r sarau-android-firetv-*.apk
  ```

> [!TIP]
> **Samsung One UI:** tras instalar **v0.7.1+**, configura **Ajustes → Aplicaciones → Sarau → Batería → Sin restricciones** para que las rutinas de Bluetooth puedan despertar el servicio cuando la app está cerrada.

## 7. Reproductores portátiles, ListenBrainz y Árbol de Géneros

- **Portátiles (USB DAP Sync):** perfiles copy-only para **iPod Rockbox**, **FiiO Snowsky Echo Mini (EchoPod)** y **Sony Walkman**, con transcodificación (`FLAC 16/44` / `MP3 320` / `MP3 192`), portadas JPEG baseline, limpieza `ID3v2.3` + género único, **etiquetas de dispositivo** en PC y Android, e instalación en 1 clic de los temas **`Gabinete` / `VFD Deck`** (Rockbox) y **`Sarau K7` / `Sarau K7 VFD`** (EchoPod). Guía completa: **[`docs/PORTABLES.md`](./PORTABLES.md)**.
- **ListenBrainz y Wrapped mensual:** configura tu token en **Configuración → Hub → ListenBrainz** e importa plays offline `.scrobbler.log` desde la pestaña **Portátiles**.
- **Árbol de Géneros y edición de tags:** define `SARAU_MUSIC_DIR=/music` y monta tu carpeta de música como `/music:rw` en `docker-compose.override.yml` para editar etiquetas FLAC/MP3 directamente en disco (opcional).

## 8. Daemon Headless (`sarau-daemon`)

```bash
cargo build --release -p sarau-daemon
cp target/release/sarau-daemon ~/.local/bin/
cp infra/systemd/sarau-daemon.service ~/.config/systemd/user/
systemctl --user daemon-reload && systemctl --user enable --now sarau-daemon
```

## 9. Alexa directa

Consulta **[`docs/ALEXA_SETUP.es.md`](./ALEXA_SETUP.es.md)** para configurar Amazon Echo sin Home Assistant.

## 10. Seguridad

- Nunca subas `.env`, `docker-compose.override.yml` ni `./data/` a Git.
- Nunca expongas los puertos `4533` (Navidrome) ni `5030` (`slskd`) a internet.
- Activa `SARAU_AUTH_TOKEN` fuera de una red privada y usa [Tailscale](https://tailscale.com/) o WireGuard para acceso remoto.

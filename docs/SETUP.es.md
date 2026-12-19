# Guía Completa de Instalación y Configuración

> [English](./SETUP.md) · [Português (BR)](./SETUP.pt-BR.md) · **Español**

![Mapa de instalación en 4 pasos](./assets/en/setup-steps.png)

## 1. Requisitos previos

- Un servidor **OpenSubsonic** (ej. [Navidrome](https://www.navidrome.org/)).
- **Docker** y **Docker Compose** v2.
- `git`.

## 2. Levantar `sarau-hub` con Docker

```bash
git clone https://github.com/burillomom/sarau.git
cd sarau
cp .env.example .env
# Completa NAVIDROME_URL, NAVIDROME_USER y NAVIDROME_PASSWORD
docker compose up -d --build
curl -sSf http://<ip-del-servidor>:4545/api/health
```

También está disponible la imagen lista `ghcr.io/burillomom/sarau:latest`.

## 3. Web y PWA

Abre `http://<ip-del-servidor>:4545` en el navegador, abre **Configuración**, elige el nombre del dispositivo, idioma (**Auto / English / Português / Español**) y color de acento (`Cover` extrae el color dominante de la portada). Puedes instalarla como PWA desde el menú del navegador.

## 4. Desktop Nativo (Tauri v2)

Descarga el binario desde [**Releases**](https://github.com/burillomom/sarau/releases/latest) o compila desde el código fuente:

```bash
cd apps/desktop
npm ci && npm run build
cd src-tauri
cargo build --release
```

## 5. Android y Fire TV Stick (APK único)

Descarga `sarau-android-firetv-*.apk` desde [**Releases**](https://github.com/burillomom/sarau/releases/latest) o compila con `./gradlew assembleRelease --no-daemon` dentro de `apps/android`.

- **Android:** `adb install -r sarau-android-firetv-*.apk`
- **Fire TV:** activa *Depuración ADB* en Opciones de desarrollador y ejecuta:
  ```bash
  adb connect <ip-firetv>:5555
  adb -s <ip-firetv>:5555 install -r sarau-android-firetv-*.apk
  ```

En el primer inicio, configura la **URL del Hub** (`http://192.168.1.10:4545`). La interfaz se adapta automáticamente al idioma del sistema.

## 6. Daemon Headless (`sarau-daemon`)

```bash
cargo build --release -p sarau-daemon
cp target/release/sarau-daemon ~/.local/bin/
cp infra/systemd/sarau-daemon.service ~/.config/systemd/user/
systemctl --user daemon-reload && systemctl --user enable --now sarau-daemon
```

## 7. Alexa directa

Consulta **[`docs/ALEXA_SETUP.es.md`](./ALEXA_SETUP.es.md)** para configurar Amazon Echo sin Home Assistant.

## 8. Seguridad

- Nunca subas `.env` ni `./data/` a Git.
- Nunca expongas el puerto `4533` de Navidrome a internet.
- Activa `SARAU_AUTH_TOKEN` fuera de una red privada y usa [Tailscale](https://tailscale.com/) o WireGuard para acceso remoto.

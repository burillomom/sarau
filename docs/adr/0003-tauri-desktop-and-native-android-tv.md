# Tauri desktop client and native Android/Fire TV app

For the desktop and web experience we chose Tauri v2 with React 19, TypeScript, Tailwind CSS v4, and Motion; for the upcoming mobile and Fire TV client (v0.2) we chose native Kotlin with Jetpack Compose and Media3 (ExoPlayer) rather than a single cross-platform Flutter app.

## Considered Options

- **Flutter for all platforms:** Offers a single codebase, but carries a recognizable non-native desktop feel and weaker ergonomics compared to web-crafted players like Feishin.
- **Electron:** Great visual polish, but consumes significantly more memory and disk than Tauri using the system WebView.

## Consequences

- The desktop frontend doubles immediately as a standalone Web/PWA client served directly by `sarau-hub`, enabling instant multi-device testing in v0.1.
- Fire TV Stick (Fire OS / Android) and Android phones will share one native Kotlin codebase with true background audio services, lock-screen controls, and a 10-foot D-pad TV interface in v0.2.

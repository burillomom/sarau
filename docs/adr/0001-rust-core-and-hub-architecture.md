# Rust core and Hub architecture

Sarau needs a small, always-on Hub for self-hosted servers and a future headless playback daemon for PCs and Raspberry Pis. We chose a Rust Cargo workspace with a pure `sarau-core` crate shared by `sarau-hub` and future native binaries, rather than Go or Node.js.

## Considered Options

- **Go:** Simpler concurrency ergonomics, but cannot share the session state machine cleanly with a Rust Tauri desktop shell or embedded audio daemon.
- **Node.js / TypeScript:** Shares types with the React frontend, but carries a heavier runtime footprint and GC overhead for a homelab container.

## Consequences

- `sarau-core` stays free of HTTP server, SQLite, and GUI dependencies so it can compile everywhere (Hub, Tauri, headless daemon, and WASM if needed).
- `apps/desktop/src-tauri` is excluded from the root Cargo workspace so `cargo test --workspace` and Docker builds never require GTK or WebKit headers.

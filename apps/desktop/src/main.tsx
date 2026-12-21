import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import "@fontsource-variable/plus-jakarta-sans";
import "@fontsource-variable/jetbrains-mono";
import "./styles/app.css";
import { App } from "./App";
import { IslandApp } from "./island/IslandApp";

const params = new URLSearchParams(window.location.search);
const isIslandWindow = params.get("window") === "island";

const rootEl = document.documentElement;
if (isIslandWindow) {
  rootEl.classList.add("island-mode");
}

// Track input modality so pointer clicks in WebKitGTK never leave stuck focus rings.
rootEl.dataset.focusMode = "pointer";
window.addEventListener(
  "pointerdown",
  () => {
    rootEl.dataset.focusMode = "pointer";
  },
  { capture: true, passive: true },
);
window.addEventListener(
  "keydown",
  (e) => {
    if (e.key === "Tab" || e.key.startsWith("Arrow") || e.key === "Enter" || e.key === " ") {
      rootEl.dataset.focusMode = "keyboard";
    }
  },
  { capture: true, passive: true },
);

createRoot(document.getElementById("root")!).render(
  <StrictMode>{isIslandWindow ? <IslandApp /> : <App />}</StrictMode>,
);

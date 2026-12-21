import type { DeviceKind } from "../types/protocol";
import type { AppLocale } from "./i18n";

export type AccentTint =
  | "brass"
  | "emerald"
  | "terracotta"
  | "indigo"
  | "berry"
  | "dynamic";

export const ACCENT_TINTS: Array<{ id: AccentTint; label: string; swatchClass: string }> = [
  { id: "brass", label: "Âmbar", swatchClass: "swatch-brass" },
  { id: "emerald", label: "Mata", swatchClass: "swatch-emerald" },
  { id: "terracotta", label: "Terracota", swatchClass: "swatch-terracotta" },
  { id: "indigo", label: "Anil", swatchClass: "swatch-indigo" },
  { id: "berry", label: "Açaí", swatchClass: "swatch-berry" },
  { id: "dynamic", label: "Capa", swatchClass: "swatch-dynamic" },
];

export type IslandPosition = "off" | "top-center" | "top-left" | "top-right";
export type IslandVisibility = "playing" | "always";

export interface SarauConfig {
  hubUrl: string;
  deviceId: string;
  deviceName: string;
  deviceKind: DeviceKind;
  authToken: string;
  tint: AccentTint;
  locale: AppLocale;
  showMomentCard: boolean;
  islandPosition: IslandPosition;
  islandVisibility: IslandVisibility;
}

export function applyTint(tint: AccentTint): void {
  if (typeof document !== "undefined") {
    document.documentElement.dataset.tint = tint;
  }
}

const STORAGE_KEY = "sarau.config.v1";

export function isTauriEnvironment(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

function generateId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `dev-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
}

function detectDeviceKind(): DeviceKind {
  if (isTauriEnvironment()) return "desktop";
  if (typeof navigator !== "undefined") {
    const ua = navigator.userAgent.toLowerCase();
    if (ua.includes("aft") || ua.includes("firetv")) return "fire_tv";
    if (ua.includes("android")) return "android";
  }
  return "web";
}

function detectDeviceName(kind: DeviceKind): string {
  if (kind === "desktop") return "Sarau Desktop";
  if (kind === "fire_tv") return "Fire TV";
  if (kind === "android") return "Android Browser";
  return "Sarau Web";
}

function defaultHubUrl(): string {
  if (isTauriEnvironment()) {
    return "http://localhost:4545";
  }
  if (typeof window !== "undefined") {
    const { protocol, origin } = window.location;
    if (protocol === "http:" || protocol === "https:") {
      return origin;
    }
  }
  return "http://localhost:4545";
}

export function normalizeHubUrl(raw: string): string {
  return raw.trim().replace(/\/+$/, "");
}

export function loadConfig(): SarauConfig {
  const fallbackKind = detectDeviceKind();
  const defaults: SarauConfig = {
    hubUrl: defaultHubUrl(),
    deviceId: generateId(),
    deviceName: detectDeviceName(fallbackKind),
    deviceKind: fallbackKind,
    authToken: "",
    tint: "brass",
    locale: "auto",
    showMomentCard: true,
    islandPosition: "top-center",
    islandVisibility: "playing",
  };

  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(defaults));
      return defaults;
    }
    const parsed = JSON.parse(raw) as Partial<SarauConfig>;
    const validTints: AccentTint[] = ["brass", "emerald", "terracotta", "indigo", "berry", "dynamic"];
    const validLocales: AppLocale[] = ["auto", "en", "pt-BR", "es"];
    const validIslandPos: IslandPosition[] = ["off", "top-center", "top-left", "top-right"];
    const validIslandVis: IslandVisibility[] = ["playing", "always"];
    const tint = parsed.tint && validTints.includes(parsed.tint) ? parsed.tint : defaults.tint;
    const locale =
      parsed.locale && validLocales.includes(parsed.locale) ? parsed.locale : defaults.locale;
    const islandPosition =
      parsed.islandPosition && validIslandPos.includes(parsed.islandPosition)
        ? parsed.islandPosition
        : defaults.islandPosition;
    const islandVisibility =
      parsed.islandVisibility && validIslandVis.includes(parsed.islandVisibility)
        ? parsed.islandVisibility
        : defaults.islandVisibility;
    return {
      hubUrl: parsed.hubUrl ? normalizeHubUrl(parsed.hubUrl) : defaults.hubUrl,
      deviceId: parsed.deviceId || defaults.deviceId,
      deviceName: parsed.deviceName || defaults.deviceName,
      deviceKind: parsed.deviceKind || fallbackKind,
      authToken: parsed.authToken || "",
      tint,
      locale,
      showMomentCard:
        typeof parsed.showMomentCard === "boolean"
          ? parsed.showMomentCard
          : defaults.showMomentCard,
      islandPosition,
      islandVisibility,
    };
  } catch {
    return defaults;
  }
}

export function saveConfig(config: SarauConfig): SarauConfig {
  const normalized: SarauConfig = {
    ...config,
    hubUrl: normalizeHubUrl(config.hubUrl),
    deviceName: config.deviceName.trim() || detectDeviceName(config.deviceKind),
    authToken: config.authToken.trim(),
  };
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(normalized));
  } catch {
    // ignore storage quota errors
  }
  return normalized;
}

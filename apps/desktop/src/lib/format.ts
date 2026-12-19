import type { DeviceKind } from "../types/protocol";

export function formatDuration(ms: number): string {
  if (!Number.isFinite(ms) || ms <= 0) return "0:00";
  const totalSec = Math.floor(ms / 1000);
  const hours = Math.floor(totalSec / 3600);
  const minutes = Math.floor((totalSec % 3600) / 60);
  const seconds = totalSec % 60;
  const secStr = String(seconds).padStart(2, "0");
  if (hours > 0) {
    return `${hours}:${String(minutes).padStart(2, "0")}:${secStr}`;
  }
  return `${minutes}:${secStr}`;
}

export function formatTotalDuration(ms: number): string {
  if (!Number.isFinite(ms) || ms <= 0) return "0 min";
  const totalMin = Math.round(ms / 60_000);
  if (totalMin < 60) return `${totalMin} min`;
  const hours = Math.floor(totalMin / 60);
  const mins = totalMin % 60;
  return mins > 0 ? `${hours} h ${mins} min` : `${hours} h`;
}

export function formatDeviceKind(kind: DeviceKind): string {
  switch (kind) {
    case "desktop":
      return "Desktop";
    case "web":
      return "Navegador";
    case "android":
      return "Android";
    case "fire_tv":
      return "Fire TV";
    case "alexa":
      return "Alexa";
    case "daemon":
      return "Daemon";
  }
}

export function formatAudioSpec(suffix: string | null, bitRate: number | null): string {
  const parts: string[] = [];
  if (suffix) parts.push(suffix.toLowerCase());
  if (bitRate && bitRate > 0) parts.push(`${bitRate} kbps`);
  return parts.join(" ");
}

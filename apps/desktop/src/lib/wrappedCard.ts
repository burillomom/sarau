import type { ListeningStats } from "../types/protocol";
import { buildCoverUrl } from "./api";
import type { SarauConfig } from "./config";

const CARD_W = 1080;
const CARD_H = 1600;

const PT_MONTHS = [
  "Janeiro",
  "Fevereiro",
  "Março",
  "Abril",
  "Maio",
  "Junho",
  "Julho",
  "Agosto",
  "Setembro",
  "Outubro",
  "Novembro",
  "Dezembro",
];

export function formatMonthLabel(monthKey: string): string {
  const [y, m] = monthKey.split("-");
  const idx = Number(m) - 1;
  if (!y || Number.isNaN(idx) || idx < 0 || idx > 11) return monthKey;
  return `${PT_MONTHS[idx]} ${y}`;
}

function formatHoursMinutes(ms: number): string {
  const totalMin = Math.floor(ms / 60_000);
  const h = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  if (h <= 0) return `${m} min`;
  return `${h}h ${m}m`;
}

function loadImage(url: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = url;
  });
}

function sampleDominantRgb(img: HTMLImageElement | null): [number, number, number] {
  if (!img) return [245, 185, 66];
  try {
    const tiny = document.createElement("canvas");
    tiny.width = 24;
    tiny.height = 24;
    const ctx = tiny.getContext("2d");
    if (!ctx) return [245, 185, 66];
    ctx.drawImage(img, 0, 0, 24, 24);
    const data = ctx.getImageData(0, 0, 24, 24).data;
    let rSum = 0;
    let gSum = 0;
    let bSum = 0;
    let weightSum = 0;
    for (let i = 0; i < data.length; i += 4) {
      const r = data[i];
      const g = data[i + 1];
      const b = data[i + 2];
      const max = Math.max(r, g, b);
      const min = Math.min(r, g, b);
      const sat = max === 0 ? 0 : (max - min) / max;
      const lum = (r + g + b) / 3;
      if (lum < 28 || lum > 235) continue;
      const w = 0.25 + sat * 2.5;
      rSum += r * w;
      gSum += g * w;
      bSum += b * w;
      weightSum += w;
    }
    if (weightSum < 1) return [245, 185, 66];
    return [
      Math.round(rSum / weightSum),
      Math.round(gSum / weightSum),
      Math.round(bSum / weightSum),
    ];
  } catch {
    return [245, 185, 66];
  }
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.arcTo(x + w, y, x + w, y + h, r);
  ctx.arcTo(x + w, y + h, x, y + h, r);
  ctx.arcTo(x, y + h, x, y, r);
  ctx.arcTo(x, y, x + w, y, r);
  ctx.closePath();
}

function truncateText(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string {
  if (ctx.measureText(text).width <= maxWidth) return text;
  let clipped = text;
  while (clipped.length > 1 && ctx.measureText(`${clipped}…`).width > maxWidth) {
    clipped = clipped.slice(0, -1);
  }
  return `${clipped}…`;
}

export async function renderWrappedCardCanvas(
  config: SarauConfig,
  stats: ListeningStats,
  periodLabel: string,
): Promise<HTMLCanvasElement> {
  const canvas = document.createElement("canvas");
  canvas.width = CARD_W;
  canvas.height = CARD_H;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    throw new Error("Canvas 2D indisponível neste navegador.");
  }

  const topAlbum = stats.top_albums[0] ?? null;
  const topCoverUrl = topAlbum?.cover_art_id
    ? buildCoverUrl(config, topAlbum.cover_art_id, 600)
    : null;
  const coverImg = topCoverUrl ? await loadImage(topCoverUrl) : null;
  const [cr, cg, cb] = sampleDominantRgb(coverImg);
  const accentCss = `rgb(${cr}, ${cg}, ${cb})`;
  const accentSoft = `rgba(${cr}, ${cg}, ${cb}, 0.22)`;

  // Deep base background
  const bg = ctx.createLinearGradient(0, 0, CARD_W, CARD_H);
  bg.addColorStop(0, "#101014");
  bg.addColorStop(0.55, "#0b0b0e");
  bg.addColorStop(1, "#08080a");
  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, CARD_W, CARD_H);

  // Ambient glow behind cover art
  const glow1 = ctx.createRadialGradient(CARD_W * 0.5, 420, 40, CARD_W * 0.5, 420, 620);
  glow1.addColorStop(0, `rgba(${cr}, ${cg}, ${cb}, 0.42)`);
  glow1.addColorStop(0.55, `rgba(${cr}, ${cg}, ${cb}, 0.10)`);
  glow1.addColorStop(1, "rgba(0, 0, 0, 0)");
  ctx.fillStyle = glow1;
  ctx.fillRect(0, 0, CARD_W, CARD_H);

  const glow2 = ctx.createRadialGradient(180, 1480, 20, 180, 1480, 520);
  glow2.addColorStop(0, `rgba(${cr}, ${cg}, ${cb}, 0.18)`);
  glow2.addColorStop(1, "rgba(0, 0, 0, 0)");
  ctx.fillStyle = glow2;
  ctx.fillRect(0, 0, CARD_W, CARD_H);

  // Header
  ctx.textAlign = "left";
  ctx.fillStyle = accentCss;
  ctx.font = '700 26px "Space Grotesk", "Inter", system-ui, sans-serif';
  ctx.fillText("SARAU WRAPPED", 76, 98);

  ctx.textAlign = "right";
  ctx.fillStyle = "rgba(255,255,255,0.62)";
  ctx.font = '500 26px "JetBrains Mono", ui-monospace, monospace';
  ctx.fillText(periodLabel.toUpperCase(), CARD_W - 76, 98);

  ctx.strokeStyle = "rgba(255,255,255,0.10)";
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(76, 126);
  ctx.lineTo(CARD_W - 76, 126);
  ctx.stroke();

  // #1 Album hero artwork
  const artSize = 460;
  const artX = (CARD_W - artSize) / 2;
  const artY = 178;

  ctx.save();
  ctx.shadowColor = "rgba(0,0,0,0.65)";
  ctx.shadowBlur = 48;
  ctx.shadowOffsetY = 24;
  drawRoundedRect(ctx, artX, artY, artSize, artSize, 28);
  ctx.fillStyle = "#1c1c22";
  ctx.fill();
  ctx.restore();

  ctx.save();
  drawRoundedRect(ctx, artX, artY, artSize, artSize, 28);
  ctx.clip();
  if (coverImg) {
    ctx.drawImage(coverImg, artX, artY, artSize, artSize);
  } else {
    const ph = ctx.createLinearGradient(artX, artY, artX + artSize, artY + artSize);
    ph.addColorStop(0, accentSoft);
    ph.addColorStop(1, "#1c1c22");
    ctx.fillStyle = ph;
    ctx.fillRect(artX, artY, artSize, artSize);
  }
  ctx.restore();

  drawRoundedRect(ctx, artX, artY, artSize, artSize, 28);
  ctx.strokeStyle = "rgba(255,255,255,0.14)";
  ctx.lineWidth = 2;
  ctx.stroke();

  // Hero caption
  ctx.textAlign = "center";
  if (topAlbum) {
    ctx.fillStyle = accentCss;
    ctx.font = '700 20px "JetBrains Mono", ui-monospace, monospace';
    ctx.fillText(`ÁLBUM #1 · ${topAlbum.plays} PLAYS`, CARD_W / 2, 692);

    ctx.fillStyle = "#f5f5f7";
    ctx.font = '700 46px "Space Grotesk", "Inter", system-ui, sans-serif';
    ctx.fillText(truncateText(ctx, topAlbum.album, CARD_W - 152), CARD_W / 2, 748);

    ctx.fillStyle = "rgba(255,255,255,0.68)";
    ctx.font = '500 28px "Inter", system-ui, sans-serif';
    ctx.fillText(truncateText(ctx, topAlbum.artist, CARD_W - 152), CARD_W / 2, 792);
  } else {
    ctx.fillStyle = "#f5f5f7";
    ctx.font = '700 42px "Space Grotesk", "Inter", system-ui, sans-serif';
    ctx.fillText("Meu resumo no Sarau", CARD_W / 2, 738);
  }

  // 4 KPI pills
  const kpis = [
    { label: "TEMPO", value: formatHoursMinutes(stats.total_listened_ms) },
    { label: "PLAYS", value: String(stats.total_plays) },
    { label: "ÁLBUNS", value: String(stats.unique_albums) },
    {
      label: "PICO",
      value: stats.peak_hour !== null ? `${String(stats.peak_hour).padStart(2, "0")}h` : "—",
    },
  ];
  const gap = 20;
  const pillW = (CARD_W - 152 - gap * 3) / 4;
  const pillY = 838;
  const pillH = 112;
  kpis.forEach((k, i) => {
    const px = 76 + i * (pillW + gap);
    drawRoundedRect(ctx, px, pillY, pillW, pillH, 20);
    ctx.fillStyle = "rgba(255,255,255,0.06)";
    ctx.fill();
    ctx.strokeStyle = "rgba(255,255,255,0.10)";
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.fillStyle = "rgba(255,255,255,0.52)";
    ctx.font = '600 18px "JetBrains Mono", ui-monospace, monospace';
    ctx.fillText(k.label, px + pillW / 2, pillY + 38);

    ctx.fillStyle = "#ffffff";
    ctx.font = '700 34px "Space Grotesk", "Inter", system-ui, sans-serif';
    ctx.fillText(k.value, px + pillW / 2, pillY + 84);
  });

  // Top 5 Albums & Top 5 Artists
  const listY = 1020;
  const colW = (CARD_W - 152 - 52) / 2;
  const leftX = 76;
  const rightX = 76 + colW + 52;

  ctx.textAlign = "left";
  ctx.fillStyle = accentCss;
  ctx.font = '700 20px "JetBrains Mono", ui-monospace, monospace';
  ctx.fillText("TOP 5 ÁLBUNS", leftX, listY);
  ctx.fillText("TOP 5 ARTISTAS", rightX, listY);

  stats.top_albums.slice(0, 5).forEach((alb, i) => {
    const y = listY + 58 + i * 74;
    ctx.fillStyle = "rgba(255,255,255,0.36)";
    ctx.font = '700 26px "JetBrains Mono", ui-monospace, monospace';
    ctx.fillText(String(i + 1), leftX, y);

    ctx.fillStyle = "#f5f5f7";
    ctx.font = '600 26px "Inter", system-ui, sans-serif';
    ctx.fillText(truncateText(ctx, alb.album, colW - 48), leftX + 38, y - 4);

    ctx.fillStyle = "rgba(255,255,255,0.52)";
    ctx.font = '400 19px "Inter", system-ui, sans-serif';
    ctx.fillText(truncateText(ctx, `${alb.artist} · ${alb.plays} plays`, colW - 48), leftX + 38, y + 22);
  });

  stats.top_artists.slice(0, 5).forEach((art, i) => {
    const y = listY + 58 + i * 74;
    ctx.fillStyle = "rgba(255,255,255,0.36)";
    ctx.font = '700 26px "JetBrains Mono", ui-monospace, monospace';
    ctx.fillText(String(i + 1), rightX, y);

    ctx.fillStyle = "#f5f5f7";
    ctx.font = '600 26px "Inter", system-ui, sans-serif';
    ctx.fillText(truncateText(ctx, art.artist, colW - 48), rightX + 38, y - 4);

    ctx.fillStyle = "rgba(255,255,255,0.52)";
    ctx.font = '400 19px "Inter", system-ui, sans-serif';
    ctx.fillText(`${art.plays} plays · ${formatHoursMinutes(art.listened_ms)}`, rightX + 38, y + 22);
  });

  // Footer
  ctx.strokeStyle = "rgba(255,255,255,0.10)";
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(76, 1474);
  ctx.lineTo(CARD_W - 76, 1474);
  ctx.stroke();

  ctx.textAlign = "left";
  ctx.fillStyle = "#f5f5f7";
  ctx.font = '700 42px "Space Grotesk", "Inter", system-ui, sans-serif';
  ctx.fillText("sarau", 76, 1540);
  const w = ctx.measureText("sarau").width;
  ctx.fillStyle = accentCss;
  ctx.fillRect(76 + w + 6, 1524, 14, 14);

  ctx.textAlign = "right";
  ctx.fillStyle = "rgba(255,255,255,0.48)";
  ctx.font = '500 20px "JetBrains Mono", ui-monospace, monospace';
  ctx.fillText("SELF-HOSTED · LOSSLESS", CARD_W - 76, 1536);

  return canvas;
}

export function canvasToBlob(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob((blob) => {
      if (blob) resolve(blob);
      else reject(new Error("Falha ao exportar PNG."));
    }, "image/png");
  });
}

export async function downloadWrappedPng(canvas: HTMLCanvasElement, filename: string): Promise<void> {
  const blob = await canvasToBlob(canvas);
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export async function copyWrappedPng(canvas: HTMLCanvasElement): Promise<boolean> {
  if (!navigator.clipboard || typeof ClipboardItem === "undefined") {
    return false;
  }
  const blob = await canvasToBlob(canvas);
  await navigator.clipboard.write([new ClipboardItem({ "image/png": blob })]);
  return true;
}

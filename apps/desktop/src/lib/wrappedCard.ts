import type { ListeningStats } from "../types/protocol";
import { WORDMARK_BODY, WORDMARK_RATIO, WORDMARK_SQUARE } from "../components/BrandMark";
import { buildCoverUrl } from "./api";
import type { SarauConfig } from "./config";
import {
  contrastInk,
  darkenForLight,
  defaultThemeForStyle,
  extractCoverPalette,
  loadCoverImage,
  STORY_HEIGHT,
  STORY_WIDTH,
  type RgbColor,
  type StoryPalette,
  type StoryStyle,
  type StoryTheme,
} from "./storyCard";

export type { StoryPalette, StoryStyle, StoryTheme };
export { defaultThemeForStyle, extractCoverPalette, STORY_HEIGHT, STORY_WIDTH };

export type WrappedFocus = "all" | "albums" | "artists";

export interface WrappedCardOptions {
  style: StoryStyle;
  theme: StoryTheme;
  focus: WrappedFocus;
  showHourChart: boolean;
  showGenres: boolean;
}

const FONT_DISPLAY = '"Space Grotesk", "Inter", system-ui, sans-serif';
const FONT_BODY = '"Plus Jakarta Sans", "Inter", system-ui, sans-serif';
const FONT_MONO = '"JetBrains Mono", ui-monospace, monospace';

const FALLBACK_SWATCHES: RgbColor[] = [
  { r: 230, g: 168, b: 86 },
  { r: 132, g: 82, b: 64 },
  { r: 62, g: 76, b: 96 },
  { r: 214, g: 204, b: 192 },
];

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

export function formatWrappedHoursMinutes(ms: number): string {
  const totalMin = Math.max(0, Math.floor(ms / 60_000));
  const h = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  if (h <= 0) return `${m} min`;
  return `${h}h ${m}m`;
}

function rgbStr(c: RgbColor, alpha = 1): string {
  return `rgba(${c.r}, ${c.g}, ${c.b}, ${alpha})`;
}

function luminance(c: RgbColor): number {
  return 0.299 * c.r + 0.587 * c.g + 0.114 * c.b;
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
) {
  const rr = Math.max(0, Math.min(r, w / 2, h / 2));
  ctx.beginPath();
  ctx.moveTo(x + rr, y);
  ctx.arcTo(x + w, y, x + w, y + h, rr);
  ctx.arcTo(x + w, y + h, x, y + h, rr);
  ctx.arcTo(x, y + h, x, y, rr);
  ctx.arcTo(x, y, x + w, y, rr);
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

let cachedBodyPath: Path2D | null = null;
let cachedSquarePath: Path2D | null = null;

function drawSarauWordmark(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  height: number,
  inkColor: string,
  accentColor: string,
  align: "left" | "center" | "right" = "left",
) {
  const width = height * WORDMARK_RATIO;
  let drawX = x;
  if (align === "center") drawX = x - width / 2;
  else if (align === "right") drawX = x - width;

  if (!cachedBodyPath && typeof Path2D !== "undefined") {
    cachedBodyPath = new Path2D(WORDMARK_BODY);
    cachedSquarePath = new Path2D(WORDMARK_SQUARE);
  }

  ctx.save();
  ctx.translate(drawX, y);
  const scale = height / 64.0;
  ctx.scale(scale, scale);
  if (cachedBodyPath && cachedSquarePath) {
    ctx.fillStyle = inkColor;
    ctx.fill(cachedBodyPath, "nonzero");
    ctx.fillStyle = accentColor;
    ctx.fill(cachedSquarePath);
  } else {
    ctx.fillStyle = inkColor;
    ctx.font = `700 58px ${FONT_DISPLAY}`;
    ctx.textBaseline = "alphabetic";
    ctx.fillText("sarau", 0, 52);
    ctx.fillStyle = accentColor;
    ctx.fillRect(160, 38, 14, 14);
  }
  ctx.restore();
}

function drawCoverWithShadow(
  ctx: CanvasRenderingContext2D,
  img: HTMLImageElement | null,
  x: number,
  y: number,
  size: number,
  radius: number,
  palette: StoryPalette,
  shadowAlpha = 0.55,
  shadowBlur = 42,
  shadowOffsetY = 22,
  borderColor = "rgba(255,255,255,0.16)",
) {
  ctx.save();
  ctx.shadowColor = `rgba(0,0,0,${shadowAlpha})`;
  ctx.shadowBlur = shadowBlur;
  ctx.shadowOffsetY = shadowOffsetY;
  drawRoundedRect(ctx, x, y, size, size, radius);
  ctx.fillStyle = "#1c1a1d";
  ctx.fill();
  ctx.restore();

  ctx.save();
  drawRoundedRect(ctx, x, y, size, size, radius);
  ctx.clip();
  if (img) {
    const iw = img.naturalWidth || size;
    const ih = img.naturalHeight || size;
    const side = Math.min(iw, ih);
    const sx = (iw - side) / 2;
    const sy = (ih - side) / 2;
    ctx.drawImage(img, sx, sy, side, side, x, y, size, size);
  } else {
    const grad = ctx.createLinearGradient(x, y, x + size, y + size);
    grad.addColorStop(0, rgbStr(palette.accent, 0.55));
    grad.addColorStop(1, rgbStr(palette.swatches[1] ?? FALLBACK_SWATCHES[1], 0.9));
    ctx.fillStyle = grad;
    ctx.fillRect(x, y, size, size);
  }
  ctx.restore();

  if (borderColor) {
    drawRoundedRect(ctx, x, y, size, size, radius);
    ctx.strokeStyle = borderColor;
    ctx.lineWidth = 2;
    ctx.stroke();
  }
}

function drawRadialGlow(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  radius: number,
  color: RgbColor,
  peakAlpha: number,
) {
  const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, radius);
  g.addColorStop(0, rgbStr(color, peakAlpha));
  g.addColorStop(0.55, rgbStr(color, peakAlpha * 0.25));
  g.addColorStop(1, rgbStr(color, 0));
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
}

let grainCanvasCache: HTMLCanvasElement | null = null;
function applySubtleGrain(ctx: CanvasRenderingContext2D, alpha = 0.04) {
  if (!grainCanvasCache) {
    const g = document.createElement("canvas");
    g.width = 180;
    g.height = 320;
    const gctx = g.getContext("2d");
    if (!gctx) return;
    const img = gctx.createImageData(g.width, g.height);
    let seed = 1337;
    const nextRand = () => {
      seed = (seed * 1664525 + 1013904223) >>> 0;
      return seed / 0xffffffff;
    };
    for (let i = 0; i < img.data.length; i += 4) {
      const v = Math.floor(110 + nextRand() * 36);
      img.data[i] = v;
      img.data[i + 1] = v;
      img.data[i + 2] = v;
      img.data[i + 3] = 255;
    }
    gctx.putImageData(img, 0, 0);
    grainCanvasCache = g;
  }
  ctx.save();
  ctx.globalAlpha = alpha;
  ctx.globalCompositeOperation = "soft-light";
  ctx.drawImage(grainCanvasCache, 0, 0, STORY_WIDTH, STORY_HEIGHT);
  ctx.restore();
}

function normalizedHours(stats: ListeningStats): number[] {
  const arr = new Array<number>(24).fill(0);
  for (const b of stats.by_hour) {
    if (b.hour >= 0 && b.hour < 24) {
      arr[b.hour] = Math.max(0, b.plays);
    }
  }
  return arr;
}

function drawHourHistogram(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  x: number,
  y: number,
  w: number,
  h: number,
  accentSafe: RgbColor,
  inactiveColor: string,
  labelColor: string,
  showLabels = true,
) {
  const hours = normalizedHours(stats);
  const maxVal = Math.max(1, ...hours);
  const labelH = showLabels ? 24 : 0;
  const chartH = Math.max(20, h - labelH);
  const gap = Math.max(4, Math.floor(w * 0.008));
  const barW = (w - gap * 23) / 24;

  for (let i = 0; i < 24; i += 1) {
    const val = hours[i];
    const frac = val > 0 ? Math.max(0.10, val / maxVal) : 0.06;
    const bh = Math.max(4, Math.round(chartH * frac));
    const bx = x + i * (barW + gap);
    const by = y + chartH - bh;
    const isPeak = stats.peak_hour === i && val > 0;
    ctx.fillStyle = isPeak
      ? rgbStr(accentSafe, 1)
      : val > 0
        ? rgbStr(accentSafe, 0.45)
        : inactiveColor;
    drawRoundedRect(ctx, bx, by, barW, bh, Math.min(5, barW / 2));
    ctx.fill();
  }

  if (showLabels) {
    ctx.textBaseline = "top";
    ctx.font = `500 16px ${FONT_MONO}`;
    ctx.fillStyle = labelColor;
    ctx.textAlign = "left";
    ctx.fillText("00h", x, y + chartH + 6);
    ctx.textAlign = "center";
    ctx.fillText("12h", x + w / 2, y + chartH + 6);
    ctx.textAlign = "right";
    ctx.fillText("23h", x + w, y + chartH + 6);
  }
}

function drawGenresRow(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  x: number,
  y: number,
  maxWidth: number,
  pillBg: string,
  pillBorder: string,
  textColor: string,
  accentSafe: RgbColor,
  maxItems = 4,
  center = false,
) {
  const genres = stats.top_genres.slice(0, maxItems);
  if (genres.length === 0) return;

  ctx.font = `600 18px ${FONT_MONO}`;
  const pills = genres.map((g, i) => {
    const label = g.genre.toUpperCase();
    const tw = ctx.measureText(label).width;
    return { label, w: Math.min(tw + 34, maxWidth * 0.46), isTop: i === 0 };
  });

  const gap = 12;
  let totalW = 0;
  const fitting: typeof pills = [];
  for (const p of pills) {
    const extra = fitting.length > 0 ? gap : 0;
    if (totalW + extra + p.w <= maxWidth) {
      fitting.push(p);
      totalW += extra + p.w;
    }
  }
  if (fitting.length === 0) return;

  let curX = center ? x + (maxWidth - totalW) / 2 : x;
  const pillH = 38;
  for (const p of fitting) {
    drawRoundedRect(ctx, curX, y, p.w, pillH, pillH / 2);
    ctx.fillStyle = p.isTop ? rgbStr(accentSafe, 0.20) : pillBg;
    ctx.fill();
    ctx.strokeStyle = p.isTop ? rgbStr(accentSafe, 0.55) : pillBorder;
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillStyle = p.isTop ? rgbStr(accentSafe) : textColor;
    ctx.fillText(truncateText(ctx, p.label, p.w - 20), curX + p.w / 2, y + pillH / 2 + 0.5);
    curX += p.w + gap;
  }
}

function drawRankingBlock(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  covers: Array<HTMLImageElement | null>,
  palette: StoryPalette,
  focus: WrappedFocus,
  x: number,
  y: number,
  w: number,
  maxH: number,
  ink: string,
  muted: string,
  subtle: string,
  accentSafe: RgbColor,
  isLight: boolean,
  stacked = false,
) {
  const drawAlbumList = (
    lx: number,
    ly: number,
    lw: number,
    lh: number,
    withThumbs: boolean,
    heading = "TOP 5 ÁLBUNS",
  ) => {
    ctx.textAlign = "left";
    ctx.textBaseline = "top";
    ctx.fillStyle = rgbStr(accentSafe);
    ctx.font = `700 19px ${FONT_MONO}`;
    ctx.fillText(heading, lx, ly);

    const items = stats.top_albums.slice(0, 5);
    if (items.length === 0) {
      ctx.fillStyle = subtle;
      ctx.font = `500 22px ${FONT_BODY}`;
      ctx.fillText("Sem álbuns registrados.", lx, ly + 44);
      return;
    }

    const rowGap = Math.min(withThumbs ? 88 : 74, Math.max(52, (lh - 42) / items.length));
    const startY = ly + 38;
    const thumbSize = withThumbs ? Math.min(62, rowGap - 14) : 0;

    items.forEach((alb, i) => {
      const ry = startY + i * rowGap;
      const midY = ry + (withThumbs ? thumbSize / 2 : 24);
      ctx.textAlign = "left";
      ctx.textBaseline = "middle";
      ctx.fillStyle = i === 0 ? rgbStr(accentSafe) : subtle;
      ctx.font = `700 24px ${FONT_MONO}`;
      ctx.fillText(String(i + 1), lx, midY);

      let textX = lx + 34;
      if (withThumbs) {
        drawCoverWithShadow(
          ctx,
          covers[i] ?? null,
          textX,
          ry,
          thumbSize,
          10,
          palette,
          isLight ? 0.14 : 0.35,
          10,
          4,
          isLight ? "rgba(20,18,19,0.10)" : "rgba(255,255,255,0.12)",
        );
        textX += thumbSize + 18;
      }

      const textW = Math.max(80, lx + lw - textX);
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = ink;
      ctx.font = `600 ${withThumbs ? 26 : 23}px ${FONT_BODY}`;
      ctx.fillText(truncateText(ctx, alb.album, textW), textX, ry + (withThumbs ? 4 : 2));

      ctx.fillStyle = muted;
      ctx.font = `400 ${withThumbs ? 20 : 18}px ${FONT_BODY}`;
      ctx.fillText(
        truncateText(ctx, `${alb.artist} · ${alb.plays} plays`, textW),
        textX,
        ry + (withThumbs ? 36 : 30),
      );
    });
  };

  const drawArtistList = (
    lx: number,
    ly: number,
    lw: number,
    lh: number,
    withBars: boolean,
    heading = "TOP 5 ARTISTAS",
  ) => {
    ctx.textAlign = "left";
    ctx.textBaseline = "top";
    ctx.fillStyle = rgbStr(accentSafe);
    ctx.font = `700 19px ${FONT_MONO}`;
    ctx.fillText(heading, lx, ly);

    const items = stats.top_artists.slice(0, 5);
    if (items.length === 0) {
      ctx.fillStyle = subtle;
      ctx.font = `500 22px ${FONT_BODY}`;
      ctx.fillText("Sem artistas registrados.", lx, ly + 44);
      return;
    }

    const maxPlays = Math.max(1, ...items.map((a) => a.plays));
    const rowGap = Math.min(withBars ? 88 : 74, Math.max(52, (lh - 42) / items.length));
    const startY = ly + 38;

    items.forEach((art, i) => {
      const ry = startY + i * rowGap;
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = i === 0 ? rgbStr(accentSafe) : subtle;
      ctx.font = `700 24px ${FONT_MONO}`;
      ctx.fillText(String(i + 1), lx, ry + (withBars ? 4 : 4));

      const textX = lx + 34;
      const textW = Math.max(80, lw - 34);

      if (withBars) {
        ctx.fillStyle = ink;
        ctx.font = `600 26px ${FONT_BODY}`;
        ctx.fillText(truncateText(ctx, art.artist, textW - 150), textX, ry);

        ctx.textAlign = "right";
        ctx.fillStyle = muted;
        ctx.font = `500 18px ${FONT_MONO}`;
        ctx.fillText(
          `${art.plays} plays · ${formatWrappedHoursMinutes(art.listened_ms)}`,
          lx + lw,
          ry + 5,
        );

        const barY = ry + 40;
        const barH = 10;
        drawRoundedRect(ctx, textX, barY, textW, barH, 5);
        ctx.fillStyle = isLight ? "rgba(21,19,20,0.08)" : "rgba(255,255,255,0.10)";
        ctx.fill();

        const fillW = Math.max(12, Math.round(textW * (art.plays / maxPlays)));
        drawRoundedRect(ctx, textX, barY, fillW, barH, 5);
        ctx.fillStyle = i === 0 ? rgbStr(accentSafe, 1) : rgbStr(accentSafe, 0.55);
        ctx.fill();
      } else {
        ctx.fillStyle = ink;
        ctx.font = `600 23px ${FONT_BODY}`;
        ctx.fillText(truncateText(ctx, art.artist, textW), textX, ry + 2);

        ctx.fillStyle = muted;
        ctx.font = `400 18px ${FONT_BODY}`;
        ctx.fillText(
          `${art.plays} plays · ${formatWrappedHoursMinutes(art.listened_ms)}`,
          textX,
          ry + 30,
        );
      }
    });
  };

  if (focus === "albums") {
    drawAlbumList(x, y, w, maxH, true);
    return;
  }
  if (focus === "artists") {
    drawArtistList(x, y, w, maxH, true);
    return;
  }
  if (stacked) {
    const halfH = Math.floor((maxH - 28) / 2);
    drawAlbumList(x, y, w, halfH, false);
    ctx.strokeStyle = isLight ? "rgba(21,19,20,0.12)" : "rgba(255,255,255,0.12)";
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(x, y + halfH + 10);
    ctx.lineTo(x + w, y + halfH + 10);
    ctx.stroke();
    drawArtistList(x, y + halfH + 28, w, halfH, false);
    return;
  }

  const colGap = 44;
  const colW = (w - colGap) / 2;
  drawAlbumList(x, y, colW, maxH, false);
  drawArtistList(x + colW + colGap, y, colW, maxH, false);
}

// ============================================================================
// 1. VINIL & LUZ
// ============================================================================
function renderVinylWrapped(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  periodLabel: string,
  covers: Array<HTMLImageElement | null>,
  palette: StoryPalette,
  opts: WrappedCardOptions,
) {
  const isLight = opts.theme === "light";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;
  const bg = isLight ? "#f4efe6" : "#0e0c0d";
  const ink = isLight ? "#151314" : "#fcf8f2";
  const muted = isLight ? "rgba(21,19,20,0.62)" : "rgba(242,236,228,0.72)";
  const subtle = isLight ? "rgba(21,19,20,0.45)" : "rgba(242,236,228,0.48)";
  const line = isLight ? "rgba(21,19,20,0.14)" : "rgba(255,255,255,0.14)";

  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  drawRadialGlow(ctx, 480, 460, 760, palette.accent, isLight ? 0.22 : 0.44);
  drawRadialGlow(ctx, 220, 1520, 620, palette.swatches[1] ?? palette.accent, isLight ? 0.12 : 0.22);

  // Header
  ctx.textBaseline = "top";
  ctx.textAlign = "left";
  ctx.fillStyle = rgbStr(accentSafe);
  ctx.font = `700 22px ${FONT_MONO}`;
  ctx.fillText("SARAU WRAPPED", 80, 185);
  ctx.textAlign = "right";
  ctx.fillStyle = subtle;
  ctx.font = `600 21px ${FONT_MONO}`;
  ctx.fillText(periodLabel.toUpperCase(), STORY_WIDTH - 80, 185);

  // #1 Album sleeve + grooved vinyl peeking right
  const sleeveSize = 440;
  const sleeveX = 180;
  const sleeveY = 250;
  const discR = 212;
  const discCx = sleeveX + sleeveSize - 16;
  const discCy = sleeveY + sleeveSize / 2;

  ctx.save();
  ctx.shadowColor = isLight ? "rgba(0,0,0,0.26)" : "rgba(0,0,0,0.62)";
  ctx.shadowBlur = 38;
  ctx.shadowOffsetY = 20;
  ctx.beginPath();
  ctx.arc(discCx, discCy, discR, 0, Math.PI * 2);
  ctx.fillStyle = "#121113";
  ctx.fill();
  ctx.restore();

  ctx.save();
  ctx.beginPath();
  ctx.arc(discCx, discCy, discR, 0, Math.PI * 2);
  ctx.strokeStyle = "rgba(80,76,74,0.85)";
  ctx.lineWidth = 2;
  ctx.stroke();

  for (let r = 88; r < discR - 10; r += 9) {
    ctx.beginPath();
    ctx.arc(discCx, discCy, r, 0, Math.PI * 2);
    ctx.strokeStyle = Math.floor(r / 9) % 2 === 0 ? "rgba(255,248,240,0.13)" : "rgba(255,248,240,0.05)";
    ctx.lineWidth = 1;
    ctx.stroke();
  }
  ctx.beginPath();
  ctx.arc(discCx, discCy, discR - 16, -Math.PI * 0.36, -Math.PI * 0.08);
  ctx.strokeStyle = "rgba(255,250,244,0.20)";
  ctx.lineWidth = 14;
  ctx.stroke();

  ctx.beginPath();
  ctx.arc(discCx, discCy, 74, 0, Math.PI * 2);
  ctx.fillStyle = rgbStr(palette.accent);
  ctx.fill();
  ctx.beginPath();
  ctx.arc(discCx, discCy, 62, 0, Math.PI * 2);
  ctx.strokeStyle = "rgba(255,255,255,0.34)";
  ctx.lineWidth = 1.5;
  ctx.stroke();
  ctx.beginPath();
  ctx.arc(discCx, discCy, 15, 0, Math.PI * 2);
  ctx.fillStyle = bg;
  ctx.fill();
  ctx.restore();

  drawCoverWithShadow(
    ctx,
    covers[0] ?? null,
    sleeveX,
    sleeveY,
    sleeveSize,
    20,
    palette,
    isLight ? 0.28 : 0.62,
    40,
    24,
    isLight ? "rgba(20,18,19,0.10)" : "rgba(255,255,255,0.18)",
  );

  // Hero caption
  const topAlbum = stats.top_albums[0] ?? null;
  ctx.textAlign = "center";
  ctx.textBaseline = "top";
  if (topAlbum) {
    ctx.fillStyle = rgbStr(accentSafe);
    ctx.font = `700 19px ${FONT_MONO}`;
    ctx.fillText(`#1 ÁLBUM · ${topAlbum.plays} PLAYS`, STORY_WIDTH / 2, 720);

    ctx.fillStyle = ink;
    ctx.font = `700 44px ${FONT_DISPLAY}`;
    ctx.fillText(truncateText(ctx, topAlbum.album, STORY_WIDTH - 160), STORY_WIDTH / 2, 752);

    ctx.fillStyle = muted;
    ctx.font = `500 28px ${FONT_BODY}`;
    ctx.fillText(truncateText(ctx, topAlbum.artist, STORY_WIDTH - 160), STORY_WIDTH / 2, 808);
  } else {
    ctx.fillStyle = ink;
    ctx.font = `700 42px ${FONT_DISPLAY}`;
    ctx.fillText("Meu resumo no Sarau", STORY_WIDTH / 2, 756);
  }

  // 4 KPI pills
  const kpis: Array<[string, string]> = [
    ["TEMPO", formatWrappedHoursMinutes(stats.total_listened_ms)],
    ["PLAYS", String(stats.total_plays)],
    ["ÁLBUNS", String(stats.unique_albums)],
    ["PICO", stats.peak_hour !== null ? `${String(stats.peak_hour).padStart(2, "0")}h` : "—"],
  ];
  const gap = 18;
  const pillW = (STORY_WIDTH - 160 - gap * 3) / 4;
  const pillY = 868;
  const pillH = 108;
  kpis.forEach(([label, value], i) => {
    const px = 80 + i * (pillW + gap);
    drawRoundedRect(ctx, px, pillY, pillW, pillH, 20);
    ctx.fillStyle = isLight ? "rgba(21,19,20,0.05)" : "rgba(255,255,255,0.06)";
    ctx.fill();
    ctx.strokeStyle = line;
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    ctx.fillStyle = subtle;
    ctx.font = `600 17px ${FONT_MONO}`;
    ctx.fillText(label, px + pillW / 2, pillY + 20);

    ctx.fillStyle = ink;
    ctx.font = `700 30px ${FONT_DISPLAY}`;
    ctx.fillText(truncateText(ctx, value, pillW - 14), px + pillW / 2, pillY + 52);
  });

  // Ranking zone
  const hasFooterExtras = opts.showHourChart || (opts.showGenres && stats.top_genres.length > 0);
  const rankMaxH = hasFooterExtras ? 442 : 580;
  drawRankingBlock(
    ctx,
    stats,
    covers,
    palette,
    opts.focus,
    80,
    1018,
    STORY_WIDTH - 160,
    rankMaxH,
    ink,
    muted,
    subtle,
    accentSafe,
    isLight,
    false,
  );

  // Extras (24h chart + genres)
  if (hasFooterExtras) {
    ctx.strokeStyle = line;
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(80, 1468);
    ctx.lineTo(STORY_WIDTH - 80, 1468);
    ctx.stroke();

    if (opts.showHourChart && opts.showGenres && stats.top_genres.length > 0) {
      drawHourHistogram(
        ctx,
        stats,
        80,
        1490,
        STORY_WIDTH - 160,
        104,
        accentSafe,
        isLight ? "rgba(21,19,20,0.09)" : "rgba(255,255,255,0.10)",
        subtle,
        true,
      );
      drawGenresRow(
        ctx,
        stats,
        80,
        1610,
        STORY_WIDTH - 160,
        isLight ? "rgba(21,19,20,0.05)" : "rgba(255,255,255,0.07)",
        line,
        muted,
        accentSafe,
        4,
        true,
      );
    } else if (opts.showHourChart) {
      drawHourHistogram(
        ctx,
        stats,
        80,
        1502,
        STORY_WIDTH - 160,
        126,
        accentSafe,
        isLight ? "rgba(21,19,20,0.09)" : "rgba(255,255,255,0.10)",
        subtle,
        true,
      );
    } else {
      drawGenresRow(
        ctx,
        stats,
        80,
        1540,
        STORY_WIDTH - 160,
        isLight ? "rgba(21,19,20,0.05)" : "rgba(255,255,255,0.07)",
        line,
        muted,
        accentSafe,
        4,
        true,
      );
    }
  }

  drawSarauWordmark(ctx, STORY_WIDTH / 2, 1715, 42, ink, rgbStr(accentSafe), "center");
  applySubtleGrain(ctx, isLight ? 0.03 : 0.045);
}

// ============================================================================
// 2. POSTER EDITORIAL SUÍÇO (default Light, supports Dark!)
// ============================================================================
function renderPosterWrapped(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  periodLabel: string,
  covers: Array<HTMLImageElement | null>,
  palette: StoryPalette,
  opts: WrappedCardOptions,
) {
  const isLight = opts.theme === "light";
  const paper = isLight ? "#f3eee5" : "#111012";
  const ink = isLight ? "#141213" : "#f5f1ea";
  const muted = isLight ? "#605952" : "rgba(245,241,234,0.62)";
  const subtle = isLight ? "rgba(20,18,19,0.48)" : "rgba(245,241,234,0.46)";
  const line = isLight ? "rgba(20,18,19,0.18)" : "rgba(245,241,234,0.20)";
  const border = isLight ? "rgba(20,18,19,0.24)" : "rgba(245,241,234,0.24)";
  const strongLine = isLight ? "rgba(20,18,19,0.75)" : "rgba(245,241,234,0.72)";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;

  ctx.fillStyle = paper;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  const mx = 68;
  const myTop = 170;
  const myBot = 1750;
  const innerX = mx + 34;
  const innerW = STORY_WIDTH - innerX * 2;

  ctx.strokeStyle = border;
  ctx.lineWidth = 2;
  ctx.strokeRect(mx, myTop, STORY_WIDTH - mx * 2, myBot - myTop);

  // Header
  ctx.textBaseline = "top";
  ctx.textAlign = "left";
  ctx.fillStyle = muted;
  ctx.font = `600 19px ${FONT_MONO}`;
  ctx.fillText("SARAU WRAPPED · EDIÇÃO", innerX, myTop + 24);
  ctx.textAlign = "right";
  ctx.fillStyle = ink;
  ctx.fillText(periodLabel.toUpperCase(), STORY_WIDTH - innerX, myTop + 24);

  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(mx, 236);
  ctx.lineTo(STORY_WIDTH - mx, 236);
  ctx.stroke();

  // Asymmetric hero
  const covSize = 400;
  drawCoverWithShadow(
    ctx,
    covers[0] ?? null,
    innerX,
    266,
    covSize,
    4,
    palette,
    isLight ? 0.14 : 0.45,
    22,
    10,
    isLight ? "rgba(20,18,19,0.14)" : "rgba(255,255,255,0.14)",
  );

  const rx = innerX + covSize + 36;
  const rw = innerW - covSize - 36;
  ctx.textAlign = "left";
  ctx.textBaseline = "top";
  ctx.fillStyle = muted;
  ctx.font = `600 18px ${FONT_MONO}`;
  ctx.fillText("TEMPO TOTAL", rx, 270);

  ctx.fillStyle = ink;
  ctx.font = `700 62px ${FONT_DISPLAY}`;
  ctx.fillText(truncateText(ctx, formatWrappedHoursMinutes(stats.total_listened_ms), rw), rx, 298);

  const statsGrid: Array<[string, string]> = [
    ["PLAYS", String(stats.total_plays)],
    ["ÁLBUNS", String(stats.unique_albums)],
    ["ARTISTAS", String(stats.unique_artists)],
    ["PICO", stats.peak_hour !== null ? `${String(stats.peak_hour).padStart(2, "0")}h` : "—"],
  ];
  const cellW = rw / 2;
  statsGrid.forEach(([k, v], i) => {
    const col = i % 2;
    const row = Math.floor(i / 2);
    const gx = rx + col * cellW;
    const gy = 398 + row * 72;
    ctx.fillStyle = subtle;
    ctx.font = `600 16px ${FONT_MONO}`;
    ctx.fillText(k, gx, gy);
    ctx.fillStyle = ink;
    ctx.font = `700 32px ${FONT_DISPLAY}`;
    ctx.fillText(truncateText(ctx, v, cellW - 10), gx, gy + 22);
  });

  const topAlbum = stats.top_albums[0] ?? null;
  if (topAlbum) {
    ctx.fillStyle = rgbStr(accentSafe);
    ctx.font = `700 16px ${FONT_MONO}`;
    ctx.fillText("#1 MAIS OUVIDO", rx, 558);
    ctx.fillStyle = ink;
    ctx.font = `600 22px ${FONT_BODY}`;
    ctx.fillText(truncateText(ctx, `${topAlbum.album} — ${topAlbum.artist}`, rw), rx, 582);
  }

  // Palette swatches
  palette.swatches.forEach((sw, i) => {
    const sx = rx + i * 42;
    ctx.fillStyle = rgbStr(sw);
    ctx.fillRect(sx, 632, 32, 26);
    if (isLight && luminance(sw) > 225) {
      ctx.strokeStyle = "rgba(20,18,19,0.22)";
      ctx.lineWidth = 1;
      ctx.strokeRect(sx, 632, 32, 26);
    }
  });

  // Strong 3px rule
  ctx.strokeStyle = strongLine;
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.moveTo(innerX, 696);
  ctx.lineTo(STORY_WIDTH - innerX, 696);
  ctx.stroke();

  // Ranking zone
  const hasExtras = opts.showHourChart || (opts.showGenres && stats.top_genres.length > 0);
  drawRankingBlock(
    ctx,
    stats,
    covers,
    palette,
    opts.focus,
    innerX,
    724,
    innerW,
    hasExtras ? 510 : 880,
    ink,
    muted,
    subtle,
    accentSafe,
    isLight,
    false,
  );

  // Genres + 24h histogram
  if (hasExtras) {
    ctx.strokeStyle = line;
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(innerX, 1264);
    ctx.lineTo(STORY_WIDTH - innerX, 1264);
    ctx.stroke();

    let curY = 1292;
    if (opts.showGenres && stats.top_genres.length > 0) {
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = muted;
      ctx.font = `600 17px ${FONT_MONO}`;
      ctx.fillText("GÊNEROS DOMINANTES", innerX, curY);
      drawGenresRow(
        ctx,
        stats,
        innerX,
        curY + 30,
        innerW,
        isLight ? "rgba(20,18,19,0.06)" : "rgba(245,241,234,0.08)",
        line,
        ink,
        accentSafe,
        4,
        false,
      );
      curY += 100;
    }

    if (opts.showHourChart) {
      ctx.textAlign = "left";
      ctx.textBaseline = "top";
      ctx.fillStyle = muted;
      ctx.font = `600 17px ${FONT_MONO}`;
      ctx.fillText("RITMO DE ESCUTA (24H)", innerX, curY);
      drawHourHistogram(
        ctx,
        stats,
        innerX,
        curY + 32,
        innerW,
        Math.max(120, 1624 - (curY + 32)),
        accentSafe,
        isLight ? "rgba(20,18,19,0.10)" : "rgba(245,241,234,0.12)",
        subtle,
        true,
      );
    }
  }

  // Footer
  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(mx, 1666);
  ctx.lineTo(STORY_WIDTH - mx, 1666);
  ctx.stroke();

  drawSarauWordmark(ctx, innerX, 1690, 36, ink, rgbStr(accentSafe), "left");
  ctx.textAlign = "right";
  ctx.textBaseline = "middle";
  ctx.fillStyle = muted;
  ctx.font = `500 18px ${FONT_MONO}`;
  ctx.fillText("SELF-HOSTED · LOSSLESS", STORY_WIDTH - innerX, 1708);

  applySubtleGrain(ctx, isLight ? 0.04 : 0.045);
}

// ============================================================================
// 3. VIDRO ATMOSFÉRICO
// ============================================================================
function renderGlassWrapped(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  periodLabel: string,
  covers: Array<HTMLImageElement | null>,
  palette: StoryPalette,
  opts: WrappedCardOptions,
) {
  const isLight = opts.theme === "light";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;
  const ink = isLight ? "#151314" : "#fcf9f4";
  const muted = isLight ? "rgba(21,19,20,0.70)" : "rgba(245,238,230,0.80)";
  const subtle = isLight ? "rgba(21,19,20,0.52)" : "rgba(245,238,230,0.56)";
  const line = isLight ? "rgba(21,19,20,0.14)" : "rgba(255,255,255,0.20)";

  const heroCover = covers[0] ?? null;

  // Blurred full-bleed backdrop
  ctx.save();
  if (heroCover) {
    ctx.filter = "blur(68px) saturate(1.38)";
    const scale = Math.max(STORY_WIDTH / heroCover.naturalWidth, STORY_HEIGHT / heroCover.naturalHeight) * 1.15;
    const dw = heroCover.naturalWidth * scale;
    const dh = heroCover.naturalHeight * scale;
    ctx.drawImage(heroCover, (STORY_WIDTH - dw) / 2, (STORY_HEIGHT - dh) / 2, dw, dh);
    ctx.filter = "none";
  } else {
    const bgGrad = ctx.createLinearGradient(0, 0, STORY_WIDTH, STORY_HEIGHT);
    bgGrad.addColorStop(0, rgbStr(palette.accent, 0.72));
    bgGrad.addColorStop(1, rgbStr(palette.swatches[1] ?? FALLBACK_SWATCHES[1], 0.92));
    ctx.fillStyle = bgGrad;
    ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
  }
  ctx.restore();
  ctx.filter = "none";

  // Tint veil & vignette
  ctx.fillStyle = isLight ? "rgba(246,241,234,0.44)" : "rgba(10,8,10,0.46)";
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  const vig = ctx.createRadialGradient(
    STORY_WIDTH / 2,
    STORY_HEIGHT * 0.48,
    180,
    STORY_WIDTH / 2,
    STORY_HEIGHT * 0.48,
    1120,
  );
  vig.addColorStop(0, isLight ? "rgba(255,252,248,0.10)" : "rgba(0,0,0,0)");
  vig.addColorStop(1, isLight ? "rgba(220,210,198,0.52)" : "rgba(8,7,9,0.58)");
  ctx.fillStyle = vig;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  // Frosted glass card
  const cardX = 76;
  const cardY = 188;
  const cardW = STORY_WIDTH - 152;
  const cardH = 1470;
  const padX = cardX + 46;
  const contentW = cardW - 92;

  ctx.save();
  ctx.shadowColor = isLight ? "rgba(20,18,19,0.18)" : "rgba(0,0,0,0.55)";
  ctx.shadowBlur = 54;
  ctx.shadowOffsetY = 28;
  drawRoundedRect(ctx, cardX, cardY, cardW, cardH, 48);
  ctx.fillStyle = isLight ? "rgba(250,246,240,0.66)" : "rgba(18,15,16,0.56)";
  ctx.fill();
  ctx.restore();

  drawRoundedRect(ctx, cardX, cardY, cardW, cardH, 48);
  ctx.strokeStyle = isLight ? "rgba(20,18,19,0.16)" : "rgba(255,255,255,0.28)";
  ctx.lineWidth = 2;
  ctx.stroke();

  // Centered header
  ctx.textAlign = "center";
  ctx.textBaseline = "top";
  ctx.fillStyle = rgbStr(accentSafe);
  ctx.font = `700 20px ${FONT_MONO}`;
  ctx.fillText(`SARAU WRAPPED  ·  ${periodLabel.toUpperCase()}`, STORY_WIDTH / 2, 232);

  // 3-cover overlapping podium
  const count = Math.min(3, stats.top_albums.length);
  const podiumCenterY = 450;
  if (count >= 3) {
    drawCoverWithShadow(ctx, covers[1] ?? null, STORY_WIDTH / 2 - 330, podiumCenterY - 110, 240, 24, palette, isLight ? 0.22 : 0.45, 24, 14, line);
    drawCoverWithShadow(ctx, covers[2] ?? null, STORY_WIDTH / 2 + 90, podiumCenterY - 110, 240, 24, palette, isLight ? 0.22 : 0.45, 24, 14, line);
    drawCoverWithShadow(ctx, covers[0] ?? null, STORY_WIDTH / 2 - 160, podiumCenterY - 160, 320, 28, palette, isLight ? 0.28 : 0.56, 36, 20, line);
  } else if (count === 2) {
    drawCoverWithShadow(ctx, covers[1] ?? null, STORY_WIDTH / 2 - 20, podiumCenterY - 125, 260, 24, palette, isLight ? 0.22 : 0.45, 24, 14, line);
    drawCoverWithShadow(ctx, covers[0] ?? null, STORY_WIDTH / 2 - 250, podiumCenterY - 155, 310, 28, palette, isLight ? 0.28 : 0.56, 36, 20, line);
  } else {
    drawCoverWithShadow(ctx, covers[0] ?? null, STORY_WIDTH / 2 - 160, podiumCenterY - 160, 320, 28, palette, isLight ? 0.28 : 0.56, 36, 20, line);
  }

  // #1 caption
  const topAlbum = stats.top_albums[0] ?? null;
  ctx.textAlign = "center";
  ctx.textBaseline = "top";
  if (topAlbum) {
    ctx.fillStyle = ink;
    ctx.font = `700 38px ${FONT_DISPLAY}`;
    ctx.fillText(truncateText(ctx, topAlbum.album, contentW), STORY_WIDTH / 2, 650);
    ctx.fillStyle = muted;
    ctx.font = `500 25px ${FONT_BODY}`;
    ctx.fillText(truncateText(ctx, `${topAlbum.artist} · ${topAlbum.plays} plays`, contentW), STORY_WIDTH / 2, 698);
  }

  // 4 translucent KPI pills
  const kpis: Array<[string, string]> = [
    ["TEMPO", formatWrappedHoursMinutes(stats.total_listened_ms)],
    ["PLAYS", String(stats.total_plays)],
    ["ÁLBUNS", String(stats.unique_albums)],
    ["PICO", stats.peak_hour !== null ? `${String(stats.peak_hour).padStart(2, "0")}h` : "—"],
  ];
  const gap = 14;
  const pillW = (contentW - gap * 3) / 4;
  const pillY = 758;
  const pillH = 94;
  kpis.forEach(([label, value], i) => {
    const px = padX + i * (pillW + gap);
    drawRoundedRect(ctx, px, pillY, pillW, pillH, 20);
    ctx.fillStyle = isLight ? "rgba(21,19,20,0.06)" : "rgba(255,255,255,0.09)";
    ctx.fill();
    ctx.strokeStyle = line;
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    ctx.fillStyle = subtle;
    ctx.font = `600 15px ${FONT_MONO}`;
    ctx.fillText(label, px + pillW / 2, pillY + 18);

    ctx.fillStyle = ink;
    ctx.font = `700 28px ${FONT_DISPLAY}`;
    ctx.fillText(truncateText(ctx, value, pillW - 12), px + pillW / 2, pillY + 46);
  });

  // Ranking zone
  const hasExtras = opts.showHourChart || (opts.showGenres && stats.top_genres.length > 0);
  drawRankingBlock(
    ctx,
    stats,
    covers,
    palette,
    opts.focus,
    padX,
    888,
    contentW,
    hasExtras ? 482 : 700,
    ink,
    muted,
    subtle,
    accentSafe,
    isLight,
    false,
  );

  // Real 24h waveform bars + genres
  if (hasExtras) {
    ctx.strokeStyle = line;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.moveTo(padX, 1392);
    ctx.lineTo(padX + contentW, 1392);
    ctx.stroke();

    if (opts.showHourChart) {
      drawHourHistogram(
        ctx,
        stats,
        padX,
        1420,
        contentW,
        106,
        accentSafe,
        isLight ? "rgba(21,19,20,0.12)" : "rgba(255,255,255,0.18)",
        subtle,
        true,
      );
    }
    if (opts.showGenres && stats.top_genres.length > 0) {
      drawGenresRow(
        ctx,
        stats,
        padX,
        opts.showHourChart ? 1554 : 1492,
        contentW,
        isLight ? "rgba(21,19,20,0.06)" : "rgba(255,255,255,0.10)",
        line,
        ink,
        accentSafe,
        4,
        true,
      );
    }
  }

  drawSarauWordmark(ctx, STORY_WIDTH / 2, 1712, 42, ink, rgbStr(accentSafe), "center");
  applySubtleGrain(ctx, isLight ? 0.03 : 0.045);
}

// ============================================================================
// 4. ENCARTE OBI
// ============================================================================
function renderObiWrapped(
  ctx: CanvasRenderingContext2D,
  stats: ListeningStats,
  periodLabel: string,
  covers: Array<HTMLImageElement | null>,
  palette: StoryPalette,
  opts: WrappedCardOptions,
) {
  const isLight = opts.theme === "light";
  const accentSafe = isLight ? darkenForLight(palette.accent, 134) : palette.accent;
  const bg = isLight ? "#f4efe6" : "#0c0b0c";
  const ink = isLight ? "#151314" : "#fcf8f2";
  const muted = isLight ? "rgba(21,19,20,0.66)" : "rgba(242,236,228,0.78)";
  const subtle = isLight ? "rgba(21,19,20,0.44)" : "rgba(240,236,228,0.44)";
  const line = isLight ? "rgba(21,19,20,0.14)" : "rgba(255,255,255,0.16)";

  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, STORY_WIDTH, STORY_HEIGHT);

  drawRadialGlow(ctx, 820, 420, 740, palette.accent, isLight ? 0.16 : 0.34);

  // Left vertical OBI strip
  const obiX = 72;
  const obiW = 118;
  const obiTop = 190;
  const obiBot = 1730;
  drawRoundedRect(ctx, obiX, obiTop, obiW, obiBot - obiTop, 22);
  ctx.fillStyle = rgbStr(palette.accent);
  ctx.fill();

  const obiInk = contrastInk(palette.accent);
  const obiMuted = luminance(palette.accent) > 138 ? "rgba(16,14,14,0.42)" : "rgba(250,246,240,0.42)";
  const stripLabel = `SARAU WRAPPED  ·  ${periodLabel.toUpperCase()}  ·  ${stats.total_plays} PLAYS`;

  ctx.save();
  ctx.translate(obiX + obiW / 2, obiTop + (1580 - obiTop) / 2);
  ctx.rotate(-Math.PI / 2);
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillStyle = obiInk;
  ctx.font = `700 22px ${FONT_MONO}`;
  ctx.fillText(stripLabel, 0, 0);
  ctx.restore();

  ctx.strokeStyle = obiMuted;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(obiX + 24, 1580);
  ctx.lineTo(obiX + obiW - 24, 1580);
  ctx.stroke();

  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillStyle = obiInk;
  ctx.font = `700 32px ${FONT_DISPLAY}`;
  ctx.fillText("WRP", obiX + obiW / 2, 1638);
  const totalHoursCompact = `${Math.max(1, Math.round(stats.total_listened_ms / 3_600_000))}H`;
  ctx.font = `700 22px ${FONT_MONO}`;
  ctx.fillText(
    stats.total_listened_ms >= 3_600_000
      ? totalHoursCompact
      : `${Math.max(1, Math.round(stats.total_listened_ms / 60_000))}M`,
    obiX + obiW / 2,
    1686,
  );

  // Right column
  const rx = 236;
  const rw = STORY_WIDTH - rx - 72;

  const covSize = 350;
  drawCoverWithShadow(
    ctx,
    covers[0] ?? null,
    rx,
    obiTop,
    covSize,
    20,
    palette,
    isLight ? 0.24 : 0.60,
    38,
    22,
    isLight ? "rgba(21,19,20,0.12)" : "rgba(255,255,255,0.16)",
  );

  // Right-side stacked KPIs next to #1 cover
  const kx = rx + covSize + 32;
  const kw = rw - covSize - 32;
  ctx.textAlign = "left";
  ctx.textBaseline = "top";

  ctx.fillStyle = subtle;
  ctx.font = `600 16px ${FONT_MONO}`;
  ctx.fillText("TEMPO", kx, obiTop + 8);
  ctx.fillStyle = ink;
  ctx.font = `700 44px ${FONT_DISPLAY}`;
  ctx.fillText(truncateText(ctx, formatWrappedHoursMinutes(stats.total_listened_ms), kw), kx, obiTop + 32);

  ctx.fillStyle = subtle;
  ctx.font = `600 16px ${FONT_MONO}`;
  ctx.fillText("PLAYS", kx, obiTop + 104);
  ctx.fillStyle = rgbStr(accentSafe);
  ctx.font = `700 44px ${FONT_DISPLAY}`;
  ctx.fillText(String(stats.total_plays), kx, obiTop + 128);

  ctx.fillStyle = subtle;
  ctx.font = `600 16px ${FONT_MONO}`;
  ctx.fillText("ÁLBUNS · PICO", kx, obiTop + 200);
  ctx.fillStyle = ink;
  ctx.font = `700 28px ${FONT_DISPLAY}`;
  const peakText = stats.peak_hour !== null ? `${String(stats.peak_hour).padStart(2, "0")}h` : "—";
  ctx.fillText(`${stats.unique_albums} · ${peakText}`, kx, obiTop + 224);

  const topAlbum = stats.top_albums[0] ?? null;
  if (topAlbum) {
    ctx.fillStyle = subtle;
    ctx.font = `600 15px ${FONT_MONO}`;
    ctx.fillText("#1 ÁLBUM", kx, obiTop + 282);
    ctx.fillStyle = ink;
    ctx.font = `600 21px ${FONT_BODY}`;
    ctx.fillText(truncateText(ctx, topAlbum.album, kw), kx, obiTop + 304);
    ctx.fillStyle = muted;
    ctx.font = `400 18px ${FONT_BODY}`;
    ctx.fillText(truncateText(ctx, topAlbum.artist, kw), kx, obiTop + 332);
  }

  // 4-color DNA bar
  const py = 582;
  const swW = (rw - 36) / 4;
  palette.swatches.forEach((sw, i) => {
    drawRoundedRect(ctx, rx + i * (swW + 12), py, swW, 18, 9);
    ctx.fillStyle = rgbStr(sw);
    ctx.fill();
  });

  // Hairline
  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(rx, 636);
  ctx.lineTo(rx + rw, 636);
  ctx.stroke();

  // Ranking zone (stacked in "all" mode for comfortable narrow width)
  const hasExtras = opts.showHourChart || (opts.showGenres && stats.top_genres.length > 0);
  drawRankingBlock(
    ctx,
    stats,
    covers,
    palette,
    opts.focus,
    rx,
    660,
    rw,
    hasExtras ? 690 : 940,
    ink,
    muted,
    subtle,
    accentSafe,
    isLight,
    true,
  );

  // Extras
  if (hasExtras) {
    ctx.strokeStyle = line;
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(rx, 1368);
    ctx.lineTo(rx + rw, 1368);
    ctx.stroke();

    if (opts.showHourChart) {
      drawHourHistogram(
        ctx,
        stats,
        rx,
        1394,
        rw,
        122,
        accentSafe,
        isLight ? "rgba(21,19,20,0.09)" : "rgba(255,255,255,0.10)",
        subtle,
        true,
      );
    }
    if (opts.showGenres && stats.top_genres.length > 0) {
      drawGenresRow(
        ctx,
        stats,
        rx,
        opts.showHourChart ? 1546 : 1456,
        rw,
        isLight ? "rgba(21,19,20,0.05)" : "rgba(255,255,255,0.07)",
        line,
        muted,
        accentSafe,
        3,
        false,
      );
    }
  }

  // Footer
  ctx.strokeStyle = line;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(rx, 1656);
  ctx.lineTo(rx + rw, 1656);
  ctx.stroke();

  drawSarauWordmark(ctx, rx, 1678, 40, ink, rgbStr(accentSafe), "left");
  const topGenre = stats.top_genres[0]?.genre?.toUpperCase() || "LOSSLESS";
  ctx.textAlign = "right";
  ctx.textBaseline = "middle";
  ctx.fillStyle = subtle;
  ctx.font = `600 19px ${FONT_MONO}`;
  ctx.fillText(truncateText(ctx, topGenre, rw - 240), rx + rw, 1698);

  applySubtleGrain(ctx, isLight ? 0.03 : 0.045);
}

export async function loadWrappedCovers(
  config: SarauConfig,
  stats: ListeningStats,
): Promise<Array<HTMLImageElement | null>> {
  const top = stats.top_albums.slice(0, 5);
  return Promise.all(
    top.map((alb, idx) => {
      if (!alb.cover_art_id) return Promise.resolve(null);
      const size = idx === 0 ? 1000 : 400;
      return loadCoverImage(buildCoverUrl(config, alb.cover_art_id, size));
    }),
  );
}

export function renderWrappedStoryCanvas(
  stats: ListeningStats,
  periodLabel: string,
  covers: Array<HTMLImageElement | null>,
  palette: StoryPalette,
  opts: WrappedCardOptions,
  targetCanvas?: HTMLCanvasElement,
): HTMLCanvasElement {
  const canvas = targetCanvas ?? document.createElement("canvas");
  if (canvas.width !== STORY_WIDTH) canvas.width = STORY_WIDTH;
  if (canvas.height !== STORY_HEIGHT) canvas.height = STORY_HEIGHT;
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    throw new Error("Canvas 2D indisponível neste navegador.");
  }

  ctx.clearRect(0, 0, STORY_WIDTH, STORY_HEIGHT);
  switch (opts.style) {
    case "vinyl":
      renderVinylWrapped(ctx, stats, periodLabel, covers, palette, opts);
      break;
    case "poster":
      renderPosterWrapped(ctx, stats, periodLabel, covers, palette, opts);
      break;
    case "glass":
      renderGlassWrapped(ctx, stats, periodLabel, covers, palette, opts);
      break;
    case "obi":
      renderObiWrapped(ctx, stats, periodLabel, covers, palette, opts);
      break;
  }
  return canvas;
}

export function buildWrappedFilename(fileSuffix: string, style: StoryStyle): string {
  const clean = fileSuffix.toLowerCase().replace(/[^a-z0-9-]+/g, "-").replace(/^-+|-+$/g, "");
  return `sarau-wrapped-${clean || "resumo"}-${style}.png`;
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
  if (typeof navigator === "undefined" || !navigator.clipboard || typeof ClipboardItem === "undefined") {
    return false;
  }
  const blob = await canvasToBlob(canvas);
  await navigator.clipboard.write([new ClipboardItem({ "image/png": blob })]);
  return true;
}

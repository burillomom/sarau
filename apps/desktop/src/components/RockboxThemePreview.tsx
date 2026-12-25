import { useState } from "react";
import type { RockboxBaseTint, RockboxStyle, RockboxTint } from "../types/protocol";
import { WORDMARK_BODY, WORDMARK_SQUARE, WORDMARK_VIEWBOX } from "./BrandMark";

export const ROCKBOX_BASE_TINTS: RockboxBaseTint[] = [
  "brass",
  "emerald",
  "terracotta",
  "indigo",
  "berry",
];

export const ROCKBOX_TINT_META: Record<
  RockboxBaseTint,
  { label: string; hex: string; swatch: string; desc: string }
> = {
  brass: {
    label: "Brass",
    hex: "#d4a147",
    swatch: "#d4a147",
    desc: "Latão escovado (padrão Gabinete)",
  },
  emerald: {
    label: "Emerald",
    hex: "#4cb882",
    swatch: "#4cb882",
    desc: "Verde estúdio analógico",
  },
  terracotta: {
    label: "Terracotta",
    hex: "#d96f4b",
    swatch: "#d96f4b",
    desc: "Argila quente / vinil âmbar",
  },
  indigo: {
    label: "Indigo",
    hex: "#6c8ee8",
    swatch: "#6c8ee8",
    desc: "Azul noturno hi-fi",
  },
  berry: {
    label: "Berry",
    hex: "#c86bb6",
    swatch: "#c86bb6",
    desc: "Violeta fita cromo",
  },
};

export const ROCKBOX_VFD_TINT_META: Record<
  RockboxBaseTint,
  { label: string; hex: string; hi: string; dim: string; selBg: string; desc: string }
> = {
  brass: {
    label: "Amber",
    hex: "#e8b24a",
    hi: "#ffd882",
    dim: "#443418",
    selBg: "#2c2210",
    desc: "Fósforo âmbar Pioneer / Sony VFD",
  },
  emerald: {
    label: "Cyan-Green",
    hex: "#4ce0a0",
    hi: "#a6ffd8",
    dim: "#164230",
    selBg: "#0f2c20",
    desc: "Fósforo verde-água Futaba clássico",
  },
  terracotta: {
    label: "Nixie",
    hex: "#e8784e",
    hi: "#ffb898",
    dim: "#442418",
    selBg: "#2e1810",
    desc: "Laranja coral Alpine / Nixie",
  },
  indigo: {
    label: "Ice Blue",
    hex: "#6ea0ff",
    hi: "#bcd4ff",
    dim: "#1c2c4a",
    selBg: "#121e34",
    desc: "Azul glacial MiniDisc Y2K",
  },
  berry: {
    label: "Magenta",
    hex: "#d876c8",
    hi: "#f4bceb",
    dim: "#3e1e38",
    selBg: "#2a1426",
    desc: "Violeta neon Shibuya deck",
  },
};

export function isVfdTint(tint: RockboxTint): boolean {
  return tint.startsWith("vfd-");
}

export function baseTintOf(tint: RockboxTint): RockboxBaseTint {
  const raw = tint.startsWith("vfd-") ? tint.slice(4) : tint;
  return (ROCKBOX_BASE_TINTS.includes(raw as RockboxBaseTint) ? raw : "brass") as RockboxBaseTint;
}

export function withRockboxStyle(tint: RockboxTint, style: RockboxStyle): RockboxTint {
  const base = baseTintOf(tint);
  return style === "vfd" ? (`vfd-${base}` as RockboxTint) : base;
}

interface RockboxThemePreviewProps {
  tint: RockboxTint;
  sampleTitle?: string;
  sampleArtist?: string;
  sampleAlbum?: string;
  sampleYear?: number | null;
  sampleCoverUrl?: string | null;
  sampleFormat?: string;
}

const SAMPLE_LIST_ROWS = [
  "Alice in Chains · Jar of Flies",
  "Chico Buarque · Construção",
  "Clube da Esquina · 1972",
  "Incubus · Morning View",
  "Los Hermanos · Ventura",
  "Milton Nascimento · Minas",
  "Rage Against the Machine",
  "Rodrigo Amarante · Drama",
];

const SAMPLE_VFD_ROWS = [
  "01  Artistas",
  "02  Álbuns",
  "03  Músicas",
  "04  Gêneros",
  "05  Agora Tocando",
  "06  Arquivos (/Music)",
  "07  Configurações",
];

function MiniWordmark({ tintHex, height = 10 }: { tintHex: string; height?: number }) {
  const width = Math.round(height * (326.97 / 64) * 10) / 10;
  return (
    <svg
      width={width}
      height={height}
      viewBox={WORDMARK_VIEWBOX}
      fill="none"
      aria-label="Sarau"
      className="shrink-0"
    >
      <path d={WORDMARK_BODY} fill="#f0ece4" />
      <path d={WORDMARK_SQUARE} fill={tintHex} />
    </svg>
  );
}

export function RockboxThemePreview({
  tint,
  sampleTitle = "Construção",
  sampleArtist = "Chico Buarque",
  sampleAlbum = "Construção",
  sampleYear = 1971,
  sampleCoverUrl = null,
  sampleFormat = "FLAC · 842k · 04/10",
}: RockboxThemePreviewProps) {
  const [screen, setScreen] = useState<"wps" | "sbs">("wps");
  const vfd = isVfdTint(tint);
  const base = baseTintOf(tint);
  const meta = ROCKBOX_TINT_META[base];
  const vfdMeta = ROCKBOX_VFD_TINT_META[base];
  const activeHex = vfd ? vfdMeta.hex : meta.hex;
  const activeDesc = vfd ? vfdMeta.desc : meta.desc;

  return (
    <div className="flex flex-col items-center gap-4">
      {/* Screen switcher */}
      <div className="inline-flex rounded-[6px] border border-border bg-surface p-0.5 text-xs font-medium">
        <button
          type="button"
          onClick={() => setScreen("wps")}
          className={`btn-press rounded-[4px] px-3 py-1 transition-colors ${
            screen === "wps" ? "bg-surface-active text-ink" : "text-ink-muted hover:text-ink"
          }`}
        >
          Tocando (WPS)
        </button>
        <button
          type="button"
          onClick={() => setScreen("sbs")}
          className={`btn-press rounded-[4px] px-3 py-1 transition-colors ${
            screen === "sbs" ? "bg-surface-active text-ink" : "text-ink-muted hover:text-ink"
          }`}
        >
          Menus (SBS)
        </button>
      </div>

      {/* Architectural iPod Video 5.5G chassis */}
      <div
        className="flex w-[348px] max-w-full flex-col items-center gap-6 rounded-[24px] border border-[#3a342e] bg-gradient-to-b from-[#1f1c19] to-[#12100e] p-4 pb-7 shadow-[0_24px_60px_rgba(0,0,0,0.65)]"
        aria-label={`Prévia do tema Sarau (${vfd ? `VFD ${vfdMeta.label}` : meta.label}) no iPod Video 5.5G`}
      >
        {/* 320x240 LCD Bezel */}
        <div
          className="w-full overflow-hidden rounded-[6px] border-2 border-[#080706] shadow-inner"
          style={{ backgroundColor: vfd ? "#090a0b" : "#181512" }}
        >
          {vfd ? (
            <div
              className="relative aspect-[4/3] w-full select-none overflow-hidden p-[3px] text-[#f0ece4]"
              style={{ backgroundColor: "#090a0b", fontFamily: "var(--font-sans)" }}
            >
              <div
                className="flex h-full flex-col justify-between border p-[3px]"
                style={{ backgroundColor: "#0e1012", borderColor: "#2a2c2e" }}
              >
                {screen === "wps" ? (
                  <>
                    {/* Top VFD telemetry well */}
                    <div
                      className="flex h-[10%] items-center justify-between border px-1.5 text-[7.5px] tabular-nums"
                      style={{ backgroundColor: "#08090a", borderColor: "#222426" }}
                    >
                      <div className="flex min-w-0 items-center gap-1.5">
                        <span className="font-bold tracking-wider" style={{ color: vfdMeta.hex }}>
                          DECK A
                        </span>
                        <span className="truncate text-[#aba397]">FLAC · 44.1kHz · 942k</span>
                      </div>
                      <div className="flex shrink-0 items-center gap-1.5">
                        <span className="font-semibold" style={{ color: vfdMeta.hi }}>
                          17:42
                        </span>
                        <span className="inline-flex gap-[1px]">
                          {[0, 1, 2, 3].map((i) => (
                            <span
                              key={i}
                              className="h-[6px] w-[4px]"
                              style={{ backgroundColor: i < 3 ? vfdMeta.hex : vfdMeta.dim }}
                            />
                          ))}
                        </span>
                      </div>
                    </div>

                    {/* Middle deck: cover reticle + metadata + L/R peak meter */}
                    <div className="grid flex-1 grid-cols-[36%_minmax(0,1fr)] items-center gap-2.5 px-2 py-1.5">
                      <div
                        className="relative aspect-square w-full overflow-hidden border bg-[#040506] p-[1px]"
                        style={{ borderColor: vfdMeta.dim }}
                      >
                        {sampleCoverUrl ? (
                          <img
                            src={sampleCoverUrl}
                            alt={sampleAlbum}
                            className="h-full w-full object-cover"
                          />
                        ) : (
                          <div className="flex h-full w-full items-center justify-center">
                            <div
                              className="flex h-[68%] w-[68%] items-center justify-center rounded-full border"
                              style={{ borderColor: vfdMeta.dim }}
                            >
                              <div
                                className="flex h-[38%] w-[38%] items-center justify-center rounded-full"
                                style={{ backgroundColor: vfdMeta.hex }}
                              >
                                <div className="h-[28%] w-[28%] rounded-full bg-[#0e1012]" />
                              </div>
                            </div>
                          </div>
                        )}
                      </div>

                      <div className="flex min-w-0 flex-col">
                        <div
                          className="flex items-center justify-between border-b pb-0.5 text-[7.5px] font-bold tabular-nums"
                          style={{ borderColor: vfdMeta.dim, color: vfdMeta.hex }}
                        >
                          <span>TRK 01/17</span>
                          <span style={{ color: vfdMeta.hi }}>FLAC</span>
                        </div>
                        <div
                          className="mt-1 truncate text-[13px] leading-tight font-bold"
                          style={{ color: vfdMeta.hi }}
                        >
                          {sampleTitle}
                        </div>
                        <div className="truncate text-[10px] leading-tight font-medium text-[#f0ece4]">
                          {sampleArtist}
                        </div>
                        <div className="truncate text-[8.5px] leading-tight text-[#aba397]">
                          {sampleAlbum}
                          {sampleYear ? ` · ${sampleYear}` : ""}
                        </div>

                        {/* Simulated L/R VFD Peak Meter */}
                        <div className="mt-1.5 flex items-center gap-1.5">
                          <div
                            className="flex flex-col text-[6.5px] leading-[8px] font-bold"
                            style={{ color: vfdMeta.hex }}
                          >
                            <span>L</span>
                            <span>R</span>
                          </div>
                          <div
                            className="flex flex-1 flex-col gap-[2px] border p-[2px]"
                            style={{ backgroundColor: "#040506", borderColor: vfdMeta.dim }}
                          >
                            {[15, 13].map((lvl, rIdx) => (
                              <div key={rIdx} className="flex gap-[1.5px]">
                                {Array.from({ length: 18 }).map((_, s) => (
                                  <span
                                    key={s}
                                    className="h-[5px] flex-1"
                                    style={{
                                      backgroundColor:
                                        s < lvl
                                          ? s >= 16
                                            ? "#e85c3e"
                                            : s >= 12
                                              ? vfdMeta.hi
                                              : vfdMeta.hex
                                          : "#1b1914",
                                    }}
                                  />
                                ))}
                              </div>
                            ))}
                          </div>
                        </div>
                      </div>
                    </div>

                    {/* Lower deck timer + segmented progress + LED rail */}
                    <div
                      className="flex flex-col gap-1 border-t px-2 pt-1.5 pb-1"
                      style={{ borderColor: "#2a2c2e" }}
                    >
                      <div className="flex items-baseline justify-between tabular-nums">
                        <div className="flex items-baseline gap-1.5">
                          <span className="text-[8px]" style={{ color: vfdMeta.hi }}>
                            ▶
                          </span>
                          <span
                            className="text-[17px] leading-none font-bold"
                            style={{ color: vfdMeta.hi }}
                          >
                            01:52
                          </span>
                          <span className="text-[9px] text-[#aba397]">/ 04:20</span>
                        </div>
                        <span className="text-[8px] font-semibold" style={{ color: vfdMeta.hex }}>
                          942 KBPS
                        </span>
                      </div>

                      {/* Segmented phosphor bar */}
                      <div className="flex gap-[2px]">
                        {Array.from({ length: 34 }).map((_, i) => (
                          <span
                            key={i}
                            className="h-[9px] flex-1"
                            style={{
                              backgroundColor: i < 15 ? vfdMeta.hex : "#201d17",
                              borderTop: i < 15 ? `1px solid ${vfdMeta.hi}` : "none",
                            }}
                          />
                        ))}
                      </div>

                      {/* LED rail */}
                      <div
                        className="mt-0.5 flex items-center justify-between border-t pt-1 text-[7px]"
                        style={{ borderColor: "#222426" }}
                      >
                        <div className="flex items-center gap-2 font-semibold">
                          {[
                            ["SHF", false],
                            ["RPT", true],
                            ["HOLD", false],
                          ].map(([lbl, on]) => (
                            <span key={lbl as string} className="inline-flex items-center gap-0.5">
                              <span
                                className="h-[4px] w-[4px]"
                                style={{ backgroundColor: on ? vfdMeta.hi : "#24221d" }}
                              />
                              <span style={{ color: on ? vfdMeta.hi : "#544e46" }}>{lbl}</span>
                            </span>
                          ))}
                        </div>
                        <MiniWordmark tintHex={vfdMeta.hex} height={8} />
                      </div>
                    </div>
                  </>
                ) : (
                  <>
                    {/* SBS top telemetry well */}
                    <div
                      className="flex h-[10%] items-center justify-between border px-1.5 text-[7.5px] tabular-nums"
                      style={{ backgroundColor: "#08090a", borderColor: "#222426" }}
                    >
                      <div className="flex items-center gap-1.5">
                        <span className="font-bold tracking-wider" style={{ color: vfdMeta.hex }}>
                          MENU
                        </span>
                        <span className="text-[#aba397]">· Álbuns</span>
                      </div>
                      <div className="flex items-center gap-1.5">
                        <span className="font-semibold" style={{ color: vfdMeta.hi }}>
                          17:42
                        </span>
                        <span className="inline-flex gap-[1px]">
                          {[0, 1, 2, 3].map((i) => (
                            <span
                              key={i}
                              className="h-[6px] w-[4px]"
                              style={{ backgroundColor: i < 3 ? vfdMeta.hex : vfdMeta.dim }}
                            />
                          ))}
                        </span>
                      </div>
                    </div>

                    {/* SBS numbered list */}
                    <div className="flex flex-1 gap-1.5 overflow-hidden px-1.5 py-1.5">
                      <div className="flex min-w-0 flex-1 flex-col justify-between">
                        {SAMPLE_VFD_ROWS.map((row, idx) => {
                          const active = idx === 1;
                          return (
                            <div
                              key={row}
                              className="truncate border px-1.5 py-[1px] text-[9.5px] leading-snug font-medium"
                              style={{
                                backgroundColor: active ? vfdMeta.selBg : "transparent",
                                borderColor: active ? vfdMeta.hex : "transparent",
                                borderLeftWidth: active ? "3px" : "1px",
                                borderLeftColor: active ? vfdMeta.hi : "transparent",
                                color: active ? vfdMeta.hi : idx === 4 ? vfdMeta.hex : "#f0ece4",
                              }}
                            >
                              {row}
                            </div>
                          );
                        })}
                      </div>
                      <div className="flex w-[4px] shrink-0 flex-col justify-between py-0.5">
                        {Array.from({ length: 14 }).map((_, i) => (
                          <span
                            key={i}
                            className="h-[6px] w-full"
                            style={{
                              backgroundColor: i >= 2 && i <= 5 ? vfdMeta.hex : "#1d1f22",
                            }}
                          />
                        ))}
                      </div>
                    </div>

                    {/* SBS bottom live deck well */}
                    <div
                      className="flex h-[10.5%] items-center justify-between gap-2 border px-2 text-[8px]"
                      style={{ backgroundColor: "#08090a", borderColor: "#222426" }}
                    >
                      <span className="truncate" style={{ color: vfdMeta.hi }}>
                        ▶ {sampleTitle} · 01:52/04:20
                      </span>
                      <MiniWordmark tintHex={vfdMeta.hex} height={8} />
                    </div>
                  </>
                )}
              </div>
            </div>
          ) : (
            <div
              className="relative aspect-[4/3] w-full select-none overflow-hidden text-[#f0ece4]"
              style={{ backgroundColor: "#181512", fontFamily: "var(--font-sans)" }}
            >
              {screen === "wps" ? (
                <div className="flex h-full flex-col justify-between">
                  {/* Top bar */}
                  <div
                    className="flex h-[10.8%] items-center justify-between border-b px-3"
                    style={{ backgroundColor: "#1e1a16", borderColor: "#3a332c" }}
                  >
                    <MiniWordmark tintHex={meta.hex} height={10} />
                    <div className="flex items-center gap-2 text-[9px] text-[#aba397] tabular-nums">
                      <span style={{ color: meta.hex }}>▶</span>
                      <span>21:42</span>
                      <span className="inline-flex h-[8px] w-[16px] items-center border border-[#aba397] p-[1px]">
                        <span
                          className="block h-full w-[75%]"
                          style={{ backgroundColor: meta.hex }}
                        />
                      </span>
                    </div>
                  </div>

                  {/* Middle Encarte */}
                  <div className="grid flex-1 grid-cols-[44%_minmax(0,1fr)] items-center gap-3 px-3.5 py-2.5">
                    <div
                      className="relative aspect-square w-full overflow-hidden border bg-[#221e1a]"
                      style={{ borderColor: "#3a332c" }}
                    >
                      {sampleCoverUrl ? (
                        <img
                          src={sampleCoverUrl}
                          alt={sampleAlbum}
                          className="h-full w-full object-cover"
                        />
                      ) : (
                        <div className="flex h-full w-full items-center justify-center">
                          <div
                            className="flex h-[74%] w-[74%] items-center justify-center rounded-full border border-[#3a332c]"
                            style={{
                              background:
                                "repeating-radial-gradient(circle, #28231e 0px, #28231e 3px, #1d1915 4px, #1d1915 6px)",
                            }}
                          >
                            <div
                              className="flex h-[38%] w-[38%] items-center justify-center rounded-full"
                              style={{ backgroundColor: meta.hex }}
                            >
                              <div className="h-[26%] w-[26%] rounded-full bg-[#181512]" />
                            </div>
                          </div>
                        </div>
                      )}
                    </div>

                    <div className="flex min-w-0 flex-col gap-1">
                      <div className="truncate text-[14px] leading-tight font-bold text-[#f0ece4]">
                        {sampleTitle}
                      </div>
                      <div
                        className="truncate text-[11px] leading-tight font-medium"
                        style={{ color: meta.hex }}
                      >
                        {sampleArtist}
                      </div>
                      <div className="truncate text-[9.5px] leading-tight text-[#aba397]">
                        {sampleAlbum}
                        {sampleYear ? ` · ${sampleYear}` : ""}
                      </div>
                      <div className="mt-0.5 truncate text-[8.5px] tracking-wide text-[#7f776d] tabular-nums">
                        {sampleFormat}
                      </div>

                      <div
                        className="my-1.5 h-px w-full"
                        style={{ backgroundColor: "#2d2721" }}
                      />

                      <div className="flex items-center gap-1.5 text-[8px] font-medium tracking-wider text-[#7f776d]">
                        <span
                          className="inline-block h-[4px] w-[4px]"
                          style={{ backgroundColor: meta.hex }}
                        />
                        <span>A SEGUIR</span>
                      </div>
                      <div className="truncate text-[10.5px] text-[#aba397]">Deus lhe Pague</div>
                    </div>
                  </div>

                  {/* Bottom console */}
                  <div
                    className="flex h-[23%] flex-col justify-center gap-1.5 border-t px-3.5"
                    style={{ backgroundColor: "#1f1b17", borderColor: "#3a332c" }}
                  >
                    <div
                      className="h-[6px] w-full overflow-hidden border"
                      style={{ backgroundColor: "#2c2722", borderColor: "#2d2721" }}
                    >
                      <div className="h-full w-[62%]" style={{ backgroundColor: meta.hex }} />
                    </div>
                    <div className="flex items-center justify-between text-[9px] text-[#aba397] tabular-nums">
                      <span>03:52</span>
                      <span className="tracking-wider">TOCANDO</span>
                      <span>06:24</span>
                    </div>
                  </div>
                </div>
              ) : (
                <div className="flex h-full flex-col justify-between">
                  {/* SBS Header */}
                  <div
                    className="flex h-[11%] items-center justify-between border-b px-3"
                    style={{ backgroundColor: "#1e1a16", borderColor: "#3a332c" }}
                  >
                    <div className="flex items-center gap-2">
                      <MiniWordmark tintHex={meta.hex} height={9} />
                      <span className="h-3 w-px bg-[#3a332c]" />
                      <span className="text-[11px] font-bold text-[#f0ece4]">Álbuns</span>
                    </div>
                    <div className="flex items-center gap-2 text-[9px] text-[#aba397] tabular-nums">
                      <span style={{ color: meta.hex }}>▶</span>
                      <span>21:42</span>
                      <span className="inline-flex h-[8px] w-[16px] items-center border border-[#aba397] p-[1px]">
                        <span
                          className="block h-full w-[75%]"
                          style={{ backgroundColor: meta.hex }}
                        />
                      </span>
                    </div>
                  </div>

                  {/* SBS List */}
                  <div className="flex flex-1 gap-1.5 overflow-hidden px-2.5 py-2">
                    <div className="flex min-w-0 flex-1 flex-col justify-between">
                      {SAMPLE_LIST_ROWS.map((row, idx) => {
                        const active = idx === 1;
                        return (
                          <div
                            key={row}
                            className="truncate px-1.5 py-[1px] text-[10.5px] leading-snug font-medium"
                            style={{
                              backgroundColor: active ? "#2c2722" : "transparent",
                              color: active ? meta.hex : "#f0ece4",
                            }}
                          >
                            {row}
                          </div>
                        );
                      })}
                    </div>
                    <div className="w-[3px] shrink-0 bg-[#221e1a]">
                      <div className="mt-3 h-[34%] w-full" style={{ backgroundColor: meta.hex }} />
                    </div>
                  </div>

                  {/* SBS Bottom mini-bar */}
                  <div
                    className="flex h-[11.2%] items-center gap-2 border-t px-3 text-[9.5px] text-[#aba397]"
                    style={{ backgroundColor: "#1f1b17", borderColor: "#3a332c" }}
                  >
                    <span
                      className="inline-block h-[4px] w-[4px] shrink-0"
                      style={{ backgroundColor: meta.hex }}
                    />
                    <span className="truncate">
                      {sampleTitle} · {sampleArtist}
                    </span>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>

        {/* Classic Clickwheel */}
        <div className="relative flex h-[156px] w-[156px] items-center justify-center rounded-full border border-[#2f2a25] bg-[#161412] shadow-[inset_0_2px_10px_rgba(0,0,0,0.65)]">
          <span className="absolute top-3.5 text-[9px] font-semibold tracking-widest text-[#7f776d]">
            MENU
          </span>
          <span className="absolute right-3.5 text-[10px] text-[#7f776d]">▸▸</span>
          <span className="absolute left-3.5 text-[10px] text-[#7f776d]">◂◂</span>
          <span className="absolute bottom-3 text-[9px] text-[#7f776d]">▶‖</span>
          <button
            type="button"
            onClick={() => setScreen((s) => (s === "wps" ? "sbs" : "wps"))}
            title="Alternar prévia WPS / SBS"
            className="btn-press h-[58px] w-[58px] rounded-full border border-[#2b2622] bg-gradient-to-b from-[#231f1b] to-[#171412] shadow-[0_2px_8px_rgba(0,0,0,0.6)] hover:border-accent-border"
            aria-label="Alternar tela da prévia"
          />
        </div>
      </div>

      <p className="text-center text-xs text-ink-subtle">
        iPod Video 5.5G · 320×240 · Satoshi RB12 4-bit AA ·{" "}
        <span style={{ color: activeHex }}>{activeDesc}</span>
      </p>
    </div>
  );
}

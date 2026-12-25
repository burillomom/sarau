import { useState } from "react";
import type { RockboxTint } from "../types/protocol";
import { WORDMARK_BODY, WORDMARK_SQUARE, WORDMARK_VIEWBOX } from "./BrandMark";

export const ROCKBOX_TINT_META: Record<
  RockboxTint,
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
  const meta = ROCKBOX_TINT_META[tint];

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
        aria-label={`Prévia do tema Sarau (${meta.label}) no iPod Video 5.5G`}
      >
        {/* 320x240 LCD Bezel */}
        <div className="w-full overflow-hidden rounded-[6px] border-2 border-[#080706] bg-[#181512] shadow-inner">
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
        iPod Video 5.5G · 320×240 · Satoshi compilada para RB12 4-bit AA ·{" "}
        <span style={{ color: meta.hex }}>{meta.desc}</span>
      </p>
    </div>
  );
}

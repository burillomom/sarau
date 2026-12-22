import { useEffect, useRef } from "react";
import { getAudioFrequencyBands } from "../store/useSarauStore";

export type VisualizerStyle = "aurora" | "bars" | "vinyl";

interface AudioVisualizerCanvasProps {
  style: VisualizerStyle;
  isPlaying: boolean;
  className?: string;
}

function readThemeColor(varName: string, fallback: string): string {
  if (typeof window === "undefined") return fallback;
  const val = getComputedStyle(document.documentElement).getPropertyValue(varName).trim();
  return val || fallback;
}

export function AudioVisualizerCanvas({
  style,
  isPlaying,
  className = "",
}: AudioVisualizerCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    if (!ctx) return;

    const bandCount = 32;
    const smoothed = new Float32Array(bandCount);
    let width = 0;
    let height = 0;
    let phase = 0;
    let rafId = 0;

    const resize = () => {
      const rect = canvas.getBoundingClientRect();
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      width = rect.width;
      height = rect.height;
      canvas.width = Math.max(1, Math.floor(rect.width * dpr));
      canvas.height = Math.max(1, Math.floor(rect.height * dpr));
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };

    const observer = new ResizeObserver(resize);
    observer.observe(canvas);
    resize();

    const draw = () => {
      phase += isPlaying ? 0.032 : 0.008;
      const accent = readThemeColor("--color-accent", "#c9a25f");
      const accentStrong = readThemeColor("--color-accent-strong", "#e4c283");

      const live = isPlaying ? getAudioFrequencyBands(bandCount) : null;
      let energy = 0;
      for (let i = 0; i < bandCount; i += 1) {
        let target: number;
        if (live && live.length === bandCount) {
          target = live[i];
        } else if (isPlaying) {
          const wave =
            0.28 +
            0.22 * Math.sin(phase * 1.9 + i * 0.45) +
            0.16 * Math.cos(phase * 1.15 - i * 0.28);
          target = Math.max(0.08, Math.min(0.85, wave));
        } else {
          target = 0.06 + 0.03 * Math.sin(phase * 1.2 + i * 0.35);
        }
        smoothed[i] += (target - smoothed[i]) * 0.22;
        energy += smoothed[i];
      }
      energy /= bandCount;

      ctx.clearRect(0, 0, width, height);

      if (style === "bars") {
        const barW = Math.max(4, (width * 0.82) / bandCount - 4);
        const gap = (width * 0.82 - barW * bandCount) / Math.max(1, bandCount - 1);
        const startX = (width - (barW * bandCount + gap * (bandCount - 1))) / 2;
        const baseY = height * 0.88;
        const maxH = height * 0.42;

        ctx.save();
        for (let i = 0; i < bandCount; i += 1) {
          const val = smoothed[i];
          const h = Math.max(4, val * maxH);
          const x = startX + i * (barW + gap);
          const y = baseY - h;

          const grad = ctx.createLinearGradient(0, y, 0, baseY);
          grad.addColorStop(0, accentStrong);
          grad.addColorStop(1, accent);
          ctx.globalAlpha = 0.28 + val * 0.52;
          ctx.fillStyle = grad;
          ctx.beginPath();
          ctx.roundRect(x, y, barW, h, barW / 2);
          ctx.fill();
        }
        ctx.restore();
      } else if (style === "vinyl") {
        const cx = width * 0.5;
        const cy = height * 0.44;
        const minDim = Math.min(width, height);
        const baseR = minDim * 0.22;

        ctx.save();
        for (let ring = 0; ring < 3; ring += 1) {
          const r = baseR + ring * (minDim * 0.045) + energy * (minDim * 0.05);
          ctx.beginPath();
          ctx.arc(cx, cy, r, 0, Math.PI * 2);
          ctx.strokeStyle = ring === 0 ? accentStrong : accent;
          ctx.lineWidth = ring === 0 ? 2 : 1;
          ctx.globalAlpha = Math.max(0.08, 0.34 - ring * 0.09 + energy * 0.2);
          ctx.stroke();
        }

        const rays = 48;
        for (let i = 0; i < rays; i += 1) {
          const angle = (i / rays) * Math.PI * 2 + phase * 0.14;
          const b = smoothed[i % bandCount];
          const inner = baseR + minDim * 0.015;
          const outer = inner + 10 + b * (minDim * 0.11);
          ctx.beginPath();
          ctx.moveTo(cx + Math.cos(angle) * inner, cy + Math.sin(angle) * inner);
          ctx.lineTo(cx + Math.cos(angle) * outer, cy + Math.sin(angle) * outer);
          ctx.strokeStyle = i % 2 === 0 ? accentStrong : accent;
          ctx.lineWidth = 2.5;
          ctx.lineCap = "round";
          ctx.globalAlpha = 0.18 + b * 0.55;
          ctx.stroke();
        }
        ctx.restore();
      } else {
        // Aurora layered waves
        const layers = 4;
        ctx.save();
        for (let l = 0; l < layers; l += 1) {
          const amp = (28 + l * 16) * (0.45 + energy * 1.45);
          const baseY = height * (0.58 + l * 0.065);
          ctx.beginPath();
          ctx.moveTo(0, height);
          const steps = 48;
          for (let s = 0; s <= steps; s += 1) {
            const x = (s / steps) * width;
            const bandIdx = Math.min(bandCount - 1, Math.floor((s / steps) * bandCount));
            const boost = smoothed[bandIdx] * 38;
            const y =
              baseY +
              Math.sin((s / steps) * Math.PI * 3 + phase * (1 + l * 0.25) + l * 1.4) * amp +
              Math.cos((s / steps) * Math.PI * 2 - phase * 0.8 + l) * (amp * 0.45) -
              boost;
            ctx.lineTo(x, y);
          }
          ctx.lineTo(width, height);
          ctx.closePath();

          const grad = ctx.createLinearGradient(0, baseY - amp - 40, 0, height);
          grad.addColorStop(0, l % 2 === 0 ? accentStrong : accent);
          grad.addColorStop(1, "rgba(0, 0, 0, 0)");
          ctx.globalAlpha = 0.22 - l * 0.035;
          ctx.fillStyle = grad;
          ctx.fill();
        }
        ctx.restore();
      }

      rafId = window.requestAnimationFrame(draw);
    };

    rafId = window.requestAnimationFrame(draw);
    return () => {
      window.cancelAnimationFrame(rafId);
      observer.disconnect();
    };
  }, [style, isPlaying]);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      className={`pointer-events-none block h-full w-full ${className}`}
    />
  );
}

function rgbToHue(r: number, g: number, b: number): { hue: number; sat: number } {
  const rn = r / 255;
  const gn = g / 255;
  const bn = b / 255;
  const max = Math.max(rn, gn, bn);
  const min = Math.min(rn, gn, bn);
  const delta = max - min;

  if (delta === 0) return { hue: 65, sat: 0 };

  let h = 0;
  if (max === rn) {
    h = ((gn - bn) / delta) % 6;
  } else if (max === gn) {
    h = (bn - rn) / delta + 2;
  } else {
    h = (rn - gn) / delta + 4;
  }
  const hue = (h * 60 + 360) % 360;
  const sat = max === 0 ? 0 : delta / max;
  return { hue, sat };
}

export function applyAmbientFromCover(url: string | null): void {
  const root = document.documentElement;
  if (!url) {
    root.style.setProperty("--ambient-h", "65");
    root.style.setProperty("--ambient-c", "0.06");
    root.style.setProperty("--cover-accent-c", "0.145");
    return;
  }

  const img = new Image();
  img.crossOrigin = "anonymous";
  img.onload = () => {
    try {
      const size = 24;
      const canvas = document.createElement("canvas");
      canvas.width = size;
      canvas.height = size;
      const ctx = canvas.getContext("2d");
      if (!ctx) return;
      ctx.drawImage(img, 0, 0, size, size);
      const data = ctx.getImageData(0, 0, size, size).data;

      let totalWeight = 0;
      let sumSin = 0;
      let sumCos = 0;
      let sumSat = 0;

      for (let i = 0; i < data.length; i += 4) {
        const r = data[i];
        const g = data[i + 1];
        const b = data[i + 2];
        const lum = (r + g + b) / (3 * 255);
        if (lum < 0.08 || lum > 0.92) continue;
        const { hue, sat } = rgbToHue(r, g, b);
        const w = sat * 2 + 0.15;
        const rad = (hue * Math.PI) / 180;
        sumSin += Math.sin(rad) * w;
        sumCos += Math.cos(rad) * w;
        sumSat += sat * w;
        totalWeight += w;
      }

      if (totalWeight <= 0) return;
      const avgHue = ((Math.atan2(sumSin / totalWeight, sumCos / totalWeight) * 180) / Math.PI + 360) % 360;
      const avgSat = sumSat / totalWeight;
      const chroma = Math.min(0.11, Math.max(0.03, avgSat * 0.16));
      const accentChroma = Math.min(0.16, Math.max(0.11, avgSat * 0.28));

      root.style.setProperty("--ambient-h", avgHue.toFixed(1));
      root.style.setProperty("--ambient-c", chroma.toFixed(3));
      root.style.setProperty("--cover-accent-c", accentChroma.toFixed(3));
    } catch {
      // canvas taint or unsupported image
    }
  };
  img.src = url;
}

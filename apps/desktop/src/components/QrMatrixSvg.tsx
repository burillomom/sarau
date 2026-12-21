import type { QrMatrix } from "../types/protocol";

interface QrMatrixSvgProps {
  matrix: QrMatrix;
  size?: number;
  className?: string;
}

export function QrMatrixSvg({ matrix, size = 216, className = "" }: QrMatrixSvgProps) {
  const quiet = 2;
  const total = matrix.size + quiet * 2;
  const pathParts: string[] = [];

  for (let y = 0; y < matrix.size; y += 1) {
    const row = matrix.rows[y] ?? "";
    for (let x = 0; x < matrix.size; x += 1) {
      if (row[x] === "1") {
        pathParts.push(`M${x + quiet},${y + quiet}h1v1h-1z`);
      }
    }
  }

  return (
    <svg
      width={size}
      height={size}
      viewBox={`0 0 ${total} ${total}`}
      shapeRendering="crispEdges"
      role="img"
      aria-label="QR Code"
      className={`rounded-xl bg-white ${className}`}
    >
      <rect width={total} height={total} fill="#FFFFFF" />
      <path d={pathParts.join("")} fill="#111114" />
    </svg>
  );
}

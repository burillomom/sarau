import { useRef, useState } from "react";

interface ScrubSliderProps {
  value: number;
  max: number;
  disabled?: boolean;
  ariaLabel: string;
  onChange?: (value: number) => void;
  onCommit: (value: number) => void;
  className?: string;
}

export function ScrubSlider({
  value,
  max,
  disabled = false,
  ariaLabel,
  onChange,
  onCommit,
  className = "",
}: ScrubSliderProps) {
  const trackRef = useRef<HTMLDivElement>(null);
  const [draggingValue, setDraggingValue] = useState<number | null>(null);

  const safeMax = Math.max(max, 1);
  const displayed = draggingValue !== null ? draggingValue : value;
  const ratio = Math.min(1, Math.max(0, displayed / safeMax));

  const valueFromClientX = (clientX: number): number => {
    const rect = trackRef.current?.getBoundingClientRect();
    if (!rect || rect.width <= 0) return value;
    const clamped = Math.min(1, Math.max(0, (clientX - rect.left) / rect.width));
    return clamped * safeMax;
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (disabled) return;
    e.preventDefault();
    e.currentTarget.setPointerCapture(e.pointerId);
    const next = valueFromClientX(e.clientX);
    setDraggingValue(next);
    onChange?.(next);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (disabled || draggingValue === null) return;
    const next = valueFromClientX(e.clientX);
    setDraggingValue(next);
    onChange?.(next);
  };

  const handlePointerUp = (e: React.PointerEvent<HTMLDivElement>) => {
    if (disabled || draggingValue === null) return;
    if (e.currentTarget.hasPointerCapture(e.pointerId)) {
      e.currentTarget.releasePointerCapture(e.pointerId);
    }
    const finalValue = valueFromClientX(e.clientX);
    setDraggingValue(null);
    onCommit(finalValue);
  };

  const handlePointerCancel = () => {
    setDraggingValue(null);
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLDivElement>) => {
    if (disabled) return;
    const step = safeMax * 0.05;
    if (e.key === "ArrowRight" || e.key === "ArrowUp") {
      e.preventDefault();
      const next = Math.min(safeMax, value + step);
      onChange?.(next);
      onCommit(next);
    } else if (e.key === "ArrowLeft" || e.key === "ArrowDown") {
      e.preventDefault();
      const next = Math.max(0, value - step);
      onChange?.(next);
      onCommit(next);
    } else if (e.key === "Home") {
      e.preventDefault();
      onChange?.(0);
      onCommit(0);
    } else if (e.key === "End") {
      e.preventDefault();
      onChange?.(safeMax);
      onCommit(safeMax);
    }
  };

  return (
    <div
      ref={trackRef}
      role="slider"
      tabIndex={disabled ? -1 : 0}
      aria-label={ariaLabel}
      aria-valuemin={0}
      aria-valuemax={Math.round(safeMax)}
      aria-valuenow={Math.round(displayed)}
      aria-disabled={disabled}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerCancel}
      onKeyDown={handleKeyDown}
      className={`scrub-slider group ${disabled ? "pointer-events-none opacity-50" : "cursor-pointer"} ${className}`}
      style={{ ["--ratio" as string]: ratio }}
      data-dragging={draggingValue !== null ? "true" : "false"}
    >
      <div className="scrub-track">
        <div className="scrub-fill" />
      </div>
      <div className="scrub-thumb" />
    </div>
  );
}

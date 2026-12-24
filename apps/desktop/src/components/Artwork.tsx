import { useState } from "react";
import { Disc3 } from "lucide-react";
import { buildCoverUrl } from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";

interface ArtworkProps {
  coverId: string | null;
  alt: string;
  size?: number;
  className?: string;
  priority?: boolean;
}

export function Artwork({
  coverId,
  alt,
  size = 400,
  className = "",
  priority = false,
}: ArtworkProps) {
  const config = useSarauStore((s) => s.config);
  const [failed, setFailed] = useState(false);
  const url = failed ? null : buildCoverUrl(config, coverId, size);

  if (!url) {
    return (
      <div
        className={`flex items-center justify-center bg-surface-elevated text-ink-subtle ${className}`}
        aria-label={alt}
      >
        <Disc3 className="h-1/3 w-1/3 max-h-12 max-w-12 opacity-60" />
      </div>
    );
  }

  return (
    <img
      src={url}
      alt={alt}
      loading={priority ? "eager" : "lazy"}
      fetchPriority={priority ? "high" : undefined}
      decoding="async"
      onError={() => setFailed(true)}
      className={`object-cover bg-surface-elevated ${className}`}
    />
  );
}

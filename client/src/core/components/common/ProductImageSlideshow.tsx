import { useEffect, useMemo, useState } from "react";

interface ProductImageSlideshowProps {
  image?: string;
  images?: string[];
  alt: string;
  className?: string;
  imgClassName?: string;
  intervalMs?: number;
  pauseOnHover?: boolean;
  showIndicators?: boolean;
  activeIndex?: number;
  onActiveIndexChange?: (idx: number) => void;
}

export function normalizeProductImages(image?: string, images?: string[]): string[] {
  const seen = new Set<string>();
  const add = (url?: string) => {
    const trimmed = url?.trim();
    if (trimmed && !seen.has(trimmed)) {
      seen.add(trimmed);
    }
  };
  if (Array.isArray(images)) {
    images.forEach(add);
  }
  add(image);
  return Array.from(seen);
}

export function ProductImageSlideshow({
  image,
  images,
  alt,
  className = "",
  imgClassName = "",
  intervalMs = 3000,
  pauseOnHover = true,
  showIndicators = true,
  activeIndex,
  onActiveIndexChange,
}: ProductImageSlideshowProps) {
  const list = useMemo(() => normalizeProductImages(image, images), [image, images]);
  const [internalIndex, setInternalIndex] = useState(0);
  const [paused, setPaused] = useState(false);

  const currentIdx = activeIndex !== undefined ? activeIndex % Math.max(list.length, 1) : internalIndex % Math.max(list.length, 1);

  const updateIndex = (next: number) => {
    if (activeIndex === undefined) {
      setInternalIndex(next);
    }
    onActiveIndexChange?.(next);
  };

  useEffect(() => {
    if (activeIndex === undefined) {
      setInternalIndex(0);
    }
  }, [list.length, image, activeIndex]);

  useEffect(() => {
    if (list.length <= 1 || paused) return;
    const timer = setInterval(() => {
      const next = (currentIdx + 1) % list.length;
      updateIndex(next);
    }, intervalMs);
    return () => clearInterval(timer);
  }, [list.length, paused, intervalMs, currentIdx]);

  if (list.length === 0) {
    return (
      <div className={`bg-muted flex items-center justify-center text-xs text-muted-foreground ${className}`}>
        Chưa có ảnh
      </div>
    );
  }

  return (
    <div
      className={`relative overflow-hidden ${className}`}
      onMouseEnter={pauseOnHover ? () => setPaused(true) : undefined}
      onMouseLeave={pauseOnHover ? () => setPaused(false) : undefined}
    >
      {list.map((src, idx) => (
        <img
          key={`${src}-${idx}`}
          src={src}
          alt={idx === 0 ? alt : `${alt} (${idx + 1})`}
          className={`absolute inset-0 w-full h-full object-cover transition-opacity duration-500 ${
            idx === currentIdx ? "opacity-100" : "opacity-0 pointer-events-none"
          } ${imgClassName}`}
        />
      ))}

      {showIndicators && list.length > 1 && (
        <div className="absolute bottom-2 left-1/2 -translate-x-1/2 z-10 flex items-center gap-1 bg-black/35 backdrop-blur-xs px-2 py-1 rounded-full">
          {list.map((_, idx) => (
            <button
              key={idx}
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                updateIndex(idx);
              }}
              aria-label={`Xem ảnh ${idx + 1}`}
              className={`h-1.5 rounded-full transition-all ${
                idx === currentIdx ? "w-3.5 bg-white" : "w-1.5 bg-white/55 hover:bg-white/80"
              }`}
            />
          ))}
        </div>
      )}
    </div>
  );
}



export function fmt(n: number) {
  return n.toLocaleString("vi-VN") + "đ";
}

export function formatVariantLabel(size?: string | null, color?: string | null): string {
  const cleanSize = size?.trim() || "—";
  const cleanColor = color?.trim();
  if (cleanColor && cleanColor !== "Mặc định") {
    return `Size ${cleanSize} · Màu ${cleanColor}`;
  }
  return `Size ${cleanSize}`;
}
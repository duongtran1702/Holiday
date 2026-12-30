import { PermSet } from "../types/index";

export function countPerms(perms: PermSet) {
  return Object.values(perms).reduce((s, m) => s + Object.values(m).filter(Boolean).length, 0);
}

export function resolveSafeRedirect(state: unknown, fallback = "/b2c"): string {
  const from = (state as { from?: unknown } | null)?.from;
  return typeof from === "string" && from.startsWith("/") && !from.startsWith("//") ? from : fallback;
}

export function extractCooldownSeconds(message?: string): number | null {
  if (!message) return null;
  const match = message.match(/Vui lòng đợi\s+(\d+)\s+giây/i);
  return match ? Math.max(1, Number(match[1])) : null;
}

import { callApi } from "../../../core/utils/callApi";
import { ApiResponse, CartItem } from "../../../core/types";

export interface WishlistItemDto {
  id: string;
  productId: string;
  productName: string;
  category?: string;
  image?: string;
  status?: string;
  size: string;
  color: string;
  availableStock: number;
  inStock: boolean;
  originalPrice: number;
  salePrice?: number | null;
  currentPrice: number;
  discountPercent: number;
  priceAtSave: number;
  priceDropped: boolean;
  priceDropAmount: number;
  notifyStock: boolean;
  notifyPrice: boolean;
  lastStockNotifiedAt?: string | null;
  createdAt: string;
  availableSizes?: string[];
  availableColors?: string[];
  stock?: Record<string, number>;
}

export interface WishlistUpsertPayload {
  productId: string;
  size?: string;
  color?: string;
  notifyStock?: boolean;
  notifyPrice?: boolean;
}

export const CART_STORAGE_KEY = "holiday_b2c_cart";

export function readStoredCart(): CartItem[] {
  try {
    const raw = localStorage.getItem(CART_STORAGE_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export function writeStoredCart(items: CartItem[]): void {
  try {
    localStorage.setItem(CART_STORAGE_KEY, JSON.stringify(items));
  } catch {
    // Bỏ qua lỗi quota localStorage
  }
}

export function appendToStoredCart(item: CartItem): CartItem[] {
  const current = readStoredCart();
  const idx = current.findIndex(
    (i) => i.productId === item.productId && i.size === item.size && i.color === item.color
  );
  const next =
    idx >= 0
      ? current.map((i, n) => (n === idx ? { ...i, qty: i.qty + item.qty } : i))
      : [...current, item];
  writeStoredCart(next);
  return next;
}

export const wishlistApi = {
  getAll: () => callApi<ApiResponse<WishlistItemDto[]>>("/wishlist", "GET"),
  getCount: () => callApi<ApiResponse<{ count: number }>>("/wishlist/count", "GET"),
  upsert: (payload: WishlistUpsertPayload) => callApi<ApiResponse<WishlistItemDto>>("/wishlist", "POST", payload),
  updateAlerts: (id: string, alerts: { notifyStock?: boolean; notifyPrice?: boolean }) =>
    callApi<ApiResponse<WishlistItemDto>>(`/wishlist/${id}/alerts`, "PATCH", alerts),
  remove: (id: string) => callApi<ApiResponse<void>>(`/wishlist/${id}`, "DELETE"),
};

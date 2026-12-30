import { callApi, uploadMediaFile } from "../../../core/utils/callApi";
import { ApiResponse, PageResponse } from "../../../core/types";

export interface SizeChartDto {
  id?: string;
  size: string;
  chestMin?: number | null;
  chestMax?: number | null;
  waistMin?: number | null;
  waistMax?: number | null;
  hipMin?: number | null;
  hipMax?: number | null;
  heightMin?: number | null;
  heightMax?: number | null;
  weightMin?: number | null;
  weightMax?: number | null;
}

export interface ProductDto {
  id: string;
  name: string;
  category: string;
  categories?: string[];
  price: number;
  salePrice?: number | null;
  discountPercent?: number;
  material?: string | null;
  rating: number;
  reviews: number;
  image: string;
  images?: string[];
  badge: string;
  badges?: string[];
  status?: string;
  availableFrom?: string;
  colors: string[];
  sizes: string[];
  stock: Record<string, number>;
  sizeCharts?: SizeChartDto[];
}

export type CreateProductDto = Omit<ProductDto, "id" | "rating" | "reviews" | "discountPercent"> & {
  rating?: number;
  reviews?: number;
};

export interface ProductPricing {
  hasSale: boolean;
  originalPrice: number;
  effectivePrice: number;
  discountPercent: number;
}

export const STANDARD_SIZES = ["S", "M", "L", "XL"] as const;
export const STANDARD_CATEGORIES = ["Áo", "Áo Khoác", "Quần", "Đầm/Váy"] as const;
export const STANDARD_BADGES = [
  "Bán chạy",
  "Mới",
  "Hot",
  "Best Seller",
  "Ưa chuộng",
  "Premium",
  "Thanh lịch",
  "Công sở",
] as const;

export function parseTagList(list?: string[], commaSeparated?: string | null): string[] {
  const unique = new Set<string>();
  const source = list && list.length > 0 ? list : commaSeparated ? commaSeparated.split(",") : [];
  for (const item of source) {
    for (const part of String(item || "").split(",")) {
      const trimmed = part.trim();
      if (trimmed) unique.add(trimmed);
    }
  }
  return Array.from(unique);
}

export function getProductCategories(product: Pick<ProductDto, "category" | "categories">): string[] {
  return parseTagList(product?.categories, product?.category);
}

export function getProductBadges(product: Pick<ProductDto, "badge" | "badges">): string[] {
  return parseTagList(product?.badges, product?.badge);
}
const SIZE_ORDER = new Map<string, number>(
  ["XS", "S", "M", "L", "XL", "XXL", "FREE SIZE", "FREESIZE"].map((s, idx) => [s, idx])
);

export function sortSizes(sizes?: string[]): string[] {
  if (!sizes || sizes.length === 0) return [];
  return Array.from(new Set(sizes.map((s) => s.trim()).filter(Boolean))).sort((a, b) => {
    const rankA = SIZE_ORDER.get(a.toUpperCase()) ?? 100;
    const rankB = SIZE_ORDER.get(b.toUpperCase()) ?? 100;
    if (rankA !== rankB) return rankA - rankB;
    return a.localeCompare(b, "vi");
  });
}

export function getVariantStock(
  product: Pick<ProductDto, "stock">,
  size?: string,
  color?: string
): number {
  const stock = product?.stock || {};
  const s = (size || "").trim();
  const c = (color || "").trim();
  if (!s) return 0;
  if (c) {
    const composite = `${s}-${c}`;
    if (composite in stock) return Number(stock[composite]) || 0;
  }
  if (s in stock) return Number(stock[s]) || 0;
  let legacySum = 0;
  let matched = false;
  const prefix = `${s}-`;
  for (const [k, v] of Object.entries(stock)) {
    if (k.startsWith(prefix)) {
      legacySum += Number(v) || 0;
      matched = true;
    }
  }
  return matched ? legacySum : 0;
}

export function getTotalProductStock(product: Pick<ProductDto, "stock">): number {
  return Object.values(product?.stock || {}).reduce((sum, qty) => sum + (Number(qty) || 0), 0);
}

export function getDefaultSelectedSize(product: Pick<ProductDto, "sizes" | "stock">): string {
  const sorted = sortSizes(product?.sizes);
  if (sorted.length === 0) return "M";
  if (sorted.includes("M") && getVariantStock(product, "M") > 0) return "M";
  const firstInStock = sorted.find((s) => getVariantStock(product, s) > 0);
  return firstInStock ?? sorted[0];
}

export function getProductPricing(price?: number | null, salePrice?: number | null): ProductPricing {
  const originalPrice = typeof price === "number" && Number.isFinite(price) ? price : 0;
  const validSale =
    typeof salePrice === "number" &&
    Number.isFinite(salePrice) &&
    salePrice > 0 &&
    salePrice < originalPrice;
  if (!validSale) {
    return { hasSale: false, originalPrice, effectivePrice: originalPrice, discountPercent: 0 };
  }
  const discountPercent = Math.max(1, Math.round(((originalPrice - salePrice) / originalPrice) * 100));
  return { hasSale: true, originalPrice, effectivePrice: salePrice, discountPercent };
}

export interface CursorPageResponse<T> {
  items: T[];
  nextCursor: string | null;
  hasNext: boolean;
  limit: number;
}

export interface LowStockVariantDto {
  variantId: string;
  productId: string;
  productName: string;
  sku: string;
  size: string;
  color: string;
  quantity: number;
  lowStockThreshold: number;
}

export interface CatalogStockMovementDto {
  id: string;
  variantId: string;
  delta: number;
  reason: string;
  refType: string;
  refId: string;
  actorId?: string;
  createdAt: string;
}

export const productService = {
  getProductsCursor: (params?: { cursor?: string | null; limit?: number; search?: string; category?: string; sort?: string }) => {
    const queryParams = new URLSearchParams();
    if (params?.cursor) queryParams.append("cursor", params.cursor);
    if (params?.limit !== undefined) queryParams.append("limit", Math.min(params.limit, 48).toString());
    if (params?.search) queryParams.append("search", params.search);
    if (params?.category) queryParams.append("category", params.category);
    if (params?.sort) queryParams.append("sort", params.sort);
    return callApi<ApiResponse<CursorPageResponse<ProductDto>>>(`/products/cursor?${queryParams.toString()}`, "GET");
  },

  getAllProducts: () => callApi<ApiResponse<ProductDto[]>>("/products/all", "GET"),

  getProductById: (id: string) => callApi<ApiResponse<ProductDto>>(`/products/${id}`, "GET"),

  createProduct: (data: CreateProductDto) => callApi<ApiResponse<ProductDto>>("/products", "POST", data),

  updateProduct: (id: string, data: CreateProductDto) =>
    callApi<ApiResponse<ProductDto>>(`/products/${id}`, "PUT", data),

  deleteProduct: (id: string) => callApi<ApiResponse<void>>(`/products/${id}`, "DELETE"),

  getSizeChart: (productId: string) =>
    callApi<ApiResponse<SizeChartDto[]>>(`/products/${productId}/size-chart`, "GET"),

  upsertSizeChart: (productId: string, rows: SizeChartDto[]) =>
    callApi<ApiResponse<SizeChartDto[]>>(`/products/${productId}/size-chart`, "PUT", rows),

  getLowStockVariants: () =>
    callApi<ApiResponse<LowStockVariantDto[]>>("/admin/inventory/low-stock", "GET"),

  getStockMovements: (params?: { variantId?: string; page?: number; size?: number }) => {
    const q = new URLSearchParams();
    q.set("page", String(params?.page ?? 0));
    q.set("size", String(params?.size ?? 25));
    if (params?.variantId) q.set("variantId", params.variantId);
    return callApi<ApiResponse<PageResponse<CatalogStockMovementDto>>>(`/admin/inventory/movements?${q.toString()}`, "GET");
  },

  adjustVariantStock: (variantId: string, payload: { delta?: number; quantity?: number; reason?: string }) =>
    callApi<ApiResponse<LowStockVariantDto>>(`/admin/variants/${variantId}/stock`, "PATCH", payload),

  uploadImage: uploadMediaFile,
};

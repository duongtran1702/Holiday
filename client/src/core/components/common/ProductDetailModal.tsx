import { useState, useEffect, useMemo } from "react";
import { X, ShoppingCart, ShieldCheck, Truck, RefreshCw, Ruler, Loader2, Heart, Bell, Check } from "lucide-react";
import {
  getDefaultSelectedSize,
  getProductBadges,
  getProductCategories,
  getProductPricing,
  getVariantStock,
  ProductDto,
  productService,
  SizeChartDto,
  sortSizes,
  STANDARD_SIZES,
} from "../../../features/products/services/productService";
import { fmt } from "../../utils/format";
import { StarRating } from "./StarRating";
import { ProductImageSlideshow, normalizeProductImages } from "./ProductImageSlideshow";
import { CartItem } from "../../types";

export function ProductDetailModal({
  product,
  onClose,
  onAdd,
  initialSize,
  findWishlistItem,
  onToggleWishlist,
  onToggleRestockAlert,
}: {
  product: ProductDto | null;
  onClose: () => void;
  onAdd: (item: CartItem) => void;
  initialColor?: string;
  initialSize?: string;
  findWishlistItem?: (productId: string, size: string, color: string) => { id: string; notifyStock: boolean } | undefined;
  onToggleWishlist?: (product: ProductDto, size: string, color: string) => void;
  onToggleRestockAlert?: (product: ProductDto, size: string, color: string) => void;
}) {
  const [selSize, setSelSize] = useState("");
  const [qty, setQty] = useState(1);
  const [activeImageIdx, setActiveImageIdx] = useState(0);

  const [detailTab, setDetailTab] = useState<"choose" | "size-chart">("choose");
  const [sizeCharts, setSizeCharts] = useState<SizeChartDto[]>([]);
  const [loadingCharts, setLoadingCharts] = useState(false);

  const sortedSizes = useMemo(
    () => (product?.sizes && product.sizes.length > 0 ? sortSizes(product.sizes) : [...STANDARD_SIZES]),
    [product]
  );

  useEffect(() => {
    if (!product) return;
    setSelSize(
      initialSize && sortedSizes.includes(initialSize)
        ? initialSize
        : getDefaultSelectedSize({ sizes: sortedSizes, stock: product.stock })
    );
    setQty(1);
    setActiveImageIdx(0);
    setDetailTab("choose");

    if (product.sizeCharts && product.sizeCharts.length > 0) {
      setSizeCharts(product.sizeCharts);
    } else {
      setLoadingCharts(true);
      productService
        .getSizeChart(product.id)
        .then((res) => setSizeCharts(res.data || []))
        .catch(() => setSizeCharts([]))
        .finally(() => setLoadingCharts(false));
    }
  }, [product, initialSize, sortedSizes]);

  if (!product) return null;

  const inStock = getVariantStock(product, selSize);
  const pricing = getProductPricing(product.price, product.salePrice);
  const discountPct = product.discountPercent && product.discountPercent > 0 ? product.discountPercent : pricing.discountPercent;
  const savedWishlist = findWishlistItem?.(product.id, selSize || "", "");

  const handleAdd = () => {
    onAdd({
      productId: product.id,
      name: product.name,
      price: pricing.effectivePrice,
      image: product.image,
      color: "",
      size: selSize,
      qty,
      maxStock: inStock,
    });
    onClose();
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
      role="dialog"
      aria-modal="true"
      aria-labelledby="product-detail-title"
      onClick={onClose}
    >
      <div
        className="bg-card text-card-foreground w-full max-w-4xl max-h-[90vh] overflow-hidden rounded-2xl shadow-2xl flex flex-col md:flex-row relative border border-border"
        onClick={(e) => e.stopPropagation()}
      >
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng chi tiết sản phẩm"
          className="absolute top-3.5 right-3.5 z-20 p-2 bg-card/85 hover:bg-muted rounded-full transition-colors border border-border"
        >
          <X size={18} />
        </button>

        <div className="w-full md:w-5/12 bg-muted p-6 flex flex-col items-center justify-center gap-3 min-h-[260px] shrink-0">
          <ProductImageSlideshow
            image={product.image}
            images={product.images}
            alt={product.name}
            activeIndex={activeImageIdx}
            onActiveIndexChange={setActiveImageIdx}
            className="w-full max-w-sm rounded-xl shadow-lg aspect-[3/4]"
          />
          {(() => {
            const gallery = normalizeProductImages(product.image, product.images);
            if (gallery.length <= 1) return null;
            return (
              <div className="flex items-center gap-2 overflow-x-auto max-w-sm py-1">
                {gallery.map((src, idx) => (
                  <button
                    key={`${src}-${idx}`}
                    type="button"
                    onClick={() => setActiveImageIdx(idx)}
                    aria-label={`Chọn ảnh ${idx + 1}`}
                    className={`w-12 h-14 rounded-lg overflow-hidden border-2 shrink-0 transition-all ${
                      activeImageIdx % gallery.length === idx
                        ? "border-accent scale-105 shadow-xs"
                        : "border-transparent opacity-65 hover:opacity-100"
                    }`}
                  >
                    <img src={src} alt={`${product.name} ${idx + 1}`} className="w-full h-full object-cover" />
                  </button>
                ))}
              </div>
            );
          })()}
        </div>

        <div className="w-full md:w-7/12 flex flex-col max-h-[90vh]">
          <div className="flex-1 overflow-y-auto p-6 md:p-7 space-y-5">
            <div className="border-b border-border pb-4">
              <div className="flex items-center flex-wrap gap-1.5 mb-1.5">
                <p className="text-xs font-semibold tracking-widest text-muted-foreground uppercase">
                  {getProductCategories(product).join(" · ") || "Sản phẩm"}
                </p>
                {getProductBadges(product).map((b) => (
                  <span
                    key={b}
                    className="text-[10px] font-semibold px-2 py-0.5 rounded-full bg-accent/15 text-accent"
                  >
                    {b}
                  </span>
                ))}
              </div>
              <h2 id="product-detail-title" className="text-3xl font-bold mb-2 pr-8">
                {product.name}
              </h2>
              <div className="flex items-center justify-between flex-wrap gap-2">
                <div className="flex items-center gap-2.5">
                  <StarRating rating={product.rating} />
                  <span className="text-xs text-muted-foreground">({product.reviews} đánh giá)</span>
                </div>
                {pricing.hasSale ? (
                  <div className="flex items-baseline gap-2.5 flex-wrap">
                    <span style={{ fontFamily: "var(--font-display)" }} className="text-2xl font-bold text-red-600">
                      {fmt(pricing.effectivePrice)}
                    </span>
                    <span className="text-sm text-muted-foreground line-through">
                      {fmt(pricing.originalPrice)}
                    </span>
                    <span className="text-xs font-bold bg-red-100 text-red-700 px-2 py-0.5 rounded-full">
                      -{discountPct}%
                    </span>
                  </div>
                ) : (
                  <p style={{ fontFamily: "var(--font-display)" }} className="text-2xl font-bold text-accent">
                    {fmt(pricing.originalPrice)}
                  </p>
                )}
              </div>
            </div>

            {/* Sub-tabs inside Product Detail */}
            <div className="flex gap-1 bg-muted p-1 rounded-xl">
              {[
                { key: "choose", label: "Chọn phân loại" },
                { key: "size-chart", icon: Ruler, label: `Bảng size (${sizeCharts.length})` },
              ].map((t) => (
                <button
                  key={t.key}
                  type="button"
                  onClick={() => setDetailTab(t.key as any)}
                  className={`flex-1 inline-flex items-center justify-center gap-1.5 py-2 px-2.5 rounded-lg text-xs font-medium transition-colors ${
                    detailTab === t.key ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
                  }`}
                >
                  {t.icon && <t.icon size={13} />}
                  {t.label}
                </button>
              ))}
            </div>

            {detailTab === "choose" && (
              <div className="space-y-4">
                <div>
                  <div className="flex items-center justify-between mb-2">
                    <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                      Kích cỡ: <span className="text-foreground">{selSize || "—"}</span>
                    </p>
                    <button
                      type="button"
                      onClick={() => setDetailTab("size-chart")}
                      className="text-xs text-accent hover:underline inline-flex items-center gap-1 font-medium"
                    >
                      <Ruler size={12} /> Xem bảng size
                    </button>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {sortedSizes.map((s) => {
                      const stock = getVariantStock(product, s);
                      const outOfStock = stock === 0;
                      return (
                        <button
                          key={s}
                          type="button"
                          onClick={() => {
                            setSelSize(s);
                            setQty(1);
                          }}
                          title={outOfStock ? `Size ${s} đang hết hàng — bấm để bật báo khi có hàng` : `Còn ${stock}`}
                          className={`min-w-[3.25rem] px-3.5 py-2 rounded-lg border text-xs font-semibold transition-all ${
                            selSize === s
                              ? "border-primary bg-primary text-primary-foreground"
                              : "border-border hover:border-primary/50"
                          } ${outOfStock ? "opacity-60 bg-muted/70 line-through" : ""}`}
                        >
                          {s}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="flex items-center justify-between pt-1">
                  <p className="text-xs text-muted-foreground">
                    Tình trạng:{" "}
                    <span className={`font-semibold ${inStock > 0 ? "text-emerald-600" : "text-destructive"}`}>
                      {inStock > 0 ? `Còn ${inStock} sản phẩm` : "Hết hàng"}
                    </span>
                  </p>
                  {inStock > 0 && (
                    <div className="flex items-center gap-2">
                      <span className="text-xs text-muted-foreground">Số lượng:</span>
                      <div className="flex items-center border border-border rounded-lg overflow-hidden">
                        <button type="button" onClick={() => setQty(Math.max(1, qty - 1))} className="px-2.5 py-1 hover:bg-muted text-sm">
                          -
                        </button>
                        <span className="px-3 py-1 text-xs font-mono font-semibold border-x border-border">{qty}</span>
                        <button type="button" onClick={() => setQty(Math.min(inStock, qty + 1))} className="px-2.5 py-1 hover:bg-muted text-sm">
                          +
                        </button>
                      </div>
                    </div>
                  )}
                </div>

                <div className="grid grid-cols-3 gap-2 pt-3 border-t border-border">
                  <div className="flex flex-col items-center text-center gap-1">
                    <ShieldCheck size={18} className="text-accent" />
                    <span className="text-[10px] text-muted-foreground uppercase">Hàng chính hãng</span>
                  </div>
                  <div className="flex flex-col items-center text-center gap-1">
                    <Truck size={18} className="text-accent" />
                    <span className="text-[10px] text-muted-foreground uppercase">Giao nhanh 24h</span>
                  </div>
                  <div className="flex flex-col items-center text-center gap-1">
                    <RefreshCw size={18} className="text-accent" />
                    <span className="text-[10px] text-muted-foreground uppercase">Đổi trả 7 ngày</span>
                  </div>
                </div>
              </div>
            )}

            {detailTab === "size-chart" && (
              <div className="space-y-3">
                {loadingCharts ? (
                  <div className="py-10 text-center"><Loader2 className="animate-spin mx-auto text-accent" /></div>
                ) : sizeCharts.length === 0 ? (
                  <div className="p-6 rounded-xl border border-border text-center text-xs text-muted-foreground">
                    Sản phẩm này chưa có bảng thông số chi tiết.
                  </div>
                ) : (
                  <div className="border border-border rounded-xl overflow-x-auto">
                    <table className="w-full text-xs">
                      <thead className="bg-muted text-muted-foreground">
                        <tr>
                          {["Size", "Cao (cm)", "Nặng (kg)", "Ngực (cm)", "Eo (cm)", "Hông (cm)"].map((h) => (
                            <th key={h} className="px-3 py-2 text-left font-semibold whitespace-nowrap">{h}</th>
                          ))}
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-border font-mono">
                        {sizeCharts.map((row) => (
                          <tr key={row.size} className={selSize === row.size ? "bg-accent/10 font-semibold" : ""}>
                            <td className="px-3 py-2 font-sans font-bold">{row.size}</td>
                            <td className="px-3 py-2">{row.heightMin && row.heightMax ? `${row.heightMin}-${row.heightMax}` : "—"}</td>
                            <td className="px-3 py-2">{row.weightMin && row.weightMax ? `${row.weightMin}-${row.weightMax}` : "—"}</td>
                            <td className="px-3 py-2">{row.chestMin && row.chestMax ? `${row.chestMin}-${row.chestMax}` : "—"}</td>
                            <td className="px-3 py-2">{row.waistMin && row.waistMax ? `${row.waistMin}-${row.waistMax}` : "—"}</td>
                            <td className="px-3 py-2">{row.hipMin && row.hipMax ? `${row.hipMin}-${row.hipMax}` : "—"}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            )}
          </div>

          {/* Sticky Bottom Purchase Bar */}
          <div className="sticky bottom-0 z-10 sticky-glass-card border-t border-border px-6 py-4 flex items-center justify-between gap-3">
            <div className="min-w-0">
              <p className="text-[11px] text-muted-foreground truncate">
                Size <strong>{selSize || "—"}</strong>
              </p>
              <p className="text-sm font-bold text-accent font-mono">{fmt(pricing.effectivePrice * qty)}</p>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              {onToggleWishlist && (
                <button
                  type="button"
                  onClick={() => onToggleWishlist(product, selSize || "", "")}
                  aria-label={savedWishlist ? "Bỏ khỏi yêu thích" : "Lưu vào yêu thích"}
                  title={savedWishlist ? "Bỏ khỏi yêu thích" : "Lưu size này vào yêu thích"}
                  className={`p-3 rounded-xl border transition-colors ${
                    savedWishlist
                      ? "border-red-300 bg-red-50 text-red-600"
                      : "border-border bg-card hover:border-red-300 hover:text-red-500"
                  }`}
                >
                  <Heart size={16} className={savedWishlist ? "fill-current" : ""} />
                </button>
              )}
              {inStock > 0 ? (
                <button
                  type="button"
                  onClick={handleAdd}
                  className="bg-primary text-primary-foreground px-6 py-3 rounded-xl text-sm font-semibold inline-flex items-center gap-2 hover:opacity-90 transition-all shrink-0"
                >
                  <ShoppingCart size={16} />
                  Thêm vào giỏ
                </button>
              ) : onToggleRestockAlert ? (
                <button
                  type="button"
                  onClick={() => onToggleRestockAlert(product, selSize || "", "")}
                  className={`px-5 py-3 rounded-xl text-sm font-semibold inline-flex items-center gap-2 transition-all shrink-0 ${
                    savedWishlist?.notifyStock
                      ? "bg-emerald-600 text-white hover:bg-emerald-700"
                      : "bg-accent text-accent-foreground hover:opacity-90"
                  }`}
                >
                  {savedWishlist?.notifyStock ? <Check size={16} /> : <Bell size={16} />}
                  {savedWishlist?.notifyStock
                    ? `Đã bật báo có size ${selSize || "này"}`
                    : `Báo tôi khi có size ${selSize || "này"}`}
                </button>
              ) : (
                <button
                  type="button"
                  disabled
                  className="bg-primary text-primary-foreground px-6 py-3 rounded-xl text-sm font-semibold inline-flex items-center gap-2 opacity-45 shrink-0"
                >
                  <ShoppingCart size={16} />
                  Hết hàng
                </button>
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

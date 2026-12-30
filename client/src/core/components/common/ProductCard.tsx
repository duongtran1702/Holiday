import { useEffect, useMemo, useState } from "react";
import { Heart, ShoppingCart } from "lucide-react";
import { fmt } from "../../utils/format";
import {
  ProductDto,
  STANDARD_SIZES,
  getDefaultSelectedSize,
  getProductBadges,
  getProductCategories,
  getProductPricing,
  getTotalProductStock,
  getVariantStock,
  sortSizes,
} from "../../../features/products/services/productService";
import { ProductImageSlideshow } from "./ProductImageSlideshow";
import { StarRating } from "./StarRating";

export function ProductCard({
  product,
  onAdd,
  onClick,
  findWishlistItem,
  onToggleWishlist,
}: {
  product: ProductDto;
  onAdd: (item: any) => void;
  onClick?: (p: ProductDto) => void;
  findWishlistItem?: (productId: string, size: string, color: string) => unknown;
  onToggleWishlist?: (product: ProductDto, size: string, color: string) => void;
}) {
  const sizes = useMemo(
    () => (product.sizes && product.sizes.length > 0 ? sortSizes(product.sizes) : [...STANDARD_SIZES]),
    [product.sizes]
  );
  const [selSize, setSelSize] = useState(() => getDefaultSelectedSize({ sizes, stock: product.stock }));

  useEffect(() => {
    if (!sizes.includes(selSize)) {
      setSelSize(getDefaultSelectedSize({ sizes, stock: product.stock }));
    }
  }, [sizes, selSize, product.stock]);

  const categoriesText = getProductCategories(product).join(" · ");
  const badges = getProductBadges(product);
  const inStock = getVariantStock(product, selSize);
  const totalStock = getTotalProductStock(product);
  const isWishlisted = Boolean(findWishlistItem?.(product.id, selSize || "", ""));
  const pricing = getProductPricing(product.price, product.salePrice);
  const discountPct = product.discountPercent && product.discountPercent > 0 ? product.discountPercent : pricing.discountPercent;
  return (
    <div className="group bg-card border border-border rounded-xl overflow-hidden hover:shadow-lg hover:-translate-y-0.5 transition-all duration-300">
      <div className="relative overflow-hidden aspect-[3/4] bg-muted cursor-pointer" onClick={() => onClick && onClick(product)}>
        <ProductImageSlideshow
          image={product.image}
          images={product.images}
          alt={product.name}
          className="w-full h-full"
          imgClassName="group-hover:scale-105 transition-transform duration-500"
        />
        {badges.length > 0 && (
          <div className="absolute top-2.5 left-2.5 right-14 z-10 flex flex-wrap gap-1">
            {badges.map((badgeLabel) => (
              <span
                key={badgeLabel}
                className="bg-accent text-white text-xs font-medium px-2 py-0.5 rounded-full shadow-xs"
              >
                {badgeLabel}
              </span>
            ))}
          </div>
        )}
        {pricing.hasSale && (
          <span className="absolute top-2.5 right-2.5 bg-red-600 text-white text-xs font-bold px-2 py-0.5 rounded-full shadow-xs">
            -{discountPct}%
          </span>
        )}
        {totalStock === 0 && <div className="absolute inset-0 bg-black/40 flex items-center justify-center"><span className="text-white text-sm font-medium bg-black/60 px-3 py-1 rounded-full">Hết hàng</span></div>}
        {onToggleWishlist && (
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onToggleWishlist(product, selSize || "", "");
            }}
            aria-label={isWishlisted ? "Bỏ khỏi yêu thích" : "Lưu vào yêu thích"}
            title={isWishlisted ? "Bỏ khỏi yêu thích" : "Lưu size này vào yêu thích"}
            className={`absolute bottom-2.5 right-2.5 z-10 w-8 h-8 rounded-full flex items-center justify-center shadow-md backdrop-blur-sm transition-all ${
              isWishlisted
                ? "bg-red-500 text-white"
                : "bg-white/90 text-foreground hover:bg-white hover:text-red-500"
            }`}
          >
            <Heart size={15} className={isWishlisted ? "fill-current" : ""} />
          </button>
        )}
      </div>
      <div className="p-3.5">
        <p className="text-xs text-muted-foreground uppercase tracking-wider mb-0.5 truncate" title={categoriesText}>
          {categoriesText || "Sản phẩm"}
        </p>
        <h3 style={{ fontFamily: "'Playfair Display', serif" }} className="font-semibold text-sm leading-snug mb-1.5 cursor-pointer hover:text-accent transition-colors" onClick={() => onClick && onClick(product)}>{product.name}</h3>
        <div className="flex items-center gap-1.5 mb-2.5"><StarRating rating={product.rating} /><span className="text-xs text-muted-foreground">({product.reviews})</span></div>
        <div className="flex flex-wrap gap-1.5 mb-3">
          {sizes.map((s) => {
            const qty = getVariantStock(product, s);
            return (
              <button
                key={s}
                type="button"
                onClick={() => setSelSize(s)}
                title={qty > 0 ? `Còn ${qty}` : `Size ${s} hết hàng`}
                className={`text-xs px-2.5 py-0.5 rounded border font-medium transition-colors ${
                  selSize === s
                    ? "border-primary bg-primary text-primary-foreground"
                    : "border-border hover:border-primary/40"
                } ${qty <= 0 ? "opacity-50 line-through" : ""}`}
              >
                {s}
              </button>
            );
          })}
        </div>
        <div className="flex items-center justify-between gap-2">
          <div className="min-w-0">
            {pricing.hasSale ? (
              <div className="flex items-baseline gap-1.5 flex-wrap">
                <span style={{ fontFamily: "'Playfair Display', serif" }} className="text-base font-bold text-red-600">
                  {fmt(pricing.effectivePrice)}
                </span>
                <span className="text-xs text-muted-foreground line-through">
                  {fmt(pricing.originalPrice)}
                </span>
              </div>
            ) : (
              <span style={{ fontFamily: "'Playfair Display', serif" }} className="text-base font-bold text-accent">
                {fmt(pricing.originalPrice)}
              </span>
            )}
            <p className="text-xs text-muted-foreground">{inStock > 0 ? `Còn ${inStock}` : `Hết size ${selSize}`}</p>
          </div>
          <button disabled={inStock === 0} onClick={() => onAdd({ productId: product.id, size: selSize, color: "", qty: 1, maxStock: inStock, price: pricing.effectivePrice, name: product.name, image: product.image })}
            className="flex items-center gap-1 bg-primary text-primary-foreground text-xs px-3 py-2 rounded-lg hover:bg-primary/90 transition-colors disabled:opacity-40 disabled:cursor-not-allowed">
            <ShoppingCart size={12} /> Thêm
          </button>
        </div>
      </div>
    </div>
  );
}
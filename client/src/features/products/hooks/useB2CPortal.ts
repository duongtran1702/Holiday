import { useState, useEffect, useMemo } from "react";
import { toast } from "sonner";
import { getProductCategories, getVariantStock, productService, ProductDto, STANDARD_CATEGORIES } from "../services/productService";
import { CartItem } from "../../../core/types";
import { readStoredCart, writeStoredCart } from "../../wishlist";

export const useB2CPortal = () => {
  const [products, setProducts] = useState<ProductDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [cart, setCart] = useState<CartItem[]>(() => readStoredCart());
  const [cartOpen, setCartOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [checkoutOpen, setCheckoutOpen] = useState(false);
  const [offersOpen, setOffersOpen] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);

  const [search, setSearch] = useState("");
  const [category, setCategory] = useState("Tất cả");
  const [sortBy, setSortBy] = useState("Mới nhất");
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [hasMore, setHasMore] = useState(true);
  const [selectedProduct, setSelectedProduct] = useState<ProductDto | null>(null);
  const [knownCategories, setKnownCategories] = useState<string[]>([...STANDARD_CATEGORIES]);

  const categories = useMemo(() => ["Tất cả", ...knownCategories], [knownCategories]);

  const fetchProducts = (isLoadMore = false, cursorOverride?: string | null) => {
    if (!isLoadMore) setLoading(true);
    const activeCursor = isLoadMore ? cursorOverride ?? nextCursor : null;

    productService
      .getProductsCursor({
        cursor: activeCursor,
        limit: 12,
        search: search.trim() || undefined,
        category: category !== "Tất cả" ? category : undefined,
        sort: sortBy,
      })
      .then((res) => {
        if (res.data) {
          const items = res.data.items;
          const discovered = items.flatMap((p) => getProductCategories(p));
          if (discovered.length > 0) {
            setKnownCategories((prev) => Array.from(new Set([...prev, ...discovered])));
          }
          if (isLoadMore) {
            setProducts((prev) => [...prev, ...items]);
          } else {
            setProducts(items);
          }
          setNextCursor(res.data.nextCursor);
          setHasMore(Boolean(res.data.hasNext));
        }
      })
      .catch(console.error)
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    const timer = setTimeout(() => {
      setNextCursor(null);
      fetchProducts(false, null);
    }, 300);
    return () => clearTimeout(timer);
  }, [search, category, sortBy]);

  useEffect(() => {
    writeStoredCart(cart);
  }, [cart]);

  const loadMore = () => {
    if (hasMore && !loading && nextCursor) {
      fetchProducts(true, nextCursor);
    }
  };

  const filtered = products;

  const resolveCartItemMaxStock = (item: Pick<CartItem, "productId" | "size" | "maxStock">): number | undefined => {
    const product = products.find((p) => p.id === item.productId);
    if (product) {
      return getVariantStock(product, item.size);
    }
    return item.maxStock;
  };

  const addToCart = (item: CartItem) => {
    const stockLimit = resolveCartItemMaxStock(item);
    setCart((prev) => {
      const idx = prev.findIndex(
        (i) =>
          i.productId === item.productId &&
          i.size === item.size &&
          (i.color || "") === (item.color || "")
      );
      if (idx >= 0) {
        const currentQty = prev[idx].qty;
        const targetQty = currentQty + item.qty;
        if (typeof stockLimit === "number" && stockLimit >= 0 && targetQty > stockLimit) {
          toast.warning(`Size ${item.size || "này"} chỉ còn tối đa ${stockLimit} sản phẩm trong kho`);
          return prev.map((i, n) =>
            n === idx ? { ...i, qty: Math.max(1, stockLimit), maxStock: stockLimit } : i
          );
        }
        return prev.map((i, n) =>
          n === idx ? { ...i, qty: targetQty, maxStock: stockLimit ?? i.maxStock } : i
        );
      }
      const clampedQty =
        typeof stockLimit === "number" && stockLimit > 0 ? Math.min(item.qty, stockLimit) : item.qty;
      return [...prev, { ...item, qty: clampedQty, maxStock: stockLimit ?? item.maxStock }];
    });
    setCartOpen(true);
  };

  const cartCount = cart.reduce((s, i) => s + i.qty, 0);

  return {
    products,
    loading,
    cart,
    setCart,
    cartOpen,
    setCartOpen,
    profileOpen,
    setProfileOpen,
    checkoutOpen,
    setCheckoutOpen,
    offersOpen,
    setOffersOpen,
    historyOpen,
    setHistoryOpen,
    search,
    setSearch,
    category,
    setCategory,
    sortBy,
    setSortBy,
    categories,
    filtered,
    addToCart,
    resolveCartItemMaxStock,
    cartCount,
    loadMore,
    hasMore,
    selectedProduct,
    setSelectedProduct,
  };
};

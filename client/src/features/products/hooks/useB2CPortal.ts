import { useState, useEffect, useMemo } from "react";
import { getProductCategories, productService, ProductDto, STANDARD_CATEGORIES } from "../services/productService";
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

  const addToCart = (item: CartItem) => {
    setCart((prev) => {
      const idx = prev.findIndex(
        (i) =>
          i.productId === item.productId &&
          i.size === item.size &&
          (i.color || "") === (item.color || "")
      );
      if (idx >= 0) return prev.map((i, n) => (n === idx ? { ...i, qty: i.qty + item.qty } : i));
      return [...prev, item];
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
    cartCount,
    loadMore,
    hasMore,
    selectedProduct,
    setSelectedProduct,
  };
};

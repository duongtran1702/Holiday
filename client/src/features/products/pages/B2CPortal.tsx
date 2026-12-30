import { useRef, useEffect, useState } from "react";
import {
  ShoppingBag,
  Search,
  SlidersHorizontal,
  ArrowRight,
  Gift,
  ClipboardList,
  RotateCcw,
  Heart,
} from "lucide-react";

import { ProductCard } from "../../../core/components/common/ProductCard";
import { CartDrawer } from "../../../core/components/common/CartDrawer";
import { ChatWidget } from "../../../core/components/common/ChatWidget";
import { ProfileModal } from "../../../core/components/common/ProfileModal";
import { UserMenu } from "../../../core/components/common/UserMenu";
import { OffersModal } from "../../../core/components/common/OffersModal";
import { OrderHistoryPopup } from "../../../core/components/common/OrderHistoryPopup";
import { ProductDetailModal } from "../../../core/components/common/ProductDetailModal";
import { NotificationMenu } from "../../../core/layout/NotificationMenu";

import { useNavigate, useSearchParams } from "react-router-dom";
import { toast } from "sonner";
import { atminDispatch } from "../../../core/store/reduxHook";
import { useSelector } from "react-redux";
import { RootState } from "../../../core/store/store";
import { CheckoutModal } from "../../../core/components/common/CheckoutModal";
import { logout } from "../../auth";
import { authApi } from "../../auth/services/auth.api";
import { useB2CPortal } from "../hooks/useB2CPortal";
import { productService } from "../services/productService";
import { useWishlist } from "../../wishlist";

export function B2CPortal() {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const dispatch = atminDispatch();
  const user = useSelector((state: RootState) => state.auth.user);
  const {
    count: wishlistCount,
    findItem: findWishlistItem,
    toggleWishlist,
    toggleRestockAlert,
  } = useWishlist();
  const [deepLinkVariant, setDeepLinkVariant] = useState<{ size?: string; color?: string }>({});

  const {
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
    hasMore,
    loadMore,
    selectedProduct,
    setSelectedProduct,
  } = useB2CPortal();

  const historyRef = useRef<HTMLDivElement>(null);
  const catalogRef = useRef<HTMLElement>(null);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (historyRef.current && !historyRef.current.contains(e.target as Node)) {
        setHistoryOpen(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, [setHistoryOpen]);

  useEffect(() => {
    const productId = searchParams.get("productId");
    const size = searchParams.get("size") || undefined;
    const color = searchParams.get("color") || undefined;
    const openCart = searchParams.get("openCart");
    const openCheckout = searchParams.get("openCheckout");

    if (openCart === "1") {
      setCartOpen(true);
      const next = new URLSearchParams(searchParams);
      next.delete("openCart");
      setSearchParams(next, { replace: true });
    }

    if (openCheckout === "1" && user) {
      if (cart.length > 0) {
        setCheckoutOpen(true);
      }
      const next = new URLSearchParams(searchParams);
      next.delete("openCheckout");
      setSearchParams(next, { replace: true });
    }

    if (productId) {
      setDeepLinkVariant({ size, color });
      productService
        .getProductById(productId)
        .then((res) => {
          if (res.data) {
            setSelectedProduct(res.data);
          }
        })
        .catch(() => {});
    }
  }, [searchParams, setSearchParams, setCartOpen, setCheckoutOpen, setSelectedProduct, user, cart.length]);

  const handleLogout = async () => {
    try {
      await authApi.logout();
    } catch {
      // Bỏ qua lỗi logout server nếu token đã hết hạn
    }
    dispatch(logout());
    toast.success("Đã đăng xuất");
  };

  const handleCheckoutClick = () => {
    setCartOpen(false);
    if (!user) {
      toast.info("Vui lòng đăng nhập để tiếp tục đặt hàng (giỏ hàng của bạn vẫn được giữ nguyên)");
      navigate("/login", { state: { from: "/b2c?openCheckout=1" } });
    } else {
      setCheckoutOpen(true);
    }
  };

  const scrollToCatalog = () => {
    catalogRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
  };

  return (
    <div className="min-h-screen bg-background text-foreground">
      {/* Sticky Top Header */}
      <header className="sticky top-0 z-40 sticky-glass border-b border-border/80">
        <div className="max-w-screen-xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-6">
            <button
              type="button"
              onClick={() => window.scrollTo({ top: 0, behavior: "smooth" })}
              style={{ fontFamily: "var(--font-display)" }}
              className="text-2xl font-bold italic text-primary shrink-0 tracking-tight hover:text-accent transition-colors"
            >
              Holiday Fashion
            </button>
            <nav className="hidden md:flex items-center gap-5" aria-label="Danh mục nổi bật">
              {categories.map((c) => (
                <button
                  key={c}
                  type="button"
                  onClick={() => {
                    setCategory(c);
                    scrollToCatalog();
                  }}
                  className={`text-sm transition-colors pb-1 border-b-2 ${
                    category === c
                      ? "text-foreground font-semibold border-accent"
                      : "text-muted-foreground border-transparent hover:text-foreground"
                  }`}
                >
                  {c}
                </button>
              ))}
            </nav>
          </div>

          <div className="flex items-center gap-2">
            <div className="relative hidden sm:block">
              <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Tìm sản phẩm..."
                aria-label="Tìm sản phẩm"
                className="text-xs pl-9 pr-3 py-2 bg-input-background rounded-full border border-border focus:outline-none focus:ring-2 focus:ring-accent/40 w-44 lg:w-56"
              />
            </div>

            <button
              type="button"
              onClick={() => setOffersOpen(true)}
              className="relative p-2 hover:bg-muted rounded-full transition-colors text-accent"
              title="Ưu đãi & Voucher"
              aria-label="Mở ưu đãi"
            >
              <Gift size={18} />
            </button>

            <button
              type="button"
              onClick={() => navigate("/b2c/returns")}
              className="hidden sm:inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-full border border-border bg-card hover:border-accent hover:text-accent transition-colors"
              title="Đổi trả & Hoàn tiền"
            >
              <RotateCcw size={13} />
              Đổi trả
            </button>

            <div className="relative" ref={historyRef}>
              <button
                type="button"
                onClick={() => setHistoryOpen(!historyOpen)}
                className="relative p-2 hover:bg-muted rounded-full transition-colors text-foreground"
                title="Đơn hàng gần đây"
                aria-label="Mở danh sách đơn hàng"
              >
                <ClipboardList size={18} />
              </button>
              <OrderHistoryPopup isOpen={historyOpen} onClose={() => setHistoryOpen(false)} />
            </div>

            <button
              type="button"
              onClick={() => navigate("/b2c/wishlist")}
              className="relative p-2 hover:bg-muted rounded-full transition-colors text-foreground"
              title="Danh sách yêu thích"
              aria-label="Mở danh sách yêu thích"
            >
              <Heart size={18} />
              {wishlistCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 bg-red-500 text-white text-[11px] min-w-[18px] h-[18px] px-1 rounded-full flex items-center justify-center font-semibold">
                  {wishlistCount}
                </span>
              )}
            </button>

            {user && <NotificationMenu />}

            <button
              type="button"
              onClick={() => setCartOpen(true)}
              aria-label="Mở giỏ hàng"
              className="relative p-2 hover:bg-muted rounded-full transition-colors"
            >
              <ShoppingBag size={18} />
              {cartCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 bg-accent text-accent-foreground text-[11px] min-w-[18px] h-[18px] px-1 rounded-full flex items-center justify-center font-semibold">
                  {cartCount}
                </span>
              )}
            </button>

            <UserMenu onOpenProfile={() => setProfileOpen(true)} onLogout={handleLogout} />
          </div>
        </div>
      </header>

      <OffersModal isOpen={offersOpen} onClose={() => setOffersOpen(false)} />

      {/* Editorial Showcase Hero */}
      <section className="relative h-[430px] overflow-hidden">
        <img src="/images/b2c-banner.jpg" alt="Holiday Fashion Bộ sưu tập 2026" className="w-full h-full object-cover" />
        <div className="absolute inset-0 bg-gradient-to-r from-primary/85 via-primary/45 to-transparent" />
        <div className="absolute inset-0 flex items-center">
          <div className="max-w-screen-xl mx-auto w-full px-6 md:px-12">
            <span className="inline-block text-xs uppercase tracking-[0.28em] text-amber-300 font-semibold mb-3">
              Holiday Atelier · 2026
            </span>
            <h1
              style={{ fontFamily: "var(--font-display)" }}
              className="text-4xl md:text-6xl font-bold text-white leading-[1.08] mb-4 max-w-xl"
            >
              Thời trang tối giản, <br />
              <em className="font-normal">chuẩn dáng riêng bạn</em>
            </h1>
            <p className="text-white/80 text-sm mb-7 max-w-md leading-relaxed">
              Chất liệu chọn lọc, bảng size chuẩn hóa và bảo hành đổi trả minh bạch 7 ngày.
            </p>
            <div className="flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={scrollToCatalog}
                className="bg-accent text-accent-foreground px-7 py-3 rounded-xl text-sm font-semibold hover:opacity-90 transition-all inline-flex items-center gap-2 shadow-lg"
              >
                Khám phá bộ sưu tập <ArrowRight size={15} />
              </button>
            </div>
          </div>
        </div>
      </section>

      {/* Sticky Category & Filter Bar */}
      <div className="sticky top-16 z-30 sticky-glass border-b border-border/80">
        <div className="max-w-screen-xl mx-auto px-4 sm:px-6 py-3 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 overflow-x-auto pb-0.5">
            {categories.map((c) => (
              <button
                key={c}
                type="button"
                onClick={() => setCategory(c)}
                className={`px-3.5 py-1.5 rounded-full text-xs font-medium whitespace-nowrap transition-all border ${
                  category === c
                    ? "bg-primary text-primary-foreground border-primary shadow-xs"
                    : "bg-card text-muted-foreground border-border hover:text-foreground hover:border-primary/40"
                }`}
              >
                {c}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-2.5 ml-auto">
            <div className="relative sm:hidden">
              <Search size={13} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Tìm nhanh..."
                aria-label="Tìm nhanh"
                className="text-xs pl-8 pr-3 py-1.5 bg-card rounded-full border border-border w-32"
              />
            </div>
            <span className="text-xs text-muted-foreground hidden sm:inline">
              Hiển thị <strong className="text-foreground">{filtered.length}</strong> mẫu
            </span>
            <div className="flex items-center gap-1.5 bg-card border border-border rounded-lg px-2.5 py-1.5">
              <SlidersHorizontal size={13} className="text-muted-foreground" />
              <select
                value={sortBy}
                onChange={(e) => setSortBy(e.target.value)}
                aria-label="Sắp xếp sản phẩm"
                className="text-xs bg-transparent focus:outline-none"
              >
                {["Mới nhất", "Giá tăng", "Giá giảm", "Đánh giá"].map((o) => (
                  <option key={o} value={o}>
                    {o}
                  </option>
                ))}
              </select>
            </div>
          </div>
        </div>
      </div>

      {/* Product Grid */}
      <section ref={catalogRef} className="max-w-screen-xl mx-auto px-4 sm:px-6 py-8">
        <div className="mb-6 flex items-end justify-between gap-4">
          <div>
            <h2 className="text-2xl font-bold">Danh mục tuyển chọn</h2>
            <p className="text-xs text-muted-foreground mt-1">
              Nhấp vào sản phẩm để xem thông tin chi tiết & bảng kích thước chuẩn
            </p>
          </div>
        </div>

        {loading && filtered.length === 0 ? (
          <div className="flex justify-center items-center py-24">
            <div className="animate-spin rounded-full h-9 w-9 border-b-2 border-accent" />
          </div>
        ) : filtered.length === 0 ? (
          <div className="bg-card border border-border rounded-2xl p-12 text-center space-y-2">
            <p className="text-sm font-semibold">Không tìm thấy sản phẩm phù hợp</p>
            <p className="text-xs text-muted-foreground">Thử thay đổi từ khóa tìm kiếm hoặc chọn danh mục "Tất cả".</p>
          </div>
        ) : (
          <>
            <div className="grid grid-cols-2 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 gap-4 sm:gap-5">
              {filtered.map((p) => (
                <ProductCard
                  key={p.id}
                  product={p}
                  onAdd={addToCart}
                  onClick={(prod) => {
                    setDeepLinkVariant({});
                    setSelectedProduct(prod);
                  }}
                  findWishlistItem={findWishlistItem}
                  onToggleWishlist={toggleWishlist}
                />
              ))}
            </div>
            {hasMore && (
              <div className="flex justify-center mt-10">
                <button
                  type="button"
                  onClick={loadMore}
                  disabled={loading}
                  className="px-7 py-3 bg-card border-2 border-border rounded-xl text-sm font-semibold hover:border-accent hover:text-accent transition-colors disabled:opacity-50"
                >
                  {loading ? "Đang tải thêm..." : "Xem thêm sản phẩm"}
                </button>
              </div>
            )}
          </>
        )}
      </section>

      {cartOpen && (
        <CartDrawer
          cart={cart}
          setCart={setCart}
          onClose={() => setCartOpen(false)}
          onCheckout={handleCheckoutClick}
          getMaxStock={resolveCartItemMaxStock}
        />
      )}
      {profileOpen && <ProfileModal onClose={() => setProfileOpen(false)} />}
      {checkoutOpen && (
        <CheckoutModal
          cart={cart}
          setCart={setCart}
          onClose={() => setCheckoutOpen(false)}
          onSuccess={() => setCheckoutOpen(false)}
        />
      )}
      {selectedProduct && (
        <ProductDetailModal
          product={selectedProduct}
          onClose={() => {
            setSelectedProduct(null);
            setDeepLinkVariant({});
            if (searchParams.has("productId") || searchParams.has("size") || searchParams.has("color")) {
              const next = new URLSearchParams(searchParams);
              next.delete("productId");
              next.delete("size");
              next.delete("color");
              setSearchParams(next, { replace: true });
            }
          }}
          onAdd={addToCart}
          initialSize={deepLinkVariant.size}
          initialColor={deepLinkVariant.color}
          findWishlistItem={findWishlistItem}
          onToggleWishlist={toggleWishlist}
          onToggleRestockAlert={toggleRestockAlert}
        />
      )}
      <ChatWidget loggedInAs={user ? { name: user.fullName, role: "customer" } : undefined} />
    </div>
  );
}

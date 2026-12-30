import { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  ArrowLeft,
  Bell,
  BellOff,
  Heart,
  Loader2,
  ShoppingBag,
  ShoppingCart,
  Tag,
  Trash2,
} from "lucide-react";
import { toast } from "sonner";
import { NotificationMenu } from "../../../core/layout/NotificationMenu";
import { fmt } from "../../../core/utils/format";
import {
  appendToStoredCart,
  readStoredCart,
  wishlistApi,
  WishlistItemDto,
} from "../services/wishlist.api";

type FilterTab = "all" | "in-stock" | "price-dropped" | "waiting";

export function WishlistPage() {
  const navigate = useNavigate();
  const [items, setItems] = useState<WishlistItemDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [filter, setFilter] = useState<FilterTab>("all");
  const [cartCount, setCartCount] = useState(() =>
    readStoredCart().reduce((sum, i) => sum + i.qty, 0)
  );

  useEffect(() => {
    setLoading(true);
    wishlistApi
      .getAll()
      .then((res) => setItems(Array.isArray(res.data) ? res.data : []))
      .catch(() => toast.error("Không thể tải danh sách yêu thích"))
      .finally(() => setLoading(false));
  }, []);

  const filteredItems = useMemo(() => {
    switch (filter) {
      case "in-stock":
        return items.filter((i) => i.inStock);
      case "price-dropped":
        return items.filter((i) => i.priceDropped || i.discountPercent > 0);
      case "waiting":
        return items.filter((i) => !i.inStock || i.notifyStock);
      default:
        return items;
    }
  }, [items, filter]);

  const handleToggleAlert = async (
    item: WishlistItemDto,
    field: "notifyStock" | "notifyPrice"
  ) => {
    const nextValue = !item[field];
    try {
      const res = await wishlistApi.updateAlerts(item.id, { [field]: nextValue });
      if (res.data) {
        setItems((prev) => prev.map((x) => (x.id === item.id ? res.data : x)));
      }
      toast.success(
        field === "notifyStock"
          ? nextValue
            ? "Đã bật thông báo khi có hàng lại"
            : "Đã tắt thông báo có hàng lại"
          : nextValue
          ? "Đã bật thông báo khi giảm giá"
          : "Đã tắt thông báo giảm giá"
      );
    } catch {
      toast.error("Không thể cập nhật cài đặt thông báo");
    }
  };

  const handleRemove = async (id: string) => {
    try {
      await wishlistApi.remove(id);
      setItems((prev) => prev.filter((x) => x.id !== id));
      toast.success("Đã xóa khỏi danh sách yêu thích");
    } catch {
      toast.error("Không thể xóa sản phẩm khỏi yêu thích");
    }
  };

  const handleAddToCart = (item: WishlistItemDto) => {
    if (!item.inStock) return;
    const nextCart = appendToStoredCart({
      productId: item.productId,
      name: item.productName,
      price: item.currentPrice,
      image: item.image || "",
      color: item.color,
      size: item.size,
      qty: 1,
    });
    setCartCount(nextCart.reduce((sum, c) => sum + c.qty, 0));
    toast.success(`Đã thêm ${item.productName} (${item.size}) vào giỏ`, {
      action: {
        label: "Mở giỏ hàng",
        onClick: () => navigate("/b2c?openCart=1"),
      },
    });
  };

  const openVariantInStore = (item: WishlistItemDto) => {
    const params = new URLSearchParams({ productId: item.productId });
    if (item.size) params.set("size", item.size);
    if (item.color) params.set("color", item.color);
    navigate(`/b2c?${params.toString()}`);
  };

  return (
    <div className="min-h-screen bg-background text-foreground">
      <header className="sticky top-0 z-20 sticky-glass border-b border-border">
        <div className="max-w-5xl mx-auto px-4 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => navigate("/b2c")}
              aria-label="Quay lại cửa hàng"
              className="w-9 h-9 rounded-full flex items-center justify-center hover:bg-muted transition-colors"
            >
              <ArrowLeft size={18} />
            </button>
            <div>
              <h1 className="text-xl font-bold leading-none flex items-center gap-2">
                Danh sách yêu thích
                <span className="text-xs font-mono bg-muted px-2 py-0.5 rounded-full text-muted-foreground">
                  {items.length}
                </span>
              </h1>
              <p className="text-xs text-muted-foreground mt-1">
                Theo dõi tồn kho theo đúng size/màu và nhận báo giá giảm tự động
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <NotificationMenu />
            <button
              type="button"
              onClick={() => navigate("/b2c?openCart=1")}
              aria-label="Mở giỏ hàng"
              className="relative p-2 rounded-full hover:bg-muted transition-colors"
            >
              <ShoppingBag size={18} />
              {cartCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 bg-accent text-accent-foreground text-[11px] min-w-[18px] h-[18px] px-1 rounded-full flex items-center justify-center font-semibold">
                  {cartCount}
                </span>
              )}
            </button>
          </div>
        </div>
      </header>

      <main className="max-w-5xl mx-auto px-4 py-6 space-y-5">
        {/* Filter Bar */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap gap-2">
            {(
              [
                { key: "all", label: `Tất cả (${items.length})` },
                {
                  key: "in-stock",
                  label: `Còn hàng (${items.filter((i) => i.inStock).length})`,
                },
                {
                  key: "price-dropped",
                  label: `Đang giảm giá (${items.filter((i) => i.priceDropped || i.discountPercent > 0).length})`,
                },
                {
                  key: "waiting",
                  label: `Chờ có hàng (${items.filter((i) => !i.inStock || i.notifyStock).length})`,
                },
              ] as const
            ).map((tab) => (
              <button
                key={tab.key}
                type="button"
                onClick={() => setFilter(tab.key)}
                className={`px-3.5 py-1.5 rounded-full text-xs font-medium border transition-colors ${
                  filter === tab.key
                    ? "bg-primary text-primary-foreground border-primary"
                    : "bg-card text-muted-foreground border-border hover:border-primary/40"
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>
        </div>

        {loading ? (
          <div className="flex justify-center py-20">
            <Loader2 className="animate-spin text-accent w-8 h-8" />
          </div>
        ) : filteredItems.length === 0 ? (
          <div className="bg-card border border-border rounded-2xl p-12 text-center space-y-3">
            <div className="w-14 h-14 rounded-full bg-muted flex items-center justify-center mx-auto text-muted-foreground">
              <Heart size={24} />
            </div>
            <h2 className="text-lg font-semibold">
              {items.length === 0 ? "Chưa có sản phẩm yêu thích nào" : "Không có mục nào khớp bộ lọc"}
            </h2>
            <p className="text-sm text-muted-foreground max-w-md mx-auto">
              Bấm biểu tượng trái tim trên sản phẩm hoặc bật báo có hàng ở size bạn muốn để theo dõi tồn kho và ưu đãi giá.
            </p>
            <button
              type="button"
              onClick={() => navigate("/b2c")}
              className="mt-2 px-5 py-2.5 rounded-xl bg-primary text-primary-foreground text-sm font-medium hover:opacity-90"
            >
              Khám phá bộ sưu tập
            </button>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {filteredItems.map((item) => {
              const justRestocked = item.inStock && Boolean(item.lastStockNotifiedAt);

              return (
                <div
                  key={item.id}
                  className="bg-card border border-border rounded-2xl p-4 shadow-xs flex gap-4 hover:border-accent/40 transition-colors"
                >
                  <button
                    type="button"
                    onClick={() => openVariantInStore(item)}
                    className="w-24 h-32 rounded-xl overflow-hidden bg-muted shrink-0 relative group"
                  >
                    {item.image ? (
                      <img
                        src={item.image}
                        alt={item.productName}
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                      />
                    ) : (
                      <div className="w-full h-full flex items-center justify-center text-muted-foreground">
                        <Heart size={20} />
                      </div>
                    )}
                    {item.discountPercent > 0 && (
                      <span className="absolute top-1.5 right-1.5 bg-red-600 text-white text-[10px] font-bold px-1.5 py-0.5 rounded-full">
                        -{item.discountPercent}%
                      </span>
                    )}
                  </button>

                  <div className="flex-1 min-w-0 flex flex-col justify-between gap-2">
                    <div>
                      <div className="flex items-start justify-between gap-2">
                        <button
                          type="button"
                          onClick={() => openVariantInStore(item)}
                          className="text-left font-semibold text-sm hover:text-accent transition-colors line-clamp-1"
                        >
                          {item.productName}
                        </button>
                        <button
                          type="button"
                          onClick={() => handleRemove(item.id)}
                          aria-label="Xóa khỏi yêu thích"
                          className="p-1 text-muted-foreground hover:text-destructive rounded-lg transition-colors shrink-0"
                        >
                          <Trash2 size={14} />
                        </button>
                      </div>

                      <div className="flex flex-wrap items-center gap-1.5 mt-1 text-xs">
                        <span className="px-2 py-0.5 rounded-md bg-muted font-medium">
                          Size {item.size || "Mặc định"}
                        </span>
                        {item.color && (
                          <span className="px-2 py-0.5 rounded-md bg-muted text-muted-foreground">
                            {item.color}
                          </span>
                        )}
                        <span
                          className={`px-2 py-0.5 rounded-full font-medium ${
                            justRestocked
                              ? "bg-emerald-100 text-emerald-700"
                              : item.inStock
                              ? "bg-emerald-50 text-emerald-700"
                              : "bg-red-50 text-red-700"
                          }`}
                        >
                          {justRestocked
                            ? `Có hàng lại (${item.availableStock})`
                            : item.inStock
                            ? `Còn ${item.availableStock}`
                            : "Hết hàng"}
                        </span>
                      </div>

                      <div className="flex items-baseline gap-2 flex-wrap mt-2">
                        <span
                          className={`text-base font-bold ${
                            item.priceDropped || item.discountPercent > 0
                              ? "text-red-600"
                              : "text-accent"
                          }`}
                        >
                          {fmt(item.currentPrice)}
                        </span>
                        {item.priceDropped && (
                          <span className="text-xs text-muted-foreground line-through">
                            {fmt(item.priceAtSave)}
                          </span>
                        )}
                        {item.priceDropped && (
                          <span className="text-[11px] font-semibold text-emerald-700 bg-emerald-50 px-2 py-0.5 rounded-full inline-flex items-center gap-1">
                            <Tag size={10} /> Giảm {fmt(item.priceDropAmount)}
                          </span>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center justify-between gap-2 pt-2 border-t border-border/70">
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => handleToggleAlert(item, "notifyStock")}
                          title="Thông báo khi có hàng lại"
                          className={`inline-flex items-center gap-1 text-[11px] px-2 py-1 rounded-lg border transition-colors ${
                            item.notifyStock
                              ? "border-primary/40 bg-primary/10 text-primary font-medium"
                              : "border-border text-muted-foreground hover:text-foreground"
                          }`}
                        >
                          {item.notifyStock ? <Bell size={11} /> : <BellOff size={11} />}
                          Báo hàng
                        </button>
                        <button
                          type="button"
                          onClick={() => handleToggleAlert(item, "notifyPrice")}
                          title="Thông báo khi giảm giá"
                          className={`inline-flex items-center gap-1 text-[11px] px-2 py-1 rounded-lg border transition-colors ${
                            item.notifyPrice
                              ? "border-red-300 bg-red-50 text-red-700 font-medium"
                              : "border-border text-muted-foreground hover:text-foreground"
                          }`}
                        >
                          <Tag size={11} />
                          Báo giá
                        </button>
                      </div>

                      {item.inStock ? (
                        <button
                          type="button"
                          onClick={() => handleAddToCart(item)}
                          className="inline-flex items-center gap-1.5 bg-primary text-primary-foreground text-xs font-medium px-3 py-1.5 rounded-lg hover:opacity-90 transition-opacity shrink-0"
                        >
                          <ShoppingCart size={13} /> Thêm vào giỏ
                        </button>
                      ) : (
                        <button
                          type="button"
                          onClick={() => openVariantInStore(item)}
                          className="text-xs font-medium px-3 py-1.5 rounded-lg border border-border hover:border-accent text-foreground transition-colors shrink-0"
                        >
                          Xem size khác
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </main>
    </div>
  );
}

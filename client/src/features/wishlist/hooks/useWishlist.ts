import { useState, useEffect, useCallback } from "react";
import { useSelector } from "react-redux";
import { toast } from "sonner";
import { RootState } from "../../../core/store/store";
import { ProductDto } from "../../products/services/productService";
import { wishlistApi, WishlistItemDto } from "../services/wishlist.api";

const norm = (v?: string) => (v ?? "").trim();

export function useWishlist() {
  const { user, userRole } = useSelector((state: RootState) => state.auth);
  const isCustomer = Boolean(user && userRole === "customer");
  const [items, setItems] = useState<WishlistItemDto[]>([]);
  const [loading, setLoading] = useState(false);

  const refresh = useCallback(async () => {
    if (!isCustomer) {
      setItems([]);
      return;
    }
    try {
      setLoading(true);
      const res = await wishlistApi.getAll();
      setItems(Array.isArray(res.data) ? res.data : []);
    } catch {
      // Giữ trạng thái hiện tại nếu tạm mất kết nối
    } finally {
      setLoading(false);
    }
  }, [isCustomer]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  const findItem = useCallback(
    (productId: string, size?: string, color?: string) => {
      const s = norm(size);
      const c = norm(color);
      return items.find((i) => i.productId === productId && norm(i.size) === s && norm(i.color) === c);
    },
    [items]
  );

  const toggleWishlist = useCallback(
    async (product: ProductDto, size?: string, color?: string) => {
      if (!isCustomer) {
        toast.info("Vui lòng đăng nhập tài khoản khách hàng để lưu sản phẩm yêu thích");
        return;
      }
      const existing = findItem(product.id, size, color);
      try {
        if (existing) {
          await wishlistApi.remove(existing.id);
          setItems((prev) => prev.filter((x) => x.id !== existing.id));
          toast.success("Đã bỏ khỏi danh sách yêu thích");
        } else {
          const res = await wishlistApi.upsert({
            productId: product.id,
            size: norm(size),
            color: norm(color),
          });
          if (res.data) {
            setItems((prev) => [res.data, ...prev]);
          }
          toast.success(`Đã lưu ${product.name} (${norm(size) || "Mặc định"}) vào yêu thích`);
        }
      } catch (err: any) {
        toast.error(err?.response?.data?.message || "Không thể cập nhật danh sách yêu thích");
      }
    },
    [isCustomer, findItem]
  );

  const toggleRestockAlert = useCallback(
    async (product: ProductDto, size?: string, color?: string) => {
      if (!isCustomer) {
        toast.info("Vui lòng đăng nhập để bật thông báo khi có hàng lại");
        return;
      }
      const existing = findItem(product.id, size, color);
      try {
        if (existing && existing.notifyStock) {
          const res = await wishlistApi.updateAlerts(existing.id, { notifyStock: false });
          if (res.data) {
            setItems((prev) => prev.map((x) => (x.id === existing.id ? res.data : x)));
          }
          toast.success("Đã tắt thông báo có hàng lại cho biến thể này");
        } else {
          const res = await wishlistApi.upsert({
            productId: product.id,
            size: norm(size),
            color: norm(color),
            notifyStock: true,
            notifyPrice: existing ? existing.notifyPrice : true,
          });
          if (res.data) {
            setItems((prev) => {
              const exists = prev.some((x) => x.id === res.data.id);
              return exists ? prev.map((x) => (x.id === res.data.id ? res.data : x)) : [res.data, ...prev];
            });
          }
          toast.success(`Sẽ báo qua web & email ngay khi Size ${norm(size) || "này"} có hàng lại!`);
        }
      } catch (err: any) {
        toast.error(err?.response?.data?.message || "Không thể bật thông báo có hàng lại");
      }
    },
    [isCustomer, findItem]
  );

  return {
    items,
    loading,
    count: items.length,
    refresh,
    findItem,
    toggleWishlist,
    toggleRestockAlert,
  };
}

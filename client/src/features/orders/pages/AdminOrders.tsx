import { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Search, Eye, Edit, MailWarning, Loader2, X } from "lucide-react";
import { toast } from "sonner";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { fmt } from "../../../core/utils/format";
import { StatusBadge, ShippingBadge } from "../../../core/components/common/StatusBadge";
import { orderApi } from "../services/order.api";
import { getImageUrl } from "../../../core/utils/callApi";

export function AdminOrders() {
  const [filter, setFilter] = useState("Tất cả");
  const [search, setSearch] = useState("");
  const [searchParams, setSearchParams] = useSearchParams();
  const [isResending, setIsResending] = useState(false);
  const [viewOrder, setViewOrder] = useState<any>(null);
  const [editOrder, setEditOrder] = useState<any>(null);
  const queryClient = useQueryClient();

  const statuses = [
    "Tất cả",
    "PENDING",
    "PENDING_PAYMENT",
    "CONFIRMED",
    "PAID",
    "SHIPPING",
    "DELIVERED",
    "COMPLETED",
    "CANCELLED",
  ];
  const statusLabels: Record<string, string> = {
    "Tất cả": "Tất cả",
    PENDING: "Chờ xử lý",
    PENDING_PAYMENT: "Chờ thanh toán",
    CONFIRMED: "Đã xác nhận",
    PAID: "Đã thanh toán",
    SHIPPING: "Đang giao",
    DELIVERED: "Đã giao",
    COMPLETED: "Hoàn thành",
    CANCELLED: "Đã hủy",
  };

  const { data, isLoading, error } = useQuery({
    queryKey: ["admin_orders"],
    queryFn: orderApi.getAllOrders,
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, data }: { id: string; data: any }) => orderApi.updateOrder(id, data),
    onSuccess: () => {
      toast.success("Cập nhật đơn hàng thành công");
      queryClient.invalidateQueries({ queryKey: ["admin_orders"] });
      setEditOrder(null);
    },
    onError: () => {
      toast.error("Lỗi khi cập nhật đơn hàng");
    },
  });

  const handleUpdate = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editOrder) return;
    const formData = new FormData(e.target as HTMLFormElement);
    updateMutation.mutate({
      id: editOrder.id,
      data: {
        status: formData.get("status") as string,
        shippingStatus: formData.get("shippingStatus") as string,
      },
    });
  };

  const orders = data?.data || [];
  const normalizedSearch = search.trim().toLocaleLowerCase("vi");
  const filtered = orders.filter((order) => {
    const matchesStatus = filter === "Tất cả" || order.status === filter;
    const searchable = [order.orderCode, order.customerName, order.customerPhone, order.customerEmail]
      .filter(Boolean)
      .join(" ")
      .toLocaleLowerCase("vi");
    return matchesStatus && (!normalizedSearch || searchable.includes(normalizedSearch));
  });

  useEffect(() => {
    const orderId = searchParams.get("orderId") ?? searchParams.get("id");
    if (!orderId || orders.length === 0) return;
    const selectedOrder = orders.find((order) => order.id === orderId);
    if (selectedOrder) {
      setViewOrder(selectedOrder);
      setSearchParams({}, { replace: true });
    }
  }, [orders, searchParams, setSearchParams]);

  const handleResendAllFailed = async () => {
    setIsResending(true);
    try {
      const response = await orderApi.resendAllFailedEmails();
      const count = response.data;
      toast.success(count > 0 ? `Đã gửi lại ${count} email lỗi` : "Không có email lỗi nào cần gửi lại");
    } catch {
      toast.error("Lỗi khi gửi lại email hàng loạt");
    } finally {
      setIsResending(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Sticky Header & Status Filter */}
      <div className="sticky top-0 z-20 -mx-5 -mt-5 px-5 py-3.5 sticky-glass border-b border-border space-y-3">
        <div className="flex items-center justify-between flex-wrap gap-3">
          <div>
            <h1 className="text-xl font-bold">Quản lý đơn hàng</h1>
            <p className="text-xs text-muted-foreground">Hiển thị {filtered.length} / {orders.length} đơn hàng</p>
          </div>
          <div className="flex items-center gap-2.5 flex-wrap">
            <button
              type="button"
              onClick={handleResendAllFailed}
              disabled={isResending}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-destructive/10 text-destructive text-xs font-medium rounded-lg hover:bg-destructive/20 transition-colors disabled:opacity-50"
            >
              <MailWarning size={14} />
              {isResending ? "Đang gửi..." : "Gửi lại email lỗi"}
            </button>
            <div className="relative">
              <Search size={13} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
              <input
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Tìm mã đơn, tên, SĐT..."
                className="text-xs pl-8 pr-3 py-1.5 bg-card border border-border rounded-lg focus:outline-none focus:ring-1 focus:ring-ring w-52"
              />
            </div>
          </div>
        </div>

        <div className="flex gap-1.5 flex-wrap">
          {statuses.map((s) => (
            <button
              key={s}
              type="button"
              onClick={() => setFilter(s)}
              className={`text-xs px-3 py-1.5 rounded-lg border transition-colors ${
                filter === s
                  ? "bg-primary text-primary-foreground border-primary"
                  : "bg-card border-border text-muted-foreground hover:text-foreground"
              }`}
            >
              {statusLabels[s] || s}
            </button>
          ))}
        </div>
      </div>

      <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
        <div className="max-h-[66vh] overflow-auto">
          <table className="w-full text-sm sticky-table">
            <thead>
              <tr>
                {["Mã đơn", "Ngày tạo", "Khách hàng", "SL", "Tổng tiền", "Đơn hàng", "Thanh toán", "Vận chuyển", ""].map((h) => (
                  <th
                    key={h}
                    className="px-4 py-2.5 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider"
                  >
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {isLoading ? (
                <tr>
                  <td colSpan={9} className="text-center py-10">
                    <Loader2 className="animate-spin mx-auto text-accent" />
                  </td>
                </tr>
              ) : error ? (
                <tr>
                  <td colSpan={9} className="text-center py-10 text-destructive">
                    Lỗi tải dữ liệu
                  </td>
                </tr>
              ) : (
                filtered.map((o) => (
                  <tr key={o.id} className="hover:bg-muted/30 transition-colors">
                    <td className="px-4 py-3 font-mono text-xs font-semibold text-accent">#{o.orderCode}</td>
                    <td className="px-4 py-3 text-xs font-medium whitespace-nowrap">
                      {new Date(o.createdAt).toLocaleDateString("vi-VN")}
                    </td>
                    <td className="px-4 py-3">
                      <p className="text-xs font-medium">{o.customerName || "Khách ẩn danh"}</p>
                      <p className="text-[11px] text-muted-foreground">{o.customerPhone || "—"}</p>
                    </td>
                    <td className="px-4 py-3 text-xs text-muted-foreground">{o.items ? o.items.length : 0}</td>
                    <td className="px-4 py-3 font-mono font-semibold text-xs">{fmt(o.totalAmount)}</td>
                    <td className="px-4 py-3">
                      <StatusBadge status={o.status} />
                    </td>
                    <td className="px-4 py-3">
                      <StatusBadge status={o.paymentStatus || (o.status === "PAID" ? "PAID" : "UNPAID")} />
                    </td>
                    <td className="px-4 py-3">
                      <ShippingBadge shippingStatus={o.shippingStatus} orderStatus={o.status} />
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex gap-1.5">
                        <button
                          type="button"
                          onClick={() => setViewOrder(o)}
                          className="text-muted-foreground hover:text-foreground p-1.5 rounded-lg hover:bg-muted"
                          title="Xem chi tiết"
                        >
                          <Eye size={14} />
                        </button>
                        <button
                          type="button"
                          onClick={() => setEditOrder(o)}
                          className="text-muted-foreground hover:text-foreground p-1.5 rounded-lg hover:bg-muted"
                          title="Cập nhật trạng thái"
                        >
                          <Edit size={14} />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
          {!isLoading && filtered.length === 0 && (
            <div className="text-center py-10 text-muted-foreground text-sm">Không có đơn hàng phù hợp</div>
          )}
        </div>
      </div>

      {viewOrder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card rounded-2xl w-full max-w-2xl max-h-[90vh] overflow-y-auto border border-border shadow-2xl flex flex-col">
            <div className="p-5 border-b border-border sticky top-0 sticky-glass-card z-10 flex justify-between items-center">
              <div>
                <h3 className="text-lg font-bold">Chi tiết đơn hàng #{viewOrder.orderCode}</h3>
                <p className="text-xs text-muted-foreground">{new Date(viewOrder.createdAt).toLocaleString("vi-VN")}</p>
              </div>
              <button type="button" onClick={() => setViewOrder(null)} className="p-1.5 rounded-full hover:bg-muted">
                <X size={18} />
              </button>
            </div>
            <div className="p-5 space-y-5">
              <div className="grid grid-cols-2 gap-3 text-xs">
                <div className="bg-muted/35 p-3 rounded-xl border border-border space-y-1">
                  <p className="text-muted-foreground uppercase">Trạng thái đơn</p>
                  <div className="flex flex-wrap gap-1.5">
                    <StatusBadge status={viewOrder.status} />
                    {viewOrder.paymentStatus && <StatusBadge status={viewOrder.paymentStatus} />}
                  </div>
                </div>
                <div className="bg-muted/35 p-3 rounded-xl border border-border space-y-1">
                  <p className="text-muted-foreground uppercase">Khách hàng</p>
                  <p className="text-sm font-medium">{viewOrder.customerName || "Khách ẩn danh"}</p>
                  <p className="text-muted-foreground">
                    {viewOrder.customerPhone} {viewOrder.customerEmail ? `· ${viewOrder.customerEmail}` : ""}
                  </p>
                </div>
              </div>

              <div>
                <h4 className="font-semibold text-sm mb-2.5">Sản phẩm ({viewOrder.items?.length || 0})</h4>
                <div className="space-y-2">
                  {viewOrder.items?.map((item: any, idx: number) => (
                    <div key={idx} className="flex gap-3 p-3 rounded-xl border border-border">
                      <img
                        src={getImageUrl(item.productImageUrl) || "https://placehold.co/80x80?text=No+Image"}
                        alt={item.productName}
                        className="w-14 h-14 object-cover rounded-lg border border-border"
                      />
                      <div className="flex-1 min-w-0">
                        <p className="font-medium text-sm truncate">{item.productName}</p>
                        <p className="text-xs text-muted-foreground mt-0.5">
                          Size: {item.selectedSize || "—"}
                          {item.selectedColor ? ` · Màu: ${item.selectedColor}` : ""} · SL: {item.quantity}
                        </p>
                      </div>
                      <span className="font-mono text-xs font-semibold">{fmt(item.price * item.quantity)}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="p-4 bg-muted/40 rounded-xl border border-border space-y-1.5 text-xs">
                {typeof viewOrder.subtotal === "number" && (
                  <div className="flex justify-between">
                    <span className="text-muted-foreground">Tạm tính</span>
                    <span className="font-mono">{fmt(viewOrder.subtotal)}</span>
                  </div>
                )}
                {typeof viewOrder.discountAmount === "number" && viewOrder.discountAmount > 0 && (
                  <div className="flex justify-between text-emerald-700">
                    <span>Giảm giá</span>
                    <span className="font-mono">-{fmt(viewOrder.discountAmount)}</span>
                  </div>
                )}
                <div className="flex justify-between items-center pt-2 border-t border-border text-sm font-bold">
                  <span>Tổng cộng</span>
                  <span className="text-lg font-mono text-accent">{fmt(viewOrder.totalAmount)}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {editOrder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card rounded-2xl w-full max-w-md border border-border shadow-2xl">
            <div className="p-5 border-b border-border flex justify-between items-center">
              <h3 className="text-lg font-bold">Cập nhật đơn #{editOrder.orderCode}</h3>
              <button type="button" onClick={() => setEditOrder(null)} className="p-1.5 rounded-full hover:bg-muted">
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleUpdate} className="p-5 space-y-4">
              <div className="space-y-1.5">
                <label className="text-xs font-semibold text-muted-foreground uppercase">Trạng thái đơn hàng</label>
                <select
                  name="status"
                  defaultValue={editOrder.status}
                  className="w-full p-2.5 text-sm bg-input-background border border-border rounded-xl"
                >
                  <option value="PENDING">Chờ xử lý</option>
                  <option value="PENDING_PAYMENT">Chờ thanh toán</option>
                  <option value="CONFIRMED">Đã xác nhận</option>
                  <option value="PAID">Đã thanh toán</option>
                  <option value="SHIPPING">Đang giao hàng</option>
                  <option value="DELIVERED">Đã giao hàng</option>
                  <option value="COMPLETED">Hoàn thành</option>
                  <option value="CANCELLED">Đã hủy</option>
                </select>
              </div>
              <div className="space-y-1.5">
                <label className="text-xs font-semibold text-muted-foreground uppercase">Trạng thái vận chuyển</label>
                <select
                  name="shippingStatus"
                  defaultValue={editOrder.shippingStatus}
                  className="w-full p-2.5 text-sm bg-input-background border border-border rounded-xl"
                >
                  <option value="NOT_SHIPPED">Chưa giao</option>
                  <option value="SHIPPING">Đang giao</option>
                  <option value="DELIVERED">Đã giao</option>
                </select>
              </div>
              <div className="pt-2 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setEditOrder(null)}
                  className="px-4 py-2 text-xs font-medium border border-border rounded-lg hover:bg-muted"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={updateMutation.isPending}
                  className="px-4 py-2 text-xs font-semibold bg-primary text-primary-foreground rounded-lg hover:opacity-90 disabled:opacity-50"
                >
                  {updateMutation.isPending ? "Đang lưu..." : "Lưu thay đổi"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

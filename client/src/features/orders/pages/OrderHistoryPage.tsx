import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { ArrowLeft, Package, Clock, Receipt, AlertTriangle, Truck, RotateCcw } from "lucide-react";
import { toast } from "sonner";
import { useOrderHistory } from "../hooks/useOrderHistory";
import { Button } from "../../../core/components/ui/forms/Button";
import { StatusBadge } from "../../../core/components/common/StatusBadge";
import { ReturnRequestModal } from "../../aftersales/components/ReturnRequestModal";
import { fmt } from "../../../core/utils/format";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "../../../core/components/ui/overlay/AlertDialog";

export function OrderHistoryPage() {
  const navigate = useNavigate();
  const { orders, loading, selectedOrder, setSelectedOrder, cancelOrder } = useOrderHistory();
  const [isCancelling, setIsCancelling] = useState(false);
  const [returnTargetOrder, setReturnTargetOrder] = useState<any | null>(null);

  const handleCancelOrder = async () => {
    if (!selectedOrder) return;
    setIsCancelling(true);
    const success = await cancelOrder(selectedOrder.id);
    setIsCancelling(false);
    if (success) {
      toast.success("Đã hủy đơn hàng thành công!");
    } else {
      toast.error("Có lỗi xảy ra khi hủy đơn hàng.");
    }
  };

  const canRequestReturn = (order: any) => {
    if (!order || order.status === "CANCELLED") return false;
    const isDelivered =
      order.status === "DELIVERED" ||
      order.status === "COMPLETED" ||
      order.shippingStatus === "DELIVERED";
    if (!isDelivered) return false;
    const refDate = order.deliveredAt ? new Date(order.deliveredAt) : new Date(order.createdAt);
    const diffDays = (Date.now() - refDate.getTime()) / (1000 * 60 * 60 * 24);
    return diffDays <= 7;
  };

  const renderOrderList = () => {
    if (loading && orders.length === 0) {
      return (
        <div className="flex flex-col items-center justify-center py-20">
          <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-accent mb-4" />
          <div className="text-xs text-muted-foreground">Đang tải danh sách đơn hàng...</div>
        </div>
      );
    }
    if (orders.length === 0) {
      return (
        <div className="text-center py-16 bg-card rounded-2xl border border-border flex flex-col items-center">
          <Receipt size={38} className="text-muted-foreground/50 mb-3" />
          <p className="text-sm font-medium text-muted-foreground">Chưa có đơn hàng nào</p>
        </div>
      );
    }
    return (
      <div className="flex flex-col gap-2.5">
        {orders.map((order) => {
          const isSelected = selectedOrder?.id === order.id;
          return (
            <button
              key={order.id}
              type="button"
              onClick={() => setSelectedOrder(order)}
              className={`w-full text-left p-3.5 transition-all relative rounded-2xl border ${
                isSelected
                  ? "bg-card border-accent shadow-md"
                  : "bg-card/85 border-border hover:border-primary/30"
              }`}
            >
              {isSelected && <div className="absolute left-0 top-3 bottom-3 w-1 rounded-r-full bg-accent" />}
              <div className="flex justify-between items-center mb-2 gap-2">
                <span className={`text-sm font-mono font-bold ${isSelected ? "text-accent" : "text-foreground"}`}>
                  #{order.orderCode}
                </span>
                <StatusBadge status={order.status} />
              </div>
              <div className="flex justify-between items-center text-xs">
                <span className="text-muted-foreground flex items-center gap-1.5">
                  <Clock size={12} />
                  {new Date(order.createdAt).toLocaleDateString("vi-VN")}
                </span>
                <span className="font-mono font-semibold text-foreground">{fmt(order.totalAmount)}</span>
              </div>
            </button>
          );
        })}
      </div>
    );
  };

  return (
    <div className="min-h-screen bg-background flex flex-col">
      <header className="sticky top-0 z-20 sticky-glass border-b border-border">
        <div className="max-w-5xl mx-auto px-4 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => navigate("/b2c")}
              aria-label="Quay lại cửa hàng"
              className="w-9 h-9 flex items-center justify-center hover:bg-muted rounded-full transition-colors text-foreground"
            >
              <ArrowLeft size={18} />
            </button>
            <h1 className="text-xl font-bold">Lịch sử đơn hàng</h1>
          </div>
          <button
            type="button"
            onClick={() => navigate("/b2c/returns")}
            className="inline-flex items-center gap-1.5 text-xs font-medium px-3.5 py-2 rounded-xl border border-border bg-card hover:border-accent hover:text-accent transition-colors"
          >
            <RotateCcw size={13} /> Đơn đổi trả của tôi
          </button>
        </div>
      </header>

      <main className="flex-1 max-w-5xl mx-auto w-full p-4 md:p-8 flex flex-col lg:flex-row items-start gap-6">
        <div className="w-full lg:w-[330px] shrink-0">{renderOrderList()}</div>

        <div className="w-full flex-1 min-w-0">
          {selectedOrder ? (
            <div className="bg-card rounded-2xl shadow-sm border border-border p-6 sticky top-24 w-full space-y-6">
              <div className="flex flex-wrap items-start justify-between gap-4 pb-4 border-b border-border">
                <div>
                  <p className="text-xs text-muted-foreground uppercase tracking-wider">Đơn hàng</p>
                  <h2 className="text-2xl font-bold font-mono text-accent">#{selectedOrder.orderCode}</h2>
                  <p className="text-muted-foreground text-xs flex items-center gap-1.5 mt-1">
                    <Clock size={13} />
                    {new Date(selectedOrder.createdAt).toLocaleString("vi-VN")}
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  {(selectedOrder.status === "PENDING" || selectedOrder.status === "PENDING_PAYMENT") && (
                    <AlertDialog>
                      <AlertDialogTrigger asChild>
                        <Button
                          variant="destructive"
                          size="sm"
                          className="h-8 px-3.5 text-xs rounded-full font-semibold"
                        >
                          Hủy đơn
                        </Button>
                      </AlertDialogTrigger>
                      <AlertDialogContent className="rounded-2xl sm:max-w-[400px] p-0 overflow-hidden">
                        <div className="bg-destructive p-6 flex flex-col items-center text-white">
                          <AlertTriangle size={28} className="mb-2" />
                          <AlertDialogTitle className="text-lg font-bold text-white">Hủy đơn hàng này?</AlertDialogTitle>
                        </div>
                        <div className="p-6 bg-card">
                          <AlertDialogDescription className="text-sm text-center text-muted-foreground mb-5 block">
                            Bạn có chắc muốn hủy đơn hàng <strong className="text-foreground">#{selectedOrder.orderCode}</strong>?
                          </AlertDialogDescription>
                          <AlertDialogFooter className="flex flex-row gap-3">
                            <AlertDialogCancel className="flex-1 rounded-xl m-0">Đóng</AlertDialogCancel>
                            <AlertDialogAction
                              onClick={handleCancelOrder}
                              disabled={isCancelling}
                              className="flex-1 bg-destructive text-white hover:bg-destructive/90 rounded-xl m-0"
                            >
                              {isCancelling ? "Đang xử lý..." : "Xác nhận hủy"}
                            </AlertDialogAction>
                          </AlertDialogFooter>
                        </div>
                      </AlertDialogContent>
                    </AlertDialog>
                  )}

                  {canRequestReturn(selectedOrder) && (
                    <button
                      type="button"
                      onClick={() => setReturnTargetOrder(selectedOrder)}
                      className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-full text-xs font-semibold border border-accent text-accent hover:bg-accent hover:text-white transition-colors"
                    >
                      <RotateCcw size={13} /> Yêu cầu đổi trả
                    </button>
                  )}

                  <StatusBadge status={selectedOrder.status} />
                  {selectedOrder.paymentStatus && <StatusBadge status={selectedOrder.paymentStatus} />}
                </div>
              </div>

              {selectedOrder.status === "PENDING_PAYMENT" && selectedOrder.paymentExpiresAt && (
                <div className="p-3.5 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-800 flex items-center justify-between gap-2 flex-wrap">
                  <span>
                    Link thanh toán có hiệu lực đến{" "}
                    <strong>{new Date(selectedOrder.paymentExpiresAt).toLocaleString("vi-VN")}</strong>.
                  </span>
                  {selectedOrder.paymentUrl && (
                    <a
                      href={selectedOrder.paymentUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="font-semibold underline text-amber-900"
                    >
                      Thanh toán ngay
                    </a>
                  )}
                </div>
              )}

              {selectedOrder.status !== "CANCELLED" && (
                <div className="bg-muted/50 border border-border rounded-xl p-4 flex items-center justify-between gap-3">
                  <div className="flex items-center gap-3">
                    <div className="w-10 h-10 rounded-full bg-card border border-border flex items-center justify-center text-accent">
                      <Truck size={18} />
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground">Vận chuyển</p>
                      <p className="text-sm font-semibold">
                        {selectedOrder.shippingStatus === "DELIVERED"
                          ? "Đã giao hàng"
                          : selectedOrder.shippingStatus === "SHIPPING"
                          ? "Đang giao hàng"
                          : "Đang chuẩn bị hàng"}
                      </p>
                    </div>
                  </div>
                  {selectedOrder.estimatedDeliveryDate && selectedOrder.shippingStatus !== "DELIVERED" && (
                    <div className="text-right">
                      <p className="text-[11px] text-muted-foreground">Dự kiến giao</p>
                      <p className="text-xs font-semibold">
                        {new Date(selectedOrder.estimatedDeliveryDate).toLocaleDateString("vi-VN")}
                      </p>
                    </div>
                  )}
                </div>
              )}

              <div>
                <h3 className="font-semibold text-sm mb-3 flex items-center gap-2">
                  <Package size={15} className="text-accent" /> Sản phẩm ({selectedOrder.items?.length || 0})
                </h3>
                <div className="border border-border rounded-xl overflow-hidden divide-y divide-border">
                  {selectedOrder.items?.map((item) => (
                    <div key={item.id} className="flex gap-3.5 items-center p-3">
                      <div className="w-12 h-12 bg-muted rounded-lg overflow-hidden shrink-0">
                        {item.productImageUrl && (
                          <img src={item.productImageUrl} alt={item.productName} className="w-full h-full object-cover" />
                        )}
                      </div>
                      <div className="flex-1 min-w-0">
                        <p className="font-medium text-sm truncate">{item.productName}</p>
                        <p className="text-xs text-muted-foreground">
                          Size {item.selectedSize || "—"}
                          {item.selectedColor ? ` · Màu ${item.selectedColor}` : ""} · SL: {item.quantity}
                        </p>
                      </div>
                      <span className="font-mono font-semibold text-xs whitespace-nowrap">
                        {fmt(item.price * item.quantity)}
                      </span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="bg-muted/40 rounded-xl p-4 space-y-2 text-xs">
                <div className="flex justify-between">
                  <span className="text-muted-foreground">Phương thức thanh toán</span>
                  <span className="font-semibold">{selectedOrder.paymentMethod}</span>
                </div>
                {typeof selectedOrder.subtotal === "number" && (
                  <div className="flex justify-between">
                    <span className="text-muted-foreground">Tạm tính</span>
                    <span className="font-mono">{fmt(selectedOrder.subtotal)}</span>
                  </div>
                )}
                {typeof selectedOrder.discountAmount === "number" && selectedOrder.discountAmount > 0 && (
                  <div className="flex justify-between text-emerald-700">
                    <span>Giảm giá voucher</span>
                    <span className="font-mono">-{fmt(selectedOrder.discountAmount)}</span>
                  </div>
                )}
                <div className="flex justify-between">
                  <span className="text-muted-foreground">Phí vận chuyển</span>
                  <span className="font-mono">{fmt(selectedOrder.shippingFee || 0)}</span>
                </div>
                <div className="flex justify-between items-center pt-3 border-t border-border text-sm font-bold">
                  <span>Tổng thanh toán</span>
                  <span className="font-mono text-lg text-accent">{fmt(selectedOrder.totalAmount)}</span>
                </div>
              </div>
            </div>
          ) : (
            <div className="flex flex-col items-center justify-center py-28 text-center bg-card rounded-2xl border border-border">
              <Receipt size={32} className="text-muted-foreground/50 mb-3" />
              <h3 className="text-base font-semibold mb-1">Chưa chọn đơn hàng</h3>
              <p className="text-xs text-muted-foreground max-w-xs">
                Chọn một đơn hàng bên trái để xem chi tiết, trạng thái giao nhận hoặc gửi yêu cầu đổi trả.
              </p>
            </div>
          )}
        </div>
      </main>

      {returnTargetOrder && (
        <ReturnRequestModal
          order={returnTargetOrder}
          onClose={() => setReturnTargetOrder(null)}
          onSuccess={() => navigate("/b2c/returns")}
        />
      )}
    </div>
  );
}

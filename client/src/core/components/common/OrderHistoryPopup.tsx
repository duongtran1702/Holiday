import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useSelector } from "react-redux";
import { Package, Clock, ChevronRight, RotateCcw } from "lucide-react";
import { RootState } from "../../store/store";
import { orderApi, OrderResponse } from "../../../features/orders/services/order.api";
import { StatusBadge } from "./StatusBadge";
import { fmt } from "../../utils/format";

interface OrderHistoryPopupProps {
  isOpen: boolean;
  onClose: () => void;
}

export function OrderHistoryPopup({ isOpen, onClose }: OrderHistoryPopupProps) {
  const navigate = useNavigate();
  const user = useSelector((state: RootState) => state.auth.user);
  const [orders, setOrders] = useState<OrderResponse[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (isOpen && user) {
      fetchOrders();
    }
  }, [isOpen, user]);

  const fetchOrders = async () => {
    setLoading(true);
    try {
      const res = await orderApi.getMyOrders();
      if (res.data) {
        setOrders(res.data);
      }
    } catch (error) {
      console.error("Error fetching orders:", error);
    } finally {
      setLoading(false);
    }
  };

  if (!isOpen) return null;

  const displayOrders = orders.slice(0, 5);

  return (
    <div className="absolute top-full mt-2 right-0 w-84 bg-card text-card-foreground rounded-2xl shadow-xl border border-border z-50 overflow-hidden flex flex-col">
      <div className="p-3.5 border-b border-border flex items-center justify-between bg-muted/40">
        <h3 className="font-semibold text-sm flex items-center gap-2">
          <Package size={15} className="text-accent" /> Đơn hàng gần đây
        </h3>
        <button
          type="button"
          onClick={() => {
            onClose();
            navigate("/b2c/returns");
          }}
          className="text-xs text-accent hover:underline inline-flex items-center gap-1 font-medium"
        >
          <RotateCcw size={12} /> Đổi trả
        </button>
      </div>

      <div className="max-h-[320px] overflow-y-auto p-2">
        {!user ? (
          <div className="py-6 px-3 text-center text-xs text-muted-foreground flex flex-col items-center gap-3">
            <Package size={28} className="text-muted-foreground/40" />
            <span>Vui lòng đăng nhập để xem đơn hàng của bạn.</span>
            <button
              type="button"
              onClick={() => {
                onClose();
                navigate("/login", { state: { from: "/b2c/orders" } });
              }}
              className="px-4 py-2 rounded-lg bg-primary text-primary-foreground text-xs font-semibold hover:bg-primary/90 transition-colors"
            >
              Đăng nhập ngay
            </button>
          </div>
        ) : loading ? (
          <div className="py-8 text-center text-xs text-muted-foreground">Đang tải...</div>
        ) : orders.length === 0 ? (
          <div className="py-8 text-center text-xs text-muted-foreground flex flex-col items-center">
            <Package size={30} className="text-muted-foreground/40 mb-2" />
            Chưa có đơn hàng nào
          </div>
        ) : (
          <div className="flex flex-col gap-1.5">
            {displayOrders.map((order) => (
              <button
                key={order.id}
                type="button"
                onClick={() => {
                  onClose();
                  navigate("/b2c/orders");
                }}
                className="w-full text-left p-3 hover:bg-muted/50 rounded-xl transition-colors border border-transparent hover:border-border"
              >
                <div className="flex justify-between items-start mb-1.5 gap-2">
                  <span className="text-xs font-mono font-bold text-foreground">#{order.orderCode}</span>
                  <StatusBadge status={order.status} />
                </div>
                <div className="flex justify-between items-center text-xs text-muted-foreground">
                  <span className="flex items-center gap-1">
                    <Clock size={11} /> {new Date(order.createdAt).toLocaleDateString("vi-VN")}
                  </span>
                  <span className="font-mono font-semibold text-foreground">{fmt(order.totalAmount)}</span>
                </div>
              </button>
            ))}
          </div>
        )}
      </div>

      {orders.length > 0 && (
        <div className="p-2 border-t border-border bg-muted/30">
          <button
            type="button"
            onClick={() => {
              onClose();
              navigate("/b2c/orders");
            }}
            className="w-full py-2 flex items-center justify-center gap-1 text-xs text-accent font-semibold hover:bg-accent/10 rounded-lg transition-colors"
          >
            Xem tất cả ({orders.length}) <ChevronRight size={14} />
          </button>
        </div>
      )}
    </div>
  );
}

import { useEffect, useState } from "react";
import { useSearchParams, useNavigate } from "react-router-dom";
import { CheckCircle2, XCircle, Clock, Loader2 } from "lucide-react";
import { orderApi } from "../../orders/services/order.api";

export function PaymentResultPage({ status }: Readonly<{ status: "success" | "cancel" }>) {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const [verifying, setVerifying] = useState(true);
  const [verifiedStatus, setVerifiedStatus] = useState<"success" | "cancel" | "invalid" | "pending">(status);

  const orderCode = searchParams.get("orderCode");

  useEffect(() => {
    if (!orderCode) {
      setVerifying(false);
      setVerifiedStatus("invalid");
      return;
    }

    let isMounted = true;
    const verify = async () => {
      try {
        for (let attempt = 1; attempt <= 3; attempt++) {
          const res = await orderApi.getMyOrders();
          const order = res.data.find((o: any) => String(o.orderCode) === String(orderCode));

          if (!order) {
            if (isMounted) setVerifiedStatus("invalid");
            break;
          }

          if (order.status === "PAID" || order.status === "CONFIRMED" || order.paymentStatus === "PAID") {
            if (isMounted) setVerifiedStatus("success");
            break;
          } else if (order.status === "CANCELLED") {
            if (isMounted) setVerifiedStatus("cancel");
            break;
          } else if (status === "cancel" && order.status === "PENDING_PAYMENT") {
            await orderApi.cancelOrder(order.id);
            if (isMounted) setVerifiedStatus("cancel");
            break;
          } else if (attempt < 3) {
            await new Promise((resolve) => setTimeout(resolve, 2000));
          } else if (isMounted) {
            setVerifiedStatus("pending");
          }
        }
      } catch (err) {
        console.error("Lỗi khi kiểm tra trạng thái thanh toán:", err);
        if (isMounted) setVerifiedStatus("pending");
      } finally {
        if (isMounted) setVerifying(false);
      }
    };

    verify();
    return () => {
      isMounted = false;
    };
  }, [orderCode, status]);

  if (verifying) {
    return (
      <div className="min-h-screen bg-background flex flex-col items-center justify-center p-4">
        <Loader2 className="w-12 h-12 text-accent animate-spin mb-4" />
        <p className="text-sm text-muted-foreground">Đang đối soát giao dịch...</p>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-background flex items-center justify-center p-4">
      <div className="bg-card border border-border p-8 rounded-2xl shadow-xl max-w-md w-full text-center space-y-6">
        <div className="flex flex-col items-center">
          <div
            className={`w-20 h-20 rounded-full flex items-center justify-center mb-5 ${
              verifiedStatus === "success"
                ? "bg-emerald-50 text-emerald-600"
                : verifiedStatus === "pending"
                ? "bg-amber-50 text-amber-600"
                : "bg-red-50 text-red-600"
            }`}
          >
            {verifiedStatus === "success" ? (
              <CheckCircle2 className="w-11 h-11" />
            ) : verifiedStatus === "pending" ? (
              <Clock className="w-11 h-11" />
            ) : (
              <XCircle className="w-11 h-11" />
            )}
          </div>
          <h1 className="text-2xl font-bold mb-2">
            {verifiedStatus === "success"
              ? "Thanh toán thành công!"
              : verifiedStatus === "pending"
              ? "Đơn hàng đang chờ xác nhận"
              : verifiedStatus === "invalid"
              ? "Giao dịch không hợp lệ"
              : "Thanh toán bị hủy"}
          </h1>
          <p className="text-sm text-muted-foreground leading-relaxed">
            {verifiedStatus === "success" ? (
              <>
                Đơn hàng <strong className="text-foreground">#{orderCode}</strong> đã được xác nhận thanh toán. Cảm ơn bạn đã tin chọn Holiday Fashion!
              </>
            ) : verifiedStatus === "pending" ? (
              <>
                Đơn hàng <strong className="text-foreground">#{orderCode}</strong> đang chờ PayOS đồng bộ webhook. Vui lòng kiểm tra lại trong Lịch sử đơn hàng sau ít phút.
              </>
            ) : verifiedStatus === "invalid" ? (
              <>
                Không tìm thấy thông tin cho đơn hàng <strong className="text-foreground">#{orderCode}</strong>.
              </>
            ) : (
              <>
                Giao dịch cho đơn hàng <strong className="text-foreground">#{orderCode}</strong> đã bị hủy và tồn kho đã được giải phóng.
              </>
            )}
          </p>
        </div>

        <div className="flex flex-col gap-2.5">
          {(verifiedStatus === "pending" || verifiedStatus === "success") && (
            <button
              type="button"
              onClick={() => navigate("/b2c/orders")}
              className="w-full py-3 bg-primary text-primary-foreground rounded-xl text-sm font-semibold hover:opacity-90 transition-opacity"
            >
              Xem đơn hàng của tôi
            </button>
          )}
          <button
            type="button"
            onClick={() => navigate("/b2c")}
            className="w-full py-3 bg-accent text-accent-foreground rounded-xl text-sm font-semibold hover:opacity-90 transition-opacity"
          >
            Quay lại Cửa hàng
          </button>
        </div>
      </div>
    </div>
  );
}

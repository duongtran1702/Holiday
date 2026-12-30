export type StatusType =
  | "PENDING"
  | "PENDING_PAYMENT"
  | "CONFIRMED"
  | "PAID"
  | "SHIPPING"
  | "DELIVERED"
  | "COMPLETED"
  | "CANCELLED"
  | "UNPAID"
  | "REFUND_PENDING"
  | "REFUNDED"
  | "REQUESTED"
  | "APPROVED"
  | "REJECTED"
  | "RECEIVED"
  | "DONE"
  | "RESOLVED"
  | "OPEN"
  | string;

const COLOR_MAP: Record<string, string> = {
  PENDING: "bg-amber-50 text-amber-800 border-amber-200",
  PENDING_PAYMENT: "bg-orange-50 text-orange-800 border-orange-200",
  UNPAID: "bg-amber-50 text-amber-800 border-amber-200",
  CONFIRMED: "bg-sky-50 text-sky-800 border-sky-200",
  PAID: "bg-emerald-50 text-emerald-800 border-emerald-200",
  SHIPPING: "bg-indigo-50 text-indigo-800 border-indigo-200",
  DELIVERED: "bg-teal-50 text-teal-800 border-teal-200",
  COMPLETED: "bg-emerald-50 text-emerald-800 border-emerald-200",
  CANCELLED: "bg-red-50 text-red-700 border-red-200",
  REQUESTED: "bg-amber-50 text-amber-800 border-amber-200",
  APPROVED: "bg-sky-50 text-sky-800 border-sky-200",
  RECEIVED: "bg-indigo-50 text-indigo-800 border-indigo-200",
  REFUND_PENDING: "bg-orange-50 text-orange-800 border-orange-200",
  REFUNDED: "bg-emerald-50 text-emerald-800 border-emerald-200",
  REJECTED: "bg-red-50 text-red-700 border-red-200",
  DONE: "bg-emerald-50 text-emerald-800 border-emerald-200",
  RESOLVED: "bg-emerald-50 text-emerald-800 border-emerald-200",
  OPEN: "bg-red-50 text-red-700 border-red-200",
};

const LABEL_MAP: Record<string, string> = {
  PENDING: "Chờ xử lý",
  PENDING_PAYMENT: "Chờ thanh toán",
  UNPAID: "Chưa thanh toán",
  CONFIRMED: "Đã xác nhận",
  PAID: "Đã thanh toán",
  SHIPPING: "Đang giao",
  DELIVERED: "Đã giao hàng",
  COMPLETED: "Hoàn thành",
  CANCELLED: "Đã hủy",
  REQUESTED: "Chờ duyệt đổi trả",
  APPROVED: "Đã duyệt trả hàng",
  RECEIVED: "Đã nhận hàng trả",
  REFUND_PENDING: "Chờ hoàn tiền",
  REFUNDED: "Đã hoàn tiền",
  REJECTED: "Từ chối đổi trả",
  DONE: "Đã hoàn tiền",
  RESOLVED: "Đã xử lý",
  OPEN: "Chưa xử lý",
};

export function StatusBadge({ status }: { status?: StatusType | null }) {
  const key = (status || "").toUpperCase();
  const cls = COLOR_MAP[key] || "bg-slate-100 text-slate-700 border-slate-200";
  const label = LABEL_MAP[key] || status || "—";

  return (
    <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium border whitespace-nowrap ${cls}`}>
      {label}
    </span>
  );
}

export function ShippingBadge({
  shippingStatus,
  orderStatus,
}: {
  shippingStatus?: string | null;
  orderStatus?: string | null;
}) {
  if (orderStatus === "CANCELLED") {
    return (
      <span className="text-xs px-2 py-0.5 rounded-full font-medium bg-slate-100 text-slate-400">
        Đã hủy
      </span>
    );
  }
  const cls =
    shippingStatus === "DELIVERED"
      ? "bg-emerald-50 text-emerald-700"
      : shippingStatus === "SHIPPING"
      ? "bg-indigo-50 text-indigo-700"
      : "bg-slate-100 text-slate-600";
  const label =
    shippingStatus === "DELIVERED"
      ? "Đã giao"
      : shippingStatus === "SHIPPING"
      ? "Đang giao"
      : "Chưa giao";

  return <span className={`text-xs px-2 py-0.5 rounded-full font-medium whitespace-nowrap ${cls}`}>{label}</span>;
}

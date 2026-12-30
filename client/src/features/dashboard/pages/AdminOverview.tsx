import {
  Users,
  ChevronRight,
  Eye,
  ShoppingBag,
  AlertTriangle,
  DollarSign,
  Loader2,
  RotateCcw,
  Banknote,
} from "lucide-react";
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer } from "recharts";
import { useQuery } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { fmt } from "../../../core/utils/format";
import { StatusBadge, ShippingBadge } from "../../../core/components/common/StatusBadge";
import { dashboardApi } from "../services/dashboard.api";

export function AdminOverview() {
  const navigate = useNavigate();
  const { data, isLoading, error } = useQuery({
    queryKey: ["dashboard_metrics"],
    queryFn: dashboardApi.getMetrics,
  });

  if (isLoading) {
    return (
      <div className="flex justify-center py-20">
        <Loader2 className="animate-spin text-accent" />
      </div>
    );
  }
  if (error || !data?.data) {
    return <div className="text-center text-destructive py-10">Lỗi tải dữ liệu dashboard</div>;
  }

  const metrics = data.data;

  return (
    <div className="space-y-5">
      {metrics.partial && (
        <div
          role="status"
          className="sticky top-0 z-20 p-3.5 rounded-xl bg-amber-50/95 backdrop-blur border border-amber-300 text-amber-900 text-xs flex items-center justify-between gap-3"
        >
          <div className="flex items-center gap-2">
            <AlertTriangle size={16} className="text-amber-700 shrink-0" />
            <span>
              <strong>Chế độ suy giảm một phần:</strong> Một số dịch vụ liên kết (hậu mãi / khách hàng) tạm thời chưa phản hồi đầy đủ. Dữ liệu lõi vẫn đang hoạt động.
            </span>
          </div>
          <button
            type="button"
            onClick={() => navigate("/admin/returns")}
            className="text-xs font-semibold underline shrink-0"
          >
            Kiểm tra đổi trả
          </button>
        </div>
      )}

      <div className="grid grid-cols-2 lg:grid-cols-3 xl:grid-cols-6 gap-3.5">
        {[
          {
            label: "Doanh thu hôm nay",
            value: fmt(metrics.todayRevenue),
            delta: "Hôm nay",
            icon: DollarSign,
            color: "text-emerald-700",
            bg: "bg-emerald-50",
            onClick: () => navigate("/admin/orders"),
          },
          {
            label: "Đơn hàng mới",
            value: String(metrics.newOrders),
            delta: "Hôm nay",
            icon: ShoppingBag,
            color: "text-sky-700",
            bg: "bg-sky-50",
            onClick: () => navigate("/admin/orders"),
          },
          {
            label: "SKU sắp hết",
            value: `${metrics.lowStockSkuCount} SKU`,
            delta: "Xem tồn kho",
            icon: AlertTriangle,
            color: "text-amber-700",
            bg: "bg-amber-50",
            onClick: () => navigate("/admin/inventory"),
          },
          {
            label: "Đổi trả chờ duyệt",
            value: String(metrics.pendingReturnsCount ?? 0),
            delta: `Tổng ${metrics.totalReturnsCount ?? 0} yêu cầu`,
            icon: RotateCcw,
            color: "text-orange-700",
            bg: "bg-orange-50",
            onClick: () => navigate("/admin/returns"),
          },
          {
            label: "Đã hoàn tiền",
            value: fmt(metrics.totalRefundedAmount ?? 0),
            delta: "Quản lý đối soát",
            icon: Banknote,
            color: "text-rose-700",
            bg: "bg-rose-50",
            onClick: () => navigate("/admin/payments"),
          },
          {
            label: "Khách hàng",
            value: String(metrics.totalCustomers ?? 0),
            delta: `+${metrics.newCustomersToday ?? 0} hôm nay`,
            icon: Users,
            color: "text-indigo-700",
            bg: "bg-indigo-50",
            onClick: () => navigate("/admin/customers"),
          },
        ].map((card) => (
          <button
            key={card.label}
            type="button"
            onClick={card.onClick}
            className="text-left bg-card border border-border hover:border-accent/50 rounded-xl p-4 transition-all"
          >
            <div className="flex items-start justify-between mb-2.5">
              <p className="text-xs text-muted-foreground font-medium">{card.label}</p>
              <div className={`w-8 h-8 ${card.bg} rounded-lg flex items-center justify-center shrink-0`}>
                <card.icon size={15} className={card.color} />
              </div>
            </div>
            <p className="text-lg font-bold font-mono">{card.value}</p>
            <p className={`text-[11px] mt-1 font-medium ${card.color}`}>{card.delta}</p>
          </button>
        ))}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div className="lg:col-span-2 bg-card border border-border rounded-xl p-5">
          <div className="flex items-center justify-between mb-4">
            <div>
              <h3 className="font-semibold text-sm">Doanh thu bán hàng</h3>
              <p className="text-xs text-muted-foreground">7 tháng gần nhất (triệu đồng)</p>
            </div>
            <span className="flex items-center gap-1.5 text-xs text-muted-foreground">
              <span className="w-2.5 h-2.5 rounded bg-accent inline-block" /> Doanh thu
            </span>
          </div>
          <ResponsiveContainer width="100%" height={200}>
            <BarChart data={metrics.revenueChartData} barGap={3}>
              <CartesianGrid strokeDasharray="3 3" stroke="rgba(0,0,0,0.06)" />
              <XAxis dataKey="month" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} tickFormatter={(v) => `${v}M`} />
              <Tooltip formatter={(v: number) => [`${v}M`, "Doanh thu"]} />
              <Bar dataKey="revenue" fill="#A16207" radius={[4, 4, 0, 0]} name="Doanh thu" />
            </BarChart>
          </ResponsiveContainer>
        </div>

        <div className="bg-card border border-border rounded-xl p-5 space-y-4">
          <h3 className="font-semibold text-sm">Trạng thái đơn hàng</h3>
          <div className="space-y-2.5">
            {metrics.orderStatusData.map((item: any) => (
              <div key={item.label}>
                <div className="flex justify-between text-xs mb-1">
                  <span className="text-muted-foreground">{item.label}</span>
                  <span className="font-mono font-medium">{item.count}</span>
                </div>
                <div className="w-full bg-muted rounded-full h-1.5">
                  <div className={`${item.color} h-1.5 rounded-full`} style={{ width: `${item.pct}%` }} />
                </div>
              </div>
            ))}
          </div>

          <div className="border-t border-border pt-3">
            <div className="flex items-center justify-between mb-2">
              <h4 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider">Cảnh báo kho thấp</h4>
              <button
                type="button"
                onClick={() => navigate("/admin/inventory")}
                className="text-xs text-accent hover:underline"
              >
                Xử lý kho
              </button>
            </div>
            <div className="space-y-1.5">
              {metrics.lowStockProducts && metrics.lowStockProducts.length > 0 ? (
                metrics.lowStockProducts.map((a: any) => (
                  <div key={a.sku} className="flex items-center justify-between">
                    <span className="text-xs font-mono text-muted-foreground">{a.sku}</span>
                    <span className={`text-xs font-bold font-mono ${a.stock <= 2 ? "text-destructive" : "text-amber-700"}`}>
                      {a.stock}
                    </span>
                  </div>
                ))
              ) : (
                <div className="text-xs text-muted-foreground italic">Không có cảnh báo.</div>
              )}
            </div>
          </div>
        </div>
      </div>

      <div className="bg-card border border-border rounded-xl overflow-hidden">
        <div className="px-5 py-3.5 border-b border-border flex items-center justify-between">
          <h3 className="font-semibold text-sm">Đơn hàng gần đây</h3>
          <button
            type="button"
            onClick={() => navigate("/admin/orders")}
            className="text-xs text-accent hover:underline flex items-center gap-1"
          >
            Xem tất cả <ChevronRight size={13} />
          </button>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-sm sticky-table">
            <thead>
              <tr>
                {["Mã đơn", "Ngày tạo", "Số SP", "Tổng tiền", "Trạng thái", "Vận chuyển", ""].map((h) => (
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
              {metrics.recentOrders.map((o) => (
                <tr key={o.id} className="hover:bg-muted/30 transition-colors">
                  <td className="px-4 py-3 font-mono text-xs text-accent font-semibold">#{o.orderCode}</td>
                  <td className="px-4 py-3 text-xs font-medium">{new Date(o.createdAt).toLocaleDateString("vi-VN")}</td>
                  <td className="px-4 py-3 text-xs text-muted-foreground">{o.items ? o.items.length : 0} sp</td>
                  <td className="px-4 py-3 font-mono text-xs font-semibold">{fmt(o.totalAmount)}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={o.status} />
                  </td>
                  <td className="px-4 py-3">
                    <ShippingBadge shippingStatus={o.shippingStatus} orderStatus={o.status} />
                  </td>
                  <td className="px-4 py-3">
                    <button
                      type="button"
                      onClick={() => navigate(`/admin/orders?orderId=${o.id}`)}
                      className="text-muted-foreground hover:text-foreground p-1"
                      title="Xem chi tiết"
                    >
                      <Eye size={14} />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

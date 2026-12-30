import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CreditCard, Receipt, Banknote, AlertTriangle, CheckCircle2, Loader2 } from "lucide-react";
import { toast } from "sonner";
import { StatusBadge } from "../../../core/components/common/StatusBadge";
import { fmt } from "../../../core/utils/format";
import { paymentApi, PaymentRefundDto } from "../services/payment.api";

type TabType = "invoices" | "refunds" | "anomalies";

export function AdminPayments() {
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<TabType>("invoices");
  const [refundStatus, setRefundStatus] = useState<string>("ALL");
  const [anomalyFilter, setAnomalyFilter] = useState<string>("OPEN");
  const [completeTarget, setCompleteTarget] = useState<PaymentRefundDto | null>(null);
  const [bankRef, setBankRef] = useState("");

  const invoicesQuery = useQuery({
    queryKey: ["admin_payment_invoices"],
    queryFn: () => paymentApi.getInvoices(0, 30),
    enabled: tab === "invoices",
  });

  const refundsQuery = useQuery({
    queryKey: ["admin_payment_refunds", refundStatus],
    queryFn: () => paymentApi.getRefunds(refundStatus, 0, 30),
    enabled: tab === "refunds",
  });

  const anomaliesQuery = useQuery({
    queryKey: ["admin_payment_anomalies", anomalyFilter],
    queryFn: () =>
      paymentApi.getAnomalies(
        anomalyFilter === "ALL" ? undefined : anomalyFilter === "RESOLVED",
        0,
        30
      ),
    enabled: tab === "anomalies",
  });

  const completeRefundMutation = useMutation({
    mutationFn: ({ id, ref }: { id: string; ref: string }) => paymentApi.completeRefund(id, ref),
    onSuccess: () => {
      toast.success("Đã xác nhận chuyển khoản hoàn tiền");
      setCompleteTarget(null);
      setBankRef("");
      queryClient.invalidateQueries({ queryKey: ["admin_payment_refunds"] });
      queryClient.invalidateQueries({ queryKey: ["dashboard_metrics"] });
    },
    onError: (err: any) => toast.error(err?.response?.data?.message || "Lỗi hoàn tất hoàn tiền"),
  });

  const resolveAnomalyMutation = useMutation({
    mutationFn: (id: string) => paymentApi.resolveAnomaly(id),
    onSuccess: () => {
      toast.success("Đã đánh dấu xử lý bất thường");
      queryClient.invalidateQueries({ queryKey: ["admin_payment_anomalies"] });
    },
    onError: (err: any) => toast.error(err?.response?.data?.message || "Lỗi cập nhật"),
  });

  const invoices = invoicesQuery.data?.data?.content || [];
  const refunds = refundsQuery.data?.data?.content || [];
  const anomalies = anomaliesQuery.data?.data?.content || [];

  return (
    <div className="space-y-4">
      <div className="sticky top-0 z-20 -mx-5 -mt-5 px-5 py-3.5 sticky-glass border-b border-border flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold flex items-center gap-2">
            <CreditCard size={20} className="text-accent" />
            Quản lý Thanh toán, Hoàn tiền & Bất thường
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            Đối soát hóa đơn PayOS, hoàn tất phiếu hoàn tiền từ đổi trả và xử lý sai lệch số tiền webhook
          </p>
        </div>

        <div className="flex gap-1.5 bg-muted p-1 rounded-xl">
          {[
            { key: "invoices", icon: Receipt, label: "Hóa đơn" },
            { key: "refunds", icon: Banknote, label: "Hoàn tiền" },
            { key: "anomalies", icon: AlertTriangle, label: "Bất thường" },
          ].map((t) => (
            <button
              key={t.key}
              type="button"
              onClick={() => setTab(t.key as TabType)}
              className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-medium transition-colors ${
                tab === t.key ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <t.icon size={13} /> {t.label}
            </button>
          ))}
        </div>
      </div>

      {tab === "invoices" && (
        <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
          <div className="max-h-[68vh] overflow-auto">
            <table className="w-full text-sm sticky-table">
              <thead>
                <tr>
                  {["Số hóa đơn", "Mã đơn", "Ngày phát hành", "Số tiền", "Mã giao dịch", "Trạng thái"].map((h) => (
                    <th key={h} className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {invoicesQuery.isLoading ? (
                  <tr>
                    <td colSpan={6} className="text-center py-12"><Loader2 className="animate-spin mx-auto text-accent" /></td>
                  </tr>
                ) : invoices.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="text-center py-10 text-muted-foreground">Chưa có hóa đơn nào.</td>
                  </tr>
                ) : (
                  invoices.map((inv) => (
                    <tr key={inv.id} className="hover:bg-muted/30">
                      <td className="px-4 py-3 font-mono text-xs font-semibold text-accent">{inv.invoiceNumber}</td>
                      <td className="px-4 py-3 font-mono text-xs text-muted-foreground">{inv.orderId}</td>
                      <td className="px-4 py-3 text-xs">{new Date(inv.issuedDate).toLocaleString("vi-VN")}</td>
                      <td className="px-4 py-3 font-mono text-xs font-semibold">{fmt(inv.totalAmount)}</td>
                      <td className="px-4 py-3 font-mono text-xs text-muted-foreground">{inv.transactionReference || "—"}</td>
                      <td className="px-4 py-3"><StatusBadge status={inv.paymentStatus} /></td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {tab === "refunds" && (
        <div className="space-y-3">
          <div className="flex gap-1.5">
            {[
              { key: "ALL", label: "Tất cả" },
              { key: "PENDING", label: "Chờ chuyển khoản" },
              { key: "DONE", label: "Đã hoàn tất" },
            ].map((f) => (
              <button
                key={f.key}
                type="button"
                onClick={() => setRefundStatus(f.key)}
                className={`text-xs px-3 py-1.5 rounded-lg border ${
                  refundStatus === f.key ? "bg-primary text-primary-foreground border-primary" : "bg-card border-border text-muted-foreground"
                }`}
              >
                {f.label}
              </button>
            ))}
          </div>

          <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
            <div className="max-h-[62vh] overflow-auto">
              <table className="w-full text-sm sticky-table">
                <thead>
                  <tr>
                    {["Mã đơn", "Lý do", "Số tiền hoàn", "Mã tham chiếu NH", "Trạng thái", "Thao tác"].map((h) => (
                      <th key={h} className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {refundsQuery.isLoading ? (
                    <tr><td colSpan={6} className="text-center py-12"><Loader2 className="animate-spin mx-auto text-accent" /></td></tr>
                  ) : refunds.length === 0 ? (
                    <tr><td colSpan={6} className="text-center py-10 text-muted-foreground">Không có phiếu hoàn tiền nào.</td></tr>
                  ) : (
                    refunds.map((rf) => (
                      <tr key={rf.id} className="hover:bg-muted/30">
                        <td className="px-4 py-3 font-mono text-xs">{rf.orderId}</td>
                        <td className="px-4 py-3 text-xs">{rf.reason || "Hoàn tiền đổi trả"}</td>
                        <td className="px-4 py-3 font-mono text-xs font-bold text-accent">{fmt(rf.amount)}</td>
                        <td className="px-4 py-3 font-mono text-xs">{rf.bankReference || "—"}</td>
                        <td className="px-4 py-3"><StatusBadge status={rf.status} /></td>
                        <td className="px-4 py-3">
                          {rf.status === "PENDING" ? (
                            <button
                              type="button"
                              onClick={() => {
                                setCompleteTarget(rf);
                                setBankRef("");
                              }}
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-emerald-50 text-emerald-700 border border-emerald-200 text-xs font-medium hover:bg-emerald-100"
                            >
                              <CheckCircle2 size={12} /> Xác nhận đã chuyển
                            </button>
                          ) : (
                            <span className="text-xs text-muted-foreground">
                              {rf.processedAt ? new Date(rf.processedAt).toLocaleDateString("vi-VN") : "Đã xong"}
                            </span>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {tab === "anomalies" && (
        <div className="space-y-3">
          <div className="flex gap-1.5">
            {[
              { key: "OPEN", label: "Chưa xử lý" },
              { key: "RESOLVED", label: "Đã xử lý" },
              { key: "ALL", label: "Tất cả" },
            ].map((f) => (
              <button
                key={f.key}
                type="button"
                onClick={() => setAnomalyFilter(f.key)}
                className={`text-xs px-3 py-1.5 rounded-lg border ${
                  anomalyFilter === f.key ? "bg-primary text-primary-foreground border-primary" : "bg-card border-border text-muted-foreground"
                }`}
              >
                {f.label}
              </button>
            ))}
          </div>

          <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
            <div className="max-h-[62vh] overflow-auto">
              <table className="w-full text-sm sticky-table">
                <thead>
                  <tr>
                    {["Mã đơn", "Loại bất thường", "Số tiền kỳ vọng", "Thực nhận", "Thời gian", "Trạng thái", "Thao tác"].map((h) => (
                      <th key={h} className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {anomaliesQuery.isLoading ? (
                    <tr><td colSpan={7} className="text-center py-12"><Loader2 className="animate-spin mx-auto text-accent" /></td></tr>
                  ) : anomalies.length === 0 ? (
                    <tr><td colSpan={7} className="text-center py-10 text-muted-foreground">Không ghi nhận bất thường nào.</td></tr>
                  ) : (
                    anomalies.map((an) => (
                      <tr key={an.id} className="hover:bg-muted/30">
                        <td className="px-4 py-3 font-mono text-xs font-semibold text-accent">#{an.orderCode}</td>
                        <td className="px-4 py-3 text-xs font-mono">{an.type}</td>
                        <td className="px-4 py-3 font-mono text-xs">{fmt(an.expectedAmount)}</td>
                        <td className="px-4 py-3 font-mono text-xs font-bold text-destructive">{fmt(an.receivedAmount)}</td>
                        <td className="px-4 py-3 text-xs">{new Date(an.createdAt).toLocaleString("vi-VN")}</td>
                        <td className="px-4 py-3"><StatusBadge status={an.resolved ? "RESOLVED" : "OPEN"} /></td>
                        <td className="px-4 py-3">
                          {!an.resolved && (
                            <button
                              type="button"
                              onClick={() => resolveAnomalyMutation.mutate(an.id)}
                              disabled={resolveAnomalyMutation.isPending}
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-primary text-primary-foreground text-xs font-medium hover:opacity-90"
                            >
                              Đánh dấu đã xử lý
                            </button>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {completeTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card border border-border rounded-2xl w-full max-w-md p-5 space-y-4 shadow-2xl">
            <h3 className="text-lg font-bold">Xác nhận hoàn tiền {fmt(completeTarget.amount)}</h3>
            <p className="text-xs text-muted-foreground">Nhập mã giao dịch / sao kê ngân hàng để lưu vết đối soát.</p>
            <input
              type="text"
              value={bankRef}
              onChange={(e) => setBankRef(e.target.value)}
              placeholder="VD: FT263450019283"
              className="w-full px-3 py-2 text-sm bg-input-background border border-border rounded-xl font-mono"
            />
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setCompleteTarget(null)}
                className="px-4 py-2 text-xs font-medium rounded-lg border border-border hover:bg-muted"
              >
                Hủy
              </button>
              <button
                type="button"
                disabled={completeRefundMutation.isPending}
                onClick={() => completeRefundMutation.mutate({ id: completeTarget.id, ref: bankRef.trim() })}
                className="px-4 py-2 text-xs font-semibold rounded-lg bg-accent text-accent-foreground disabled:opacity-50"
              >
                {completeRefundMutation.isPending ? "Đang lưu..." : "Xác nhận hoàn tất"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

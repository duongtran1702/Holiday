import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, X, PackageCheck, Eye, Loader2, RotateCcw } from "lucide-react";
import { toast } from "sonner";
import { StatusBadge } from "../../../core/components/common/StatusBadge";
import { PageControls } from "../../../core/components/common/PageControls";
import { fmt } from "../../../core/utils/format";
import { getImageUrl } from "../../../core/utils/callApi";
import {
  aftersalesApi,
  ItemCondition,
  RETURN_REASON_LABELS,
  ReturnResponseDto,
} from "../services/aftersales.api";

export function AdminReturns() {
  const queryClient = useQueryClient();
  const [page, setPage] = useState(0);
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [selected, setSelected] = useState<ReturnResponseDto | null>(null);
  const [rejectTarget, setRejectTarget] = useState<ReturnResponseDto | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [receiveTarget, setReceiveTarget] = useState<ReturnResponseDto | null>(null);
  const [condition, setCondition] = useState<ItemCondition>("RESELLABLE");

  const { data, isLoading, error } = useQuery({
    queryKey: ["admin_returns", page],
    queryFn: () => aftersalesApi.getAllReturns(page, 20),
  });

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ["admin_returns"] });
    queryClient.invalidateQueries({ queryKey: ["dashboard_metrics"] });
  };

  const approveMutation = useMutation({
    mutationFn: (id: string) => aftersalesApi.approveReturn(id),
    onSuccess: () => {
      toast.success("Đã duyệt yêu cầu đổi trả");
      invalidate();
    },
    onError: (err: any) => toast.error(err?.response?.data?.message || "Không thể duyệt yêu cầu"),
  });

  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => aftersalesApi.rejectReturn(id, reason),
    onSuccess: () => {
      toast.success("Đã từ chối yêu cầu đổi trả");
      setRejectTarget(null);
      setRejectReason("");
      invalidate();
    },
    onError: (err: any) => toast.error(err?.response?.data?.message || "Không thể từ chối"),
  });

  const receiveMutation = useMutation({
    mutationFn: ({ id, cond }: { id: string; cond: ItemCondition }) => aftersalesApi.receiveReturn(id, cond),
    onSuccess: () => {
      toast.success("Đã xác nhận nhận hàng trả & cập nhật hoàn kho/hoàn tiền");
      setReceiveTarget(null);
      invalidate();
    },
    onError: (err: any) => toast.error(err?.response?.data?.message || "Lỗi xác nhận nhận hàng"),
  });

  const rows = data?.data?.content || [];
  const totalPages = data?.data?.totalPages || 0;
  const filteredRows = statusFilter === "ALL" ? rows : rows.filter((r) => r.status === statusFilter);

  return (
    <div className="space-y-4">
      <div className="sticky top-0 z-20 -mx-5 -mt-5 px-5 py-3.5 sticky-glass border-b border-border flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold flex items-center gap-2">
            <RotateCcw size={20} className="text-accent" />
            Quản lý Đổi trả & Hoàn hàng
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            Duyệt yêu cầu đổi trả 7 ngày, kiểm định chất lượng hàng trả và kích hoạt hoàn kho / hoàn tiền
          </p>
        </div>

        <div className="flex gap-1.5 flex-wrap">
          {[
            { key: "ALL", label: "Tất cả" },
            { key: "REQUESTED", label: "Chờ duyệt" },
            { key: "APPROVED", label: "Đã duyệt" },
            { key: "RECEIVED", label: "Đã nhận hàng" },
            { key: "REFUNDED", label: "Đã hoàn tiền" },
            { key: "REJECTED", label: "Từ chối" },
          ].map((s) => (
            <button
              key={s.key}
              type="button"
              onClick={() => setStatusFilter(s.key)}
              className={`text-xs px-3 py-1.5 rounded-lg border transition-colors ${
                statusFilter === s.key
                  ? "bg-primary text-primary-foreground border-primary"
                  : "bg-card border-border text-muted-foreground hover:text-foreground"
              }`}
            >
              {s.label}
            </button>
          ))}
        </div>
      </div>

      <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
        <div className="max-h-[68vh] overflow-auto">
          <table className="w-full text-sm sticky-table">
            <thead>
              <tr>
                {["Đơn hàng", "Ngày tạo", "Hình thức", "Lý do", "Giá trị hoàn", "Trạng thái", "Thao tác"].map((h) => (
                  <th
                    key={h}
                    className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider"
                  >
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {isLoading ? (
                <tr>
                  <td colSpan={7} className="text-center py-12">
                    <Loader2 className="animate-spin mx-auto text-accent" />
                  </td>
                </tr>
              ) : error ? (
                <tr>
                  <td colSpan={7} className="text-center py-10 text-destructive">
                    Lỗi tải danh sách đổi trả
                  </td>
                </tr>
              ) : filteredRows.length === 0 ? (
                <tr>
                  <td colSpan={7} className="text-center py-10 text-muted-foreground text-sm">
                    Không có yêu cầu đổi trả phù hợp.
                  </td>
                </tr>
              ) : (
                filteredRows.map((ret) => (
                  <tr key={ret.id} className="hover:bg-muted/30 transition-colors">
                    <td className="px-4 py-3 font-mono text-xs font-semibold text-accent">#{ret.orderCode}</td>
                    <td className="px-4 py-3 text-xs">{new Date(ret.createdAt).toLocaleString("vi-VN")}</td>
                    <td className="px-4 py-3 text-xs font-medium">
                      {ret.resolution === "EXCHANGE" ? "Đổi hàng" : "Hoàn tiền"}
                    </td>
                    <td className="px-4 py-3 text-xs">{RETURN_REASON_LABELS[ret.reasonCode] || ret.reasonCode}</td>
                    <td className="px-4 py-3 font-mono text-xs font-semibold">
                      {ret.refundAmount ? fmt(ret.refundAmount) : "—"}
                    </td>
                    <td className="px-4 py-3">
                      <StatusBadge status={ret.status} />
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => setSelected(ret)}
                          title="Xem chi tiết"
                          className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
                        >
                          <Eye size={14} />
                        </button>
                        {ret.status === "REQUESTED" && (
                          <>
                            <button
                              type="button"
                              onClick={() => approveMutation.mutate(ret.id)}
                              disabled={approveMutation.isPending}
                              title="Duyệt yêu cầu"
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-emerald-50 text-emerald-700 border border-emerald-200 text-xs font-medium hover:bg-emerald-100 transition-colors"
                            >
                              <Check size={12} /> Duyệt
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                setRejectTarget(ret);
                                setRejectReason("Sản phẩm không đủ điều kiện đổi trả");
                              }}
                              title="Từ chối"
                              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-red-50 text-red-700 border border-red-200 text-xs font-medium hover:bg-red-100 transition-colors"
                            >
                              <X size={12} /> Từ chối
                            </button>
                          </>
                        )}
                        {ret.status === "APPROVED" && (
                          <button
                            type="button"
                            onClick={() => {
                              setReceiveTarget(ret);
                              setCondition("RESELLABLE");
                            }}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-indigo-50 text-indigo-700 border border-indigo-200 text-xs font-medium hover:bg-indigo-100 transition-colors"
                          >
                            <PackageCheck size={12} /> Nhận hàng
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <PageControls page={page} totalPages={totalPages} onPageChange={setPage} />
      </div>

      {selected && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card border border-border rounded-2xl w-full max-w-2xl max-h-[88vh] overflow-y-auto shadow-2xl">
            <div className="sticky top-0 sticky-glass-card px-5 py-4 border-b border-border flex items-center justify-between">
              <div>
                <h3 className="text-lg font-bold">Chi tiết đổi trả — Đơn #{selected.orderCode}</h3>
                <p className="text-xs text-muted-foreground">ID: {selected.id}</p>
              </div>
              <button type="button" onClick={() => setSelected(null)} className="p-1.5 rounded-full hover:bg-muted">
                <X size={18} />
              </button>
            </div>
            <div className="p-5 space-y-4">
              <div className="grid grid-cols-2 gap-3 text-xs">
                <div className="p-3 rounded-xl bg-muted/40 border border-border/60 space-y-1">
                  <p className="text-muted-foreground uppercase">Trạng thái</p>
                  <StatusBadge status={selected.status} />
                </div>
                <div className="p-3 rounded-xl bg-muted/40 border border-border/60 space-y-1">
                  <p className="text-muted-foreground uppercase">Tài khoản nhận hoàn tiền</p>
                  <p className="font-mono font-medium">{selected.maskedRefundBankInfo || "Không áp dụng"}</p>
                </div>
              </div>

              <div className="space-y-2">
                <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">Sản phẩm yêu cầu trả</p>
                {selected.items.map((item) => (
                  <div key={item.id} className="flex items-center gap-3 p-3 rounded-xl border border-border">
                    <img
                      src={getImageUrl(item.imageUrl) || "https://placehold.co/64x64?text=Holiday"}
                      alt={item.productName}
                      className="w-12 h-12 rounded-lg object-cover border border-border"
                    />
                    <div className="flex-1 min-w-0">
                      <p className="text-sm font-medium truncate">{item.productName}</p>
                      <p className="text-xs text-muted-foreground">
                        Size {item.selectedSize || "—"}
                        {item.selectedColor ? ` · Màu ${item.selectedColor}` : ""} · SL: {item.quantity}
                      </p>
                    </div>
                    <span className="font-mono text-xs font-semibold">{fmt(item.unitPrice)}</span>
                  </div>
                ))}
              </div>

              {selected.photoUrls && selected.photoUrls.length > 0 && (
                <div className="space-y-2">
                  <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">Ảnh minh chứng</p>
                  <div className="flex flex-wrap gap-2">
                    {selected.photoUrls.map((url, i) => (
                      <a key={`${url}-${i}`} href={getImageUrl(url)} target="_blank" rel="noreferrer">
                        <img
                          src={getImageUrl(url)}
                          alt={`Minh chứng ${i + 1}`}
                          className="w-20 h-20 object-cover rounded-lg border border-border hover:border-accent"
                        />
                      </a>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {rejectTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card border border-border rounded-2xl w-full max-w-md p-5 space-y-4 shadow-2xl">
            <h3 className="text-lg font-bold">Từ chối yêu cầu #{rejectTarget.orderCode}</h3>
            <textarea
              rows={3}
              value={rejectReason}
              onChange={(e) => setRejectReason(e.target.value)}
              placeholder="Nhập lý do từ chối..."
              className="w-full px-3 py-2 text-sm bg-input-background border border-border rounded-xl"
            />
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setRejectTarget(null)}
                className="px-4 py-2 text-xs font-medium rounded-lg border border-border hover:bg-muted"
              >
                Hủy
              </button>
              <button
                type="button"
                disabled={rejectMutation.isPending || !rejectReason.trim()}
                onClick={() => rejectMutation.mutate({ id: rejectTarget.id, reason: rejectReason.trim() })}
                className="px-4 py-2 text-xs font-semibold rounded-lg bg-destructive text-destructive-foreground disabled:opacity-50"
              >
                Xác nhận từ chối
              </button>
            </div>
          </div>
        </div>
      )}

      {receiveTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card border border-border rounded-2xl w-full max-w-md p-5 space-y-4 shadow-2xl">
            <h3 className="text-lg font-bold">Kiểm định hàng hoàn #{receiveTarget.orderCode}</h3>
            <p className="text-xs text-muted-foreground">
              Chọn tình trạng thực tế của sản phẩm khi nhập kho. Hàng còn nguyên vẹn sẽ tự động cộng lại tồn kho.
            </p>
            <div className="space-y-2">
              {[
                { value: "RESELLABLE", label: "Còn bán lại được (Tự động hoàn tồn kho)" },
                { value: "NOT_RESELLABLE", label: "Hư hỏng / Không thể bán lại" },
              ].map((opt) => (
                <button
                  key={opt.value}
                  type="button"
                  onClick={() => setCondition(opt.value as ItemCondition)}
                  className={`w-full text-left px-3.5 py-2.5 rounded-xl border text-xs font-medium transition-colors ${
                    condition === opt.value ? "border-accent bg-accent/10 text-foreground" : "border-border hover:bg-muted/50"
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setReceiveTarget(null)}
                className="px-4 py-2 text-xs font-medium rounded-lg border border-border hover:bg-muted"
              >
                Hủy
              </button>
              <button
                type="button"
                disabled={receiveMutation.isPending}
                onClick={() => receiveMutation.mutate({ id: receiveTarget.id, cond: condition })}
                className="px-4 py-2 text-xs font-semibold rounded-lg bg-primary text-primary-foreground disabled:opacity-50"
              >
                {receiveMutation.isPending ? "Đang xử lý..." : "Xác nhận nhận hàng"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

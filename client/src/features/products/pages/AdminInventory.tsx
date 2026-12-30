import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Boxes, AlertTriangle, History, SlidersHorizontal, Loader2, Search } from "lucide-react";
import { toast } from "sonner";
import { LowStockVariantDto, productService } from "../services/productService";
import { PageControls } from "../../../core/components/common/PageControls";

export function AdminInventory() {
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<"low-stock" | "movements">("low-stock");
  const [variantFilter, setVariantFilter] = useState("");
  const [page, setPage] = useState(0);
  const [adjustTarget, setAdjustTarget] = useState<LowStockVariantDto | null>(null);
  const [mode, setMode] = useState<"delta" | "quantity">("delta");
  const [valueInput, setValueInput] = useState<number>(10);
  const [reason, setReason] = useState("MANUAL_RESTOCK");

  const lowStockQuery = useQuery({
    queryKey: ["admin_low_stock"],
    queryFn: productService.getLowStockVariants,
  });

  const movementsQuery = useQuery({
    queryKey: ["admin_stock_movements", variantFilter, page],
    queryFn: () =>
      productService.getStockMovements({
        variantId: variantFilter.trim() || undefined,
        page,
        size: 25,
      }),
    enabled: tab === "movements",
  });

  const adjustMutation = useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: { delta?: number; quantity?: number; reason?: string } }) =>
      productService.adjustVariantStock(id, payload),
    onSuccess: () => {
      toast.success("Đã cập nhật tồn kho biến thể");
      setAdjustTarget(null);
      queryClient.invalidateQueries({ queryKey: ["admin_low_stock"] });
      queryClient.invalidateQueries({ queryKey: ["admin_stock_movements"] });
      queryClient.invalidateQueries({ queryKey: ["dashboard_metrics"] });
    },
    onError: (err: any) => toast.error(err?.response?.data?.message || "Lỗi cập nhật tồn kho"),
  });

  const lowStockList = lowStockQuery.data?.data || [];
  const movementsPage = movementsQuery.data?.data;
  const movements = movementsPage?.content || [];

  const handleConfirmAdjust = () => {
    if (!adjustTarget) return;
    adjustMutation.mutate({
      id: adjustTarget.variantId,
      payload:
        mode === "delta"
          ? { delta: valueInput, reason: reason.trim() || "MANUAL_RESTOCK" }
          : { quantity: valueInput, reason: reason.trim() || "MANUAL_AUDIT" },
    });
  };

  return (
    <div className="space-y-4">
      <div className="sticky top-0 z-20 -mx-5 -mt-5 px-5 py-3.5 sticky-glass border-b border-border flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold flex items-center gap-2">
            <Boxes size={20} className="text-accent" />
            Quản lý Tồn kho & Sổ biến động (Ledger)
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            Cảnh báo SKU dưới ngưỡng an toàn và nhật ký cộng/trừ tồn kho nguyên tử
          </p>
        </div>

        <div className="flex gap-1.5 bg-muted p-1 rounded-xl">
          <button
            type="button"
            onClick={() => setTab("low-stock")}
            className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-medium transition-colors ${
              tab === "low-stock" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
            }`}
          >
            <AlertTriangle size={13} className="text-amber-600" />
            Sắp hết hàng ({lowStockList.length})
          </button>
          <button
            type="button"
            onClick={() => setTab("movements")}
            className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-medium transition-colors ${
              tab === "movements" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
            }`}
          >
            <History size={13} />
            Lịch sử biến động
          </button>
        </div>
      </div>

      {tab === "low-stock" && (
        <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
          <div className="max-h-[68vh] overflow-auto">
            <table className="w-full text-sm sticky-table">
              <thead>
                <tr>
                  {["SKU", "Sản phẩm", "Phân loại", "Tồn hiện tại", "Ngưỡng tối thiểu", "Thao tác"].map((h) => (
                    <th key={h} className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {lowStockQuery.isLoading ? (
                  <tr><td colSpan={6} className="text-center py-12"><Loader2 className="animate-spin mx-auto text-accent" /></td></tr>
                ) : lowStockList.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="text-center py-10 text-muted-foreground text-sm">
                      Tất cả SKU đều đang trên ngưỡng cảnh báo.
                    </td>
                  </tr>
                ) : (
                  lowStockList.map((v) => (
                    <tr key={v.variantId} className="hover:bg-muted/30">
                      <td className="px-4 py-3 font-mono text-xs font-semibold text-accent">{v.sku}</td>
                      <td className="px-4 py-3 text-sm font-medium">{v.productName}</td>
                      <td className="px-4 py-3 text-xs text-muted-foreground">
                        {v.color ? `Size ${v.size} · Màu ${v.color}` : `Size ${v.size}`}
                      </td>
                      <td className="px-4 py-3 font-mono text-sm font-bold text-destructive">{v.quantity}</td>
                      <td className="px-4 py-3 font-mono text-xs text-muted-foreground">{v.lowStockThreshold}</td>
                      <td className="px-4 py-3">
                        <div className="flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setAdjustTarget(v);
                              setMode("delta");
                              setValueInput(10);
                              setReason("MANUAL_RESTOCK");
                            }}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-primary text-primary-foreground text-xs font-medium hover:opacity-90"
                          >
                            <SlidersHorizontal size={12} /> Điều chỉnh
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setVariantFilter(v.variantId);
                              setPage(0);
                              setTab("movements");
                            }}
                            className="px-2.5 py-1 rounded-lg border border-border text-xs hover:bg-muted"
                          >
                            Xem ledger
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {tab === "movements" && (
        <div className="space-y-3">
          <div className="flex items-center gap-2">
            <div className="relative">
              <Search size={13} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
              <input
                value={variantFilter}
                onChange={(e) => {
                  setPage(0);
                  setVariantFilter(e.target.value);
                }}
                placeholder="Lọc theo Variant ID..."
                className="text-xs pl-8 pr-3 py-1.5 bg-card border border-border rounded-lg w-64"
              />
            </div>
            {variantFilter && (
              <button
                type="button"
                onClick={() => setVariantFilter("")}
                className="text-xs text-accent hover:underline"
              >
                Xóa lọc
              </button>
            )}
          </div>

          <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
            <div className="max-h-[62vh] overflow-auto">
              <table className="w-full text-sm sticky-table">
                <thead>
                  <tr>
                    {["Thời gian", "Variant ID", "Thay đổi", "Lý do", "Tham chiếu", "Người thực hiện"].map((h) => (
                      <th key={h} className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {movementsQuery.isLoading ? (
                    <tr><td colSpan={6} className="text-center py-12"><Loader2 className="animate-spin mx-auto text-accent" /></td></tr>
                  ) : movements.length === 0 ? (
                    <tr><td colSpan={6} className="text-center py-10 text-muted-foreground">Chưa có biến động tồn kho nào.</td></tr>
                  ) : (
                    movements.map((m) => (
                      <tr key={m.id} className="hover:bg-muted/30">
                        <td className="px-4 py-3 font-mono text-xs whitespace-nowrap">
                          {new Date(m.createdAt).toLocaleString("vi-VN")}
                        </td>
                        <td className="px-4 py-3 font-mono text-xs text-muted-foreground">{m.variantId}</td>
                        <td className="px-4 py-3 font-mono text-xs font-bold">
                          <span className={m.delta >= 0 ? "text-emerald-600" : "text-destructive"}>
                            {m.delta >= 0 ? `+${m.delta}` : m.delta}
                          </span>
                        </td>
                        <td className="px-4 py-3 text-xs font-mono">{m.reason}</td>
                        <td className="px-4 py-3 font-mono text-xs text-muted-foreground">
                          {m.refType} · {m.refId}
                        </td>
                        <td className="px-4 py-3 text-xs">{m.actorId || "SYSTEM"}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>

            <PageControls
              page={page}
              totalPages={movementsPage?.totalPages || 0}
              onPageChange={setPage}
            />
          </div>
        </div>
      )}

      {adjustTarget && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4" role="dialog" aria-modal="true">
          <div className="bg-card border border-border rounded-2xl w-full max-w-md p-5 space-y-4 shadow-2xl">
            <div>
              <h3 className="text-lg font-bold">Điều chỉnh tồn kho — {adjustTarget.sku}</h3>
              <p className="text-xs text-muted-foreground mt-0.5">
                {adjustTarget.productName} ({adjustTarget.color ? `Size ${adjustTarget.size} · ${adjustTarget.color}` : `Size ${adjustTarget.size}`}) · Hiện tại: <strong>{adjustTarget.quantity}</strong>
              </p>
            </div>

            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => {
                  setMode("delta");
                  setValueInput(10);
                }}
                className={`py-2 rounded-xl border text-xs font-medium ${
                  mode === "delta" ? "border-primary bg-primary text-primary-foreground" : "border-border"
                }`}
              >
                Cộng / trừ (Delta)
              </button>
              <button
                type="button"
                onClick={() => {
                  setMode("quantity");
                  setValueInput(adjustTarget.quantity);
                }}
                className={`py-2 rounded-xl border text-xs font-medium ${
                  mode === "quantity" ? "border-primary bg-primary text-primary-foreground" : "border-border"
                }`}
              >
                Đặt tồn kho trực tiếp
              </button>
            </div>

            <div className="space-y-1.5">
              <label className="text-xs font-medium text-muted-foreground block">
                {mode === "delta" ? "Số lượng thay đổi (+/-)" : "Số lượng tồn kho mới"}
              </label>
              <input
                type="number"
                value={valueInput}
                onChange={(e) => setValueInput(parseInt(e.target.value, 10) || 0)}
                className="w-full px-3 py-2 text-sm bg-input-background border border-border rounded-xl font-mono"
              />
            </div>

            <div className="space-y-1.5">
              <label className="text-xs font-medium text-muted-foreground block">Lý do điều chỉnh</label>
              <input
                type="text"
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                placeholder="MANUAL_RESTOCK"
                className="w-full px-3 py-2 text-sm bg-input-background border border-border rounded-xl"
              />
            </div>

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setAdjustTarget(null)}
                className="px-4 py-2 text-xs font-medium rounded-lg border border-border hover:bg-muted"
              >
                Hủy
              </button>
              <button
                type="button"
                disabled={adjustMutation.isPending}
                onClick={handleConfirmAdjust}
                className="px-4 py-2 text-xs font-semibold rounded-lg bg-accent text-accent-foreground disabled:opacity-50"
              >
                {adjustMutation.isPending ? "Đang lưu..." : "Lưu điều chỉnh"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

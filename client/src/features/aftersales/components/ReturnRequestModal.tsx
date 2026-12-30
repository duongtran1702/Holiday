import React, { useState } from "react";
import { X, Upload, Loader2, RotateCcw, ImagePlus, Trash2, AlertCircle } from "lucide-react";
import { toast } from "sonner";
import { getImageUrl } from "../../../core/utils/callApi";
import { fmt } from "../../../core/utils/format";
import { productService } from "../../products/services/productService";
import {
  aftersalesApi,
  RETURN_REASON_LABELS,
  ReturnReasonCode,
  ReturnResolution,
} from "../services/aftersales.api";

interface ReturnRequestModalProps {
  order: any;
  onClose: () => void;
  onSuccess: () => void;
}

export function ReturnRequestModal({ order, onClose, onSuccess }: ReturnRequestModalProps) {
  const [selectedQty, setSelectedQty] = useState<Record<string, number>>(() => {
    const init: Record<string, number> = {};
    (order.items || []).forEach((item: any) => {
      if (item.id) init[item.id] = 0;
    });
    return init;
  });
  const [reasonCode, setReasonCode] = useState<ReturnReasonCode>("SIZE_TOO_SMALL");
  const [resolution, setResolution] = useState<ReturnResolution>("REFUND");
  const [refundBankInfo, setRefundBankInfo] = useState("");
  const [note, setNote] = useState("");
  const [photoUrls, setPhotoUrls] = useState<string[]>([]);
  const [uploading, setUploading] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  const selectedItems = (order.items || [])
    .filter((item: any) => (selectedQty[item.id] || 0) > 0)
    .map((item: any) => ({
      orderItemId: item.id,
      quantity: selectedQty[item.id],
    }));

  const handleUploadPhoto = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (photoUrls.length >= 5) {
      toast.error("Chỉ được đính kèm tối đa 5 ảnh minh chứng");
      return;
    }
    try {
      setUploading(true);
      const res = await productService.uploadImage(file);
      if (res?.mediaUrl) {
        setPhotoUrls((prev) => [...prev, res.mediaUrl]);
        toast.success("Đã tải ảnh minh chứng");
      }
    } catch {
      toast.error("Tải ảnh lên thất bại");
    } finally {
      setUploading(false);
      e.target.value = "";
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (selectedItems.length === 0) {
      toast.error("Vui lòng chọn ít nhất 1 sản phẩm và số lượng cần đổi/trả");
      return;
    }
    if (resolution === "REFUND" && !refundBankInfo.trim()) {
      toast.error("Vui lòng nhập thông tin tài khoản nhận hoàn tiền");
      return;
    }

    try {
      setSubmitting(true);
      await aftersalesApi.createReturn({
        orderId: order.id,
        reasonCode,
        resolution,
        note: note.trim() || undefined,
        refundBankInfo: resolution === "REFUND" ? refundBankInfo.trim() : undefined,
        photoUrls,
        items: selectedItems,
      });
      toast.success("Đã gửi yêu cầu đổi trả thành công");
      onSuccess();
      onClose();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Không thể gửi yêu cầu đổi trả");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/55 backdrop-blur-xs p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="return-modal-title"
    >
      <div className="bg-card text-card-foreground rounded-2xl w-full max-w-2xl max-h-[90vh] flex flex-col border border-border shadow-2xl overflow-hidden">
        <div className="sticky top-0 z-10 sticky-glass-card px-6 py-4 border-b border-border flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-full bg-accent/10 text-accent flex items-center justify-center">
              <RotateCcw size={18} />
            </div>
            <div>
              <h2 id="return-modal-title" className="text-lg font-bold">
                Yêu cầu đổi trả — Đơn #{order.orderCode}
              </h2>
              <p className="text-xs text-muted-foreground">Áp dụng trong 7 ngày kể từ khi nhận hàng</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng hộp thoại đổi trả"
            className="w-8 h-8 rounded-full flex items-center justify-center text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
          >
            <X size={18} />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="flex-1 overflow-y-auto p-6 space-y-5">
          <div className="space-y-2.5">
            <label className="text-xs font-semibold uppercase tracking-wider text-muted-foreground block">
              1. Chọn sản phẩm & số lượng trả
            </label>
            <div className="space-y-2.5">
              {(order.items || []).map((item: any) => {
                const maxQty = item.quantity || 1;
                const currentQty = selectedQty[item.id] || 0;
                return (
                  <div
                    key={item.id || `${item.productId}-${item.selectedSize}`}
                    className={`flex items-center gap-3 p-3 rounded-xl border transition-colors ${
                      currentQty > 0 ? "border-accent bg-accent/5" : "border-border bg-background/50"
                    }`}
                  >
                    <img
                      src={getImageUrl(item.productImageUrl) || "https://placehold.co/80x80?text=Holiday"}
                      alt={item.productName}
                      className="w-14 h-14 object-cover rounded-lg border border-border shrink-0"
                    />
                    <div className="flex-1 min-w-0">
                      <p className="text-sm font-semibold truncate">{item.productName}</p>
                      <p className="text-xs text-muted-foreground mt-0.5">
                        Size {item.selectedSize || "—"}
                        {item.selectedColor ? ` · Màu ${item.selectedColor}` : ""} · Đơn giá {fmt(item.price)}
                      </p>
                      <p className="text-[11px] text-muted-foreground mt-0.5">Đã mua: {maxQty}</p>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <button
                        type="button"
                        onClick={() =>
                          setSelectedQty((prev) => ({
                            ...prev,
                            [item.id]: Math.max(0, (prev[item.id] || 0) - 1),
                          }))
                        }
                        className="w-7 h-7 rounded-lg border border-border bg-card hover:bg-muted flex items-center justify-center font-medium"
                      >
                        -
                      </button>
                      <span className="w-6 text-center text-sm font-mono font-semibold">{currentQty}</span>
                      <button
                        type="button"
                        onClick={() =>
                          setSelectedQty((prev) => ({
                            ...prev,
                            [item.id]: Math.min(maxQty, (prev[item.id] || 0) + 1),
                          }))
                        }
                        className="w-7 h-7 rounded-lg border border-border bg-card hover:bg-muted flex items-center justify-center font-medium"
                      >
                        +
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <label className="text-xs font-semibold uppercase tracking-wider text-muted-foreground block">
                2. Lý do đổi trả
              </label>
              <select
                value={reasonCode}
                onChange={(e) => setReasonCode(e.target.value as ReturnReasonCode)}
                className="w-full px-3 py-2.5 text-sm bg-input-background border border-border rounded-xl focus:outline-none focus:ring-2 focus:ring-accent"
              >
                {Object.entries(RETURN_REASON_LABELS).map(([code, label]) => (
                  <option key={code} value={code}>
                    {label}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1.5">
              <label className="text-xs font-semibold uppercase tracking-wider text-muted-foreground block">
                3. Hình thức xử lý
              </label>
              <div className="grid grid-cols-2 gap-2">
                {[
                  { value: "REFUND", label: "Hoàn tiền" },
                  { value: "EXCHANGE", label: "Đổi size / mẫu" },
                ].map((opt) => (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => setResolution(opt.value as ReturnResolution)}
                    className={`py-2.5 px-3 rounded-xl border text-sm font-medium transition-all ${
                      resolution === opt.value
                        ? "border-primary bg-primary text-primary-foreground shadow-xs"
                        : "border-border bg-background hover:border-primary/40"
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>
          </div>

          {resolution === "REFUND" && (
            <div className="space-y-1.5">
              <label className="text-xs font-semibold uppercase tracking-wider text-muted-foreground block">
                4. Thông tin tài khoản nhận hoàn tiền *
              </label>
              <input
                type="text"
                value={refundBankInfo}
                onChange={(e) => setRefundBankInfo(e.target.value)}
                placeholder="VD: Vietcombank - 0123456789 - NGUYEN VAN A"
                className="w-full px-3 py-2.5 text-sm bg-input-background border border-border rounded-xl focus:outline-none focus:ring-2 focus:ring-accent"
              />
              <p className="text-[11px] text-muted-foreground flex items-center gap-1">
                <AlertCircle size={12} className="text-accent shrink-0" />
                Thông tin ngân hàng được mã hóa lưu trữ bảo mật và chỉ hiển thị dạng ẩn danh sau khi gửi.
              </p>
            </div>
          )}

          <div className="space-y-2">
            <label className="text-xs font-semibold uppercase tracking-wider text-muted-foreground block">
              5. Ảnh minh chứng ({photoUrls.length}/5)
            </label>
            <div className="flex flex-wrap gap-2.5 items-center">
              {photoUrls.map((url, idx) => (
                <div key={`${url}-${idx}`} className="relative w-16 h-16 rounded-lg overflow-hidden border border-border group">
                  <img src={getImageUrl(url)} alt={`Minh chứng ${idx + 1}`} className="w-full h-full object-cover" />
                  <button
                    type="button"
                    onClick={() => setPhotoUrls((prev) => prev.filter((_, i) => i !== idx))}
                    aria-label="Xóa ảnh"
                    className="absolute inset-0 bg-black/50 text-white opacity-0 group-hover:opacity-100 flex items-center justify-center transition-opacity"
                  >
                    <Trash2 size={14} />
                  </button>
                </div>
              ))}
              {photoUrls.length < 5 && (
                <label className="w-16 h-16 rounded-lg border-2 border-dashed border-border hover:border-accent flex flex-col items-center justify-center gap-1 text-muted-foreground hover:text-accent cursor-pointer transition-colors">
                  {uploading ? <Loader2 size={16} className="animate-spin" /> : <ImagePlus size={16} />}
                  <span className="text-[10px] font-medium">Tải ảnh</span>
                  <input type="file" accept="image/*" className="hidden" onChange={handleUploadPhoto} disabled={uploading} />
                </label>
              )}
            </div>
          </div>

          <div className="space-y-1.5">
            <label className="text-xs font-semibold uppercase tracking-wider text-muted-foreground block">
              6. Mô tả chi tiết
            </label>
            <textarea
              rows={3}
              maxLength={500}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="Mô tả tình trạng sản phẩm hoặc size muốn đổi..."
              className="w-full px-3 py-2.5 text-sm bg-input-background border border-border rounded-xl focus:outline-none focus:ring-2 focus:ring-accent resize-none"
            />
          </div>

          <div className="sticky bottom-0 -mx-6 -mb-6 px-6 py-4 sticky-glass-card border-t border-border flex items-center justify-between gap-3">
            <span className="text-xs text-muted-foreground">
              Đã chọn <strong className="text-foreground">{selectedItems.length}</strong> dòng sản phẩm
            </span>
            <div className="flex items-center gap-2.5">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 text-sm font-medium rounded-xl border border-border hover:bg-muted transition-colors"
              >
                Hủy
              </button>
              <button
                type="submit"
                disabled={submitting || selectedItems.length === 0}
                className="inline-flex items-center gap-2 px-5 py-2 text-sm font-semibold rounded-xl bg-accent text-accent-foreground hover:opacity-90 transition-opacity disabled:opacity-50"
              >
                {submitting ? <Loader2 size={15} className="animate-spin" /> : <Upload size={15} />}
                Gửi yêu cầu đổi trả
              </button>
            </div>
          </div>
        </form>
      </div>
    </div>
  );
}

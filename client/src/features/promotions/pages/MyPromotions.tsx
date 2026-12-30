import { useEffect, useState } from "react";
import {
  promotionService,
  UserVoucher,
  Promotion,
  getPromotionRuntimeStatus,
  formatPromotionDateTime,
} from "../services/promotionService";
import { fmt } from "../../../core/utils/format";
import { toast } from "sonner";
import { useNavigate } from "react-router-dom";
import { Copy, Gift, Trash2 } from "lucide-react";

export function MyPromotions() {
  const [vouchers, setVouchers] = useState<UserVoucher[]>([]);
  const [availablePromotions, setAvailablePromotions] = useState<Promotion[]>([]);
  const [loading, setLoading] = useState(true);
  const [claimingId, setClaimingId] = useState<string | null>(null);
  const navigate = useNavigate();

  const fetchVouchers = async () => {
    try {
      setLoading(true);
      const [myRes, availRes] = await Promise.all([
        promotionService.getMyVouchers(),
        promotionService.getAvailablePromotions().catch(() => []),
      ]);
      setVouchers(myRes || []);
      setAvailablePromotions(availRes || []);
    } catch {
      toast.error("Không thể tải ví voucher");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchVouchers();
  }, []);

  const handleDelete = async (id: string) => {
    try {
      await promotionService.deleteMyVoucher(id);
      toast.success("Đã xoá voucher khỏi ví");
      setVouchers(vouchers.filter((v) => v.id !== id));
    } catch {
      toast.error("Không thể xoá voucher");
    }
  };

  const handleClaim = async (promoId: string) => {
    try {
      setClaimingId(promoId);
      await promotionService.claimPromotion(promoId);
      toast.success("Đã lưu voucher vào ví của bạn");
      await fetchVouchers();
    } catch (err: any) {
      toast.error(err.response?.data?.message || "Không thể lưu voucher");
    } finally {
      setClaimingId(null);
    }
  };

  const handleCopy = async (code: string) => {
    try {
      await navigator.clipboard.writeText(code);
      toast.success(`Đã sao chép mã ${code}`);
    } catch {
      toast.info(`Mã voucher: ${code}`);
    }
  };

  const handleUseNow = (code: string) => {
    sessionStorage.setItem("selected_voucher_code", code);
    toast.success(`Đã chọn mã ${code} — mở giỏ hàng để áp dụng khi thanh toán`);
    navigate("/b2c");
  };

  return (
    <div className="space-y-8 max-w-4xl mx-auto p-4 sm:p-6 lg:p-8">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">Ví Voucher của tôi</h1>
      </div>

      {loading ? (
        <div className="text-muted-foreground">Đang tải ví voucher...</div>
      ) : (
        <>
          {availablePromotions.length > 0 && (
            <section className="space-y-3">
              <h2 className="text-base font-semibold flex items-center gap-2">
                <Gift size={18} className="text-accent" />
                Ưu đãi công khai có thể lưu về ví
              </h2>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {availablePromotions.map((v) => {
                  const isPercent = v.type === "PERCENT";
                  const valueStr = isPercent ? `${v.discountPercentage}%` : fmt(v.discountAmount || 0);
                  return (
                    <div key={v.id} className="flex border border-accent/30 bg-accent/5 rounded-xl overflow-hidden shadow-sm">
                      <div className="w-1/3 flex flex-col items-center justify-center p-4 bg-accent text-accent-foreground">
                        <span className="text-xs font-medium mb-1">{isPercent ? "Giảm" : "Tặng"}</span>
                        <span className="text-2xl font-bold leading-none mb-1">{valueStr}</span>
                        {isPercent && v.maxDiscountAmount && (
                          <span className="text-[10px] opacity-90">Tối đa {fmt(v.maxDiscountAmount)}</span>
                        )}
                        <span className="text-[10px] text-center opacity-85 mt-1.5">Đơn tối thiểu {fmt(v.minOrderValue)}</span>
                      </div>
                      <div className="w-2/3 p-4 flex flex-col justify-between">
                        <div>
                          <div className="flex items-center justify-between gap-2 mb-1">
                            <span className="font-mono text-sm font-bold text-accent">{v.code}</span>
                            {v.perUserLimit && (
                              <span className="text-[10px] text-muted-foreground">{v.perUserLimit} lượt/người</span>
                            )}
                          </div>
                          <p className="text-xs text-muted-foreground">HSD: {formatPromotionDateTime(v.expiryDate)}</p>
                          {v.usageLimit != null && (
                            <p className="text-[10px] text-muted-foreground mt-0.5">
                              Còn {Math.max(0, v.usageLimit - v.usedCount)} lượt
                            </p>
                          )}
                        </div>
                        <div className="flex justify-end mt-3">
                          <button
                            onClick={() => handleClaim(v.id)}
                            disabled={claimingId === v.id}
                            className="bg-primary text-primary-foreground text-xs font-semibold px-4 py-1.5 rounded-full hover:bg-primary/90 transition-colors disabled:opacity-50"
                          >
                            {claimingId === v.id ? "Đang lưu..." : "Lưu vào ví"}
                          </button>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </section>
          )}

          <section className="space-y-3">
            <h2 className="text-base font-semibold">Voucher trong ví ({vouchers.length})</h2>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {vouchers.length === 0 && (
                <div className="text-muted-foreground text-sm">Bạn chưa có voucher nào trong ví.</div>
              )}

              {vouchers.map((item) => {
                const v = item.promotion;
                const isPercent = v.type === "PERCENT";
                const valueStr = isPercent ? `${v.discountPercentage}%` : fmt(v.discountAmount || 0);
                const runtime = getPromotionRuntimeStatus(v, item.status);
                const isDisabled = !runtime.usable;

                return (
                  <div
                    key={item.id}
                    className={`flex border rounded-xl overflow-hidden shadow-sm transition-all ${
                      isDisabled ? "opacity-55 grayscale bg-muted/30 border-muted" : "bg-card border-border hover:shadow-md"
                    }`}
                  >
                    <div
                      className={`w-1/3 flex flex-col items-center justify-center p-4 text-primary-foreground ${
                        isDisabled ? "bg-muted-foreground/30" : "bg-primary"
                      }`}
                    >
                      <span className="text-sm font-medium mb-1">{isPercent ? "Giảm" : "Tặng"}</span>
                      <span className="text-2xl font-bold leading-none mb-1">{valueStr}</span>
                      {isPercent && v.maxDiscountAmount && (
                        <span className="text-[10px] opacity-85">Tối đa {fmt(v.maxDiscountAmount)}</span>
                      )}
                      <span className="text-[10px] text-center opacity-80 mt-2 line-clamp-2">
                        Đơn tối thiểu {fmt(v.minOrderValue)}
                      </span>
                    </div>

                    <div className="w-2/3 p-4 flex flex-col justify-between border-l border-dashed border-border relative">
                      <div className="absolute -left-2 -top-2 w-4 h-4 rounded-full bg-background" />
                      <div className="absolute -left-2 -bottom-2 w-4 h-4 rounded-full bg-background" />

                      <div>
                        <div className="flex items-start justify-between mb-1 gap-2">
                          <span className="font-mono text-sm font-bold text-accent">{v.code}</span>
                          {isDisabled && (
                            <span className="text-[10px] bg-muted-foreground/20 text-muted-foreground px-1.5 py-0.5 rounded uppercase font-semibold">
                              {runtime.label}
                            </span>
                          )}
                        </div>
                        {v.startDate && (
                          <p className="text-[11px] text-muted-foreground">Bắt đầu: {formatPromotionDateTime(v.startDate)}</p>
                        )}
                        <p className="text-xs text-muted-foreground line-clamp-1 mb-1">
                          HSD: {formatPromotionDateTime(v.expiryDate)}
                        </p>
                        <div className="flex flex-wrap gap-x-3 text-[10px] text-muted-foreground">
                          {v.usageLimit != null && <span>Còn {Math.max(0, v.usageLimit - v.usedCount)} lượt</span>}
                          {v.perUserLimit != null && <span>Tối đa {v.perUserLimit} lượt/người</span>}
                        </div>
                      </div>

                      <div className="flex justify-end items-center gap-2 mt-3">
                        {isDisabled ? (
                          <button
                            onClick={() => handleDelete(item.id)}
                            className="flex items-center gap-1 text-xs text-destructive hover:underline p-1"
                          >
                            <Trash2 size={12} /> Xoá
                          </button>
                        ) : (
                          <>
                            <button
                              onClick={() => handleCopy(v.code)}
                              className="flex items-center gap-1 text-xs border border-border px-2.5 py-1.5 rounded-full hover:bg-muted transition-colors"
                            >
                              <Copy size={12} /> Sao chép
                            </button>
                            <button
                              onClick={() => handleUseNow(v.code)}
                              className="bg-accent text-accent-foreground text-xs font-semibold px-4 py-1.5 rounded-full hover:bg-accent/90 transition-colors"
                            >
                              Dùng ngay
                            </button>
                          </>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </section>
        </>
      )}
    </div>
  );
}

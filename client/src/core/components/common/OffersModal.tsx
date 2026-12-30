import { Copy, Gift, X } from 'lucide-react';
import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useSelector } from 'react-redux';
import { toast } from 'sonner';
import {
  promotionService,
  UserVoucher,
  Promotion,
  getPromotionRuntimeStatus,
  formatPromotionDateTime,
} from '../../../features/promotions';

interface OffersModalProps {
  isOpen: boolean;
  onClose: () => void;
}

export function OffersModal({ isOpen, onClose }: OffersModalProps) {
  const navigate = useNavigate();
  const [vouchers, setVouchers] = useState<UserVoucher[]>([]);
  const [availablePromotions, setAvailablePromotions] = useState<Promotion[]>([]);
  const [loading, setLoading] = useState(false);
  const [claimingId, setClaimingId] = useState<string | null>(null);
  const user = useSelector((state: any) => state.auth.user);

  const loadOffers = () => {
    setLoading(true);
    Promise.all([
      promotionService.getMyVouchers().catch(() => []),
      promotionService.getAvailablePromotions().catch(() => []),
    ])
      .then(([myRes, availRes]) => {
        setVouchers(myRes || []);
        setAvailablePromotions(availRes || []);
      })
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    if (isOpen && user) {
      loadOffers();
    }
  }, [isOpen, user]);

  const handleClaim = async (promoId: string) => {
    try {
      setClaimingId(promoId);
      await promotionService.claimPromotion(promoId);
      toast.success('Đã lưu voucher vào ví');
      loadOffers();
    } catch (err: any) {
      toast.error(err.response?.data?.message || 'Không thể lưu voucher');
    } finally {
      setClaimingId(null);
    }
  };

  const handleCopy = async (code: string) => {
    sessionStorage.setItem('selected_voucher_code', code);
    try {
      await navigator.clipboard.writeText(code);
      toast.success(`Đã sao chép & chọn sẵn mã ${code}`);
    } catch {
      toast.success(`Đã chọn sẵn mã ${code} cho bước thanh toán`);
    }
  };

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 backdrop-blur-sm p-4" onClick={onClose}>
      <div className="bg-white rounded-2xl shadow-xl w-full max-w-md p-6 relative animate-in zoom-in-95 duration-200" onClick={(e) => e.stopPropagation()}>
        <button
          onClick={onClose}
          className="absolute right-4 top-4 text-gray-400 hover:text-gray-600 transition-colors"
        >
          <X size={20} />
        </button>

        <div className="flex flex-col items-center mt-2 w-full">
          <div className="w-14 h-14 bg-pink-100 text-pink-500 rounded-full flex items-center justify-center mb-3">
            <Gift size={28} />
          </div>
          <h3 className="text-xl font-bold text-gray-800 mb-4 text-center">Ví Ưu Đãi Của Bạn</h3>

          {!user ? (
            <div className="flex flex-col items-center gap-3 mb-5 w-full">
              <p className="text-gray-600 text-sm text-center">
                Vui lòng đăng nhập để xem và lưu các mã giảm giá dành riêng cho bạn.
              </p>
              <button
                type="button"
                onClick={() => {
                  onClose();
                  navigate('/login', { state: { from: '/b2c' } });
                }}
                className="px-5 py-2 bg-primary text-primary-foreground rounded-xl text-sm font-semibold hover:bg-primary/90 transition-colors"
              >
                Đăng nhập ngay
              </button>
            </div>
          ) : loading ? (
            <div className="py-8 flex justify-center w-full">
              <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-pink-500" />
            </div>
          ) : vouchers.length === 0 && availablePromotions.length === 0 ? (
            <p className="text-gray-600 text-sm mb-6 text-center">
              Bạn chưa có mã giảm giá nào. Hãy tiếp tục mua sắm để nhận nhiều ưu đãi nhé!
            </p>
          ) : (
            <div className="w-full space-y-4 max-h-[360px] overflow-y-auto mb-5 pr-1">
              {availablePromotions.length > 0 && (
                <div className="space-y-2">
                  <p className="text-xs font-semibold uppercase tracking-wide text-amber-700">Ưu đãi mới có thể lưu</p>
                  {availablePromotions.map((p) => (
                    <div key={p.id} className="border border-amber-200 bg-amber-50/70 rounded-xl p-3 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <span className="font-mono font-bold text-sm text-amber-800">{p.code}</span>
                        <p className="text-xs font-semibold text-gray-800">
                          {p.type === 'FIXED'
                            ? `Giảm ${(p.discountAmount || 0).toLocaleString('vi-VN')}đ`
                            : `Giảm ${p.discountPercentage}%${p.maxDiscountAmount ? ` (tối đa ${p.maxDiscountAmount.toLocaleString('vi-VN')}đ)` : ''}`}
                        </p>
                        <p className="text-[11px] text-gray-500">Đơn từ {p.minOrderValue.toLocaleString('vi-VN')}đ</p>
                      </div>
                      <button
                        onClick={() => handleClaim(p.id)}
                        disabled={claimingId === p.id}
                        className="shrink-0 text-xs font-semibold px-3 py-1.5 rounded-lg bg-amber-700 text-white hover:bg-amber-800 disabled:opacity-50"
                      >
                        {claimingId === p.id ? 'Đang lưu...' : 'Lưu mã'}
                      </button>
                    </div>
                  ))}
                </div>
              )}

              {vouchers.length > 0 && (
                <div className="space-y-2.5">
                  {availablePromotions.length > 0 && (
                    <p className="text-xs font-semibold uppercase tracking-wide text-gray-500">Trong ví của bạn</p>
                  )}
                  {vouchers.map((v) => {
                    const promo = v.promotion;
                    const runtime = getPromotionRuntimeStatus(promo, v.status);
                    return (
                      <div
                        key={v.id}
                        className={`border rounded-xl p-4 relative overflow-hidden ${
                          runtime.usable ? 'border-pink-200 bg-pink-50' : 'border-gray-200 bg-gray-50 opacity-65'
                        }`}
                      >
                        <div className="absolute top-0 bottom-0 -left-2 w-4 border-r-2 border-dashed border-pink-200 bg-white rounded-r-full my-4" />
                        <div className="pl-4">
                          <div className="flex justify-between items-start mb-1 gap-2">
                            <span className="font-mono font-bold text-pink-600">{promo.code}</span>
                            <span
                              className={`text-[11px] font-medium px-2 py-0.5 rounded-full ${
                                runtime.usable ? 'bg-pink-100 text-pink-700' : 'bg-gray-200 text-gray-600'
                              }`}
                            >
                              {runtime.usable ? 'Khả dụng' : runtime.label}
                            </span>
                          </div>
                          <p className="text-sm font-semibold text-gray-800">
                            {promo.type === 'FIXED'
                              ? `Giảm ${(promo.discountAmount || 0).toLocaleString('vi-VN')}đ`
                              : `Giảm ${promo.discountPercentage}%${promo.maxDiscountAmount ? ` (tối đa ${promo.maxDiscountAmount.toLocaleString('vi-VN')}đ)` : ''}`}
                          </p>
                          <p className="text-xs text-gray-500 mt-0.5">
                            Đơn tối thiểu: {promo.minOrderValue.toLocaleString('vi-VN')}đ · HSD: {formatPromotionDateTime(promo.expiryDate)}
                          </p>
                          {runtime.usable && (
                            <div className="mt-2 flex justify-end">
                              <button
                                onClick={() => handleCopy(promo.code)}
                                className="inline-flex items-center gap-1 text-xs font-medium text-pink-700 hover:underline"
                              >
                                <Copy size={12} /> Dùng / Sao chép mã
                              </button>
                            </div>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          <button
            onClick={onClose}
            className="w-full py-2.5 bg-gray-900 text-white rounded-xl font-medium hover:bg-gray-800 transition-colors"
          >
            Đóng
          </button>
        </div>
      </div>
    </div>
  );
}

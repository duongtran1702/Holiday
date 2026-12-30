import { callApi } from '../../../core/utils/callApi';

export interface Promotion {
  id: string;
  code: string;
  discountPercentage?: number | null;
  discountAmount?: number | null;
  maxDiscountAmount?: number | null;
  minOrderValue: number;
  type: "PERCENT" | "FIXED";
  startDate?: string | null;
  expiryDate?: string | null;
  usageLimit?: number | null;
  usedCount: number;
  perUserLimit?: number | null;
  targetType: "CUSTOMER" | "SPECIFIC_EMAILS" | "ALL";
  status: "ACTIVE" | "INACTIVE";
}

export interface PromotionCreateReq {
  code: string;
  discountPercentage?: number | null;
  discountAmount?: number | null;
  maxDiscountAmount?: number | null;
  minOrderValue: number;
  type: "PERCENT" | "FIXED";
  startDate?: string | null;
  expiryDate?: string | null;
  usageLimit?: number | null;
  perUserLimit?: number | null;
  targetType: "CUSTOMER" | "SPECIFIC_EMAILS" | "ALL";
  specificEmails?: string;
}

export interface UserVoucher {
  id: string;
  promotion: Promotion;
  status: "AVAILABLE" | "USED" | "EXPIRED";
  createdAt: string;
}

export function calculateVoucherDiscount(
  promo: Pick<Promotion, 'type' | 'discountAmount' | 'discountPercentage' | 'maxDiscountAmount'> | null | undefined,
  subtotal: number
): number {
  if (!promo || subtotal <= 0) return 0;
  let discount = 0;
  if (promo.type === 'FIXED' || (promo.discountAmount != null && promo.discountAmount > 0)) {
    discount = Number(promo.discountAmount || 0);
  } else if (promo.discountPercentage != null && promo.discountPercentage > 0) {
    discount = Math.round((subtotal * Number(promo.discountPercentage)) / 100);
    if (promo.maxDiscountAmount != null && promo.maxDiscountAmount > 0 && discount > promo.maxDiscountAmount) {
      discount = Number(promo.maxDiscountAmount);
    }
  }
  return Math.max(0, Math.min(discount, subtotal));
}

export function getPromotionRuntimeStatus(
  promo: Promotion,
  walletStatus?: UserVoucher['status']
): { usable: boolean; label: string } {
  if (walletStatus === 'USED') return { usable: false, label: 'Đã dùng' };
  if (promo.status !== 'ACTIVE') return { usable: false, label: 'Tạm dừng' };
  const now = Date.now();
  if (promo.startDate && new Date(promo.startDate).getTime() > now) {
    return { usable: false, label: 'Chưa bắt đầu' };
  }
  if (promo.expiryDate && new Date(promo.expiryDate).getTime() < now) {
    return { usable: false, label: 'Hết hạn' };
  }
  if (promo.usageLimit != null && promo.usedCount >= promo.usageLimit) {
    return { usable: false, label: 'Hết lượt' };
  }
  return { usable: true, label: 'Hoạt động' };
}

export function toDatetimeLocalValue(iso?: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function formatPromotionDateTime(iso?: string | null, emptyLabel = 'Không giới hạn'): string {
  if (!iso) return emptyLabel;
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return emptyLabel;
  return `${d.toLocaleDateString('vi-VN')} ${d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })}`;
}

export const promotionService = {
  // Admin
  getAllPromotions: () => {
    return callApi<Promotion[]>('/admin/promotions', 'GET');
  },

  createPromotion: (data: PromotionCreateReq) => {
    return callApi<Promotion>('/admin/promotions', 'POST', data);
  },

  updatePromotion: (id: string, data: PromotionCreateReq) => {
    return callApi<Promotion>(`/admin/promotions/${id}`, 'PUT', data);
  },

  deletePromotion: (id: string) => {
    return callApi<void>(`/admin/promotions/${id}`, 'DELETE');
  },

  togglePromotionStatus: (id: string) => {
    return callApi<void>(`/admin/promotions/${id}/status`, 'PATCH');
  },

  // User
  getAvailablePromotions: () => {
    return callApi<Promotion[]>('/promotions/available', 'GET');
  },

  claimPromotion: (id: string) => {
    return callApi<UserVoucher>(`/promotions/${id}/claim`, 'POST');
  },

  getMyVouchers: () => {
    return callApi<UserVoucher[]>('/promotions/my-vouchers', 'GET');
  },

  deleteMyVoucher: (id: string) => {
    return callApi<void>(`/promotions/my-vouchers/${id}`, 'DELETE');
  },

  validateCode: (code: string, totalAmount: number) => {
    const params = new URLSearchParams();
    params.append('code', code.trim().toUpperCase());
    params.append('totalAmount', totalAmount.toString());
    return callApi<{ data: Promotion; message: string }>(`/promotions/validate?${params.toString()}`, 'POST');
  },
};

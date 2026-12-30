import React, { useState } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogFooter } from '../../../core/components/ui/overlay/Dialog';
import { Button } from '../../../core/components/ui/forms/Button';
import { Input } from '../../../core/components/ui/forms/Input';
import {
  promotionService,
  PromotionCreateReq,
  Promotion,
  toDatetimeLocalValue,
} from '../services/promotionService';
import { toast } from 'sonner';

interface PromotionFormModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSuccess: () => void;
  initialData?: Promotion | null;
}

const EMPTY_FORM: PromotionCreateReq = {
  code: '',
  type: 'PERCENT',
  discountPercentage: 10,
  discountAmount: 0,
  maxDiscountAmount: null,
  minOrderValue: 0,
  targetType: 'ALL',
  startDate: null,
  expiryDate: null,
  usageLimit: null,
  perUserLimit: null,
  specificEmails: '',
};

export function PromotionFormModal({ isOpen, onClose, onSuccess, initialData }: PromotionFormModalProps) {
  const [loading, setLoading] = useState(false);
  const [formData, setFormData] = useState<PromotionCreateReq>(EMPTY_FORM);

  const [hasStartDate, setHasStartDate] = useState(false);
  const [hasExpiry, setHasExpiry] = useState(false);
  const [hasLimit, setHasLimit] = useState(false);
  const [hasPerUserLimit, setHasPerUserLimit] = useState(false);

  React.useEffect(() => {
    if (initialData && isOpen) {
      setFormData({
        code: initialData.code,
        type: initialData.type,
        discountPercentage: initialData.discountPercentage || 0,
        discountAmount: initialData.discountAmount || 0,
        maxDiscountAmount: initialData.maxDiscountAmount || null,
        minOrderValue: initialData.minOrderValue,
        targetType: initialData.targetType,
        startDate: initialData.startDate ? toDatetimeLocalValue(initialData.startDate) : null,
        expiryDate: initialData.expiryDate ? toDatetimeLocalValue(initialData.expiryDate) : null,
        usageLimit: initialData.usageLimit || null,
        perUserLimit: initialData.perUserLimit || null,
        specificEmails: '',
      });
      setHasStartDate(!!initialData.startDate);
      setHasExpiry(!!initialData.expiryDate);
      setHasLimit(!!initialData.usageLimit);
      setHasPerUserLimit(!!initialData.perUserLimit);
    } else if (isOpen) {
      setFormData(EMPTY_FORM);
      setHasStartDate(false);
      setHasExpiry(false);
      setHasLimit(false);
      setHasPerUserLimit(false);
    }
  }, [initialData, isOpen]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const normalizedCode = formData.code.trim().toUpperCase();
    if (!normalizedCode) {
      toast.error('Vui lòng nhập mã voucher');
      return;
    }

    const startDate = hasStartDate && formData.startDate ? formData.startDate : null;
    const expiryDate = hasExpiry && formData.expiryDate ? formData.expiryDate : null;
    if (startDate && expiryDate && new Date(startDate).getTime() >= new Date(expiryDate).getTime()) {
      toast.error('Ngày bắt đầu phải trước ngày hết hạn');
      return;
    }

    const payload: PromotionCreateReq = {
      ...formData,
      code: normalizedCode,
      startDate,
      expiryDate,
      usageLimit: hasLimit && formData.usageLimit ? Number(formData.usageLimit) : null,
      perUserLimit: hasPerUserLimit && formData.perUserLimit ? Number(formData.perUserLimit) : null,
      minOrderValue: Number(formData.minOrderValue || 0),
    };

    if (payload.type === 'PERCENT') {
      payload.discountPercentage = Number(payload.discountPercentage || 0);
      payload.discountAmount = null;
      payload.maxDiscountAmount = payload.maxDiscountAmount && Number(payload.maxDiscountAmount) > 0
        ? Number(payload.maxDiscountAmount)
        : null;
      if (payload.discountPercentage <= 0 || payload.discountPercentage > 100) {
        toast.error('Phần trăm giảm phải từ 1 đến 100%');
        return;
      }
    } else {
      payload.discountAmount = Number(payload.discountAmount || 0);
      payload.discountPercentage = null;
      payload.maxDiscountAmount = null;
      if (payload.discountAmount <= 0) {
        toast.error('Số tiền giảm phải lớn hơn 0');
        return;
      }
    }

    try {
      setLoading(true);
      if (initialData) {
        await promotionService.updatePromotion(initialData.id, payload);
        toast.success('Cập nhật voucher thành công');
      } else {
        await promotionService.createPromotion(payload);
        toast.success('Tạo voucher thành công');
      }
      onSuccess();
      onClose();
    } catch (error: any) {
      toast.error(error.response?.data?.message || 'Có lỗi xảy ra');
    } finally {
      setLoading(false);
    }
  };

  return (
    <Dialog open={isOpen} onOpenChange={onClose}>
      <DialogContent className="sm:max-w-[540px] flex flex-col p-0 gap-0 overflow-hidden max-h-[90vh]">
        <DialogHeader className="p-6 pb-4 shrink-0 border-b">
          <DialogTitle>{initialData ? 'Cập nhật Voucher' : 'Tạo Voucher mới'}</DialogTitle>
        </DialogHeader>
        <form onSubmit={handleSubmit} className="flex flex-col flex-1 overflow-hidden">
          <div className="flex-1 overflow-y-auto p-6 space-y-4">
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-2">
                <label className="text-sm font-medium">Mã Voucher</label>
                <Input
                  required
                  value={formData.code}
                  onChange={(e) => setFormData({ ...formData, code: e.target.value.toUpperCase() })}
                  placeholder="VD: SUMMER20"
                />
              </div>
              <div className="space-y-2">
                <label className="text-sm font-medium">Loại giảm giá</label>
                <select
                  className="w-full flex h-10 rounded-md border border-input bg-background px-3 py-2 text-sm"
                  value={formData.type}
                  onChange={(e) => setFormData({ ...formData, type: e.target.value as 'PERCENT' | 'FIXED' })}
                >
                  <option value="PERCENT">Theo phần trăm (%)</option>
                  <option value="FIXED">Số tiền cố định (VNĐ)</option>
                </select>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-4">
              {formData.type === 'PERCENT' ? (
                <div className="space-y-2">
                  <label className="text-sm font-medium">Mức giảm (%)</label>
                  <Input
                    type="number"
                    required
                    min="1"
                    max="100"
                    value={formData.discountPercentage ?? ''}
                    onChange={(e) => setFormData({ ...formData, discountPercentage: Number(e.target.value) })}
                  />
                </div>
              ) : (
                <div className="space-y-2">
                  <label className="text-sm font-medium">Mức giảm (VNĐ)</label>
                  <Input
                    type="number"
                    required
                    min="1000"
                    value={formData.discountAmount ?? ''}
                    onChange={(e) => setFormData({ ...formData, discountAmount: Number(e.target.value) })}
                  />
                </div>
              )}
              <div className="space-y-2">
                <label className="text-sm font-medium">Đơn tối thiểu (VNĐ)</label>
                <Input
                  type="number"
                  required
                  min="0"
                  value={formData.minOrderValue}
                  onChange={(e) => setFormData({ ...formData, minOrderValue: Number(e.target.value) })}
                />
              </div>
            </div>

            {formData.type === 'PERCENT' && (
              <div className="space-y-2">
                <label className="text-sm font-medium">Mức giảm tối đa (VNĐ) — tùy chọn</label>
                <Input
                  type="number"
                  min="1000"
                  placeholder="Để trống nếu không giới hạn trần giảm"
                  value={formData.maxDiscountAmount ?? ''}
                  onChange={(e) =>
                    setFormData({
                      ...formData,
                      maxDiscountAmount: e.target.value === '' ? null : Number(e.target.value),
                    })
                  }
                />
              </div>
            )}

            <div className="space-y-3 border p-4 rounded-lg bg-muted/20">
              <div className="flex items-center justify-between gap-3">
                <label className="text-sm font-medium flex items-center gap-2">
                  <input type="checkbox" checked={hasStartDate} onChange={(e) => setHasStartDate(e.target.checked)} />
                  Hẹn ngày bắt đầu
                </label>
                {hasStartDate && (
                  <Input
                    type="datetime-local"
                    required={hasStartDate}
                    className="w-52"
                    value={formData.startDate || ''}
                    onChange={(e) => setFormData({ ...formData, startDate: e.target.value })}
                  />
                )}
              </div>

              <div className="flex items-center justify-between gap-3">
                <label className="text-sm font-medium flex items-center gap-2">
                  <input type="checkbox" checked={hasExpiry} onChange={(e) => setHasExpiry(e.target.checked)} />
                  Giới hạn thời gian (hạn dùng)
                </label>
                {hasExpiry && (
                  <Input
                    type="datetime-local"
                    required={hasExpiry}
                    className="w-52"
                    value={formData.expiryDate || ''}
                    onChange={(e) => setFormData({ ...formData, expiryDate: e.target.value })}
                  />
                )}
              </div>

              <div className="flex items-center justify-between gap-3">
                <label className="text-sm font-medium flex items-center gap-2">
                  <input type="checkbox" checked={hasLimit} onChange={(e) => setHasLimit(e.target.checked)} />
                  Giới hạn tổng số lượng
                </label>
                {hasLimit && (
                  <Input
                    type="number"
                    min="1"
                    required={hasLimit}
                    className="w-52"
                    placeholder="Tổng lượt toàn sàn"
                    value={formData.usageLimit || ''}
                    onChange={(e) => setFormData({ ...formData, usageLimit: Number(e.target.value) })}
                  />
                )}
              </div>

              <div className="flex items-center justify-between gap-3">
                <label className="text-sm font-medium flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={hasPerUserLimit}
                    onChange={(e) => setHasPerUserLimit(e.target.checked)}
                  />
                  Giới hạn mỗi tài khoản
                </label>
                {hasPerUserLimit && (
                  <Input
                    type="number"
                    min="1"
                    required={hasPerUserLimit}
                    className="w-52"
                    placeholder="Số lượt / người"
                    value={formData.perUserLimit || ''}
                    onChange={(e) => setFormData({ ...formData, perUserLimit: Number(e.target.value) })}
                  />
                )}
              </div>
            </div>

            <div className="space-y-2">
              <label className="text-sm font-medium">Đối tượng áp dụng</label>
              <select
                className="w-full flex h-10 rounded-md border border-input bg-background px-3 py-2 text-sm"
                value={formData.targetType}
                onChange={(e) => setFormData({ ...formData, targetType: e.target.value as any })}
                disabled={!!initialData}
              >
                <option value="ALL">Tất cả mọi người</option>
                <option value="CUSTOMER">Chỉ Khách hàng</option>
                <option value="SPECIFIC_EMAILS">Tài khoản cụ thể (Nhập Email)</option>
              </select>
            </div>

            {formData.targetType === 'SPECIFIC_EMAILS' && !initialData && (
              <div className="space-y-2">
                <label className="text-sm font-medium">Danh sách Email (Cấp cho cá nhân/nhân viên)</label>
                <textarea
                  className="w-full flex min-h-[80px] rounded-md border border-input bg-background px-3 py-2 text-sm"
                  placeholder="email1@gmail.com, email2@gmail.com..."
                  required
                  value={formData.specificEmails}
                  onChange={(e) => setFormData({ ...formData, specificEmails: e.target.value })}
                />
                <p className="text-xs text-muted-foreground">
                  Mã voucher sẽ tự động được gửi vào Ví Ưu Đãi của các email hợp lệ.
                </p>
              </div>
            )}
          </div>

          <DialogFooter className="p-6 pt-4 border-t shrink-0 bg-background">
            <Button type="button" variant="outline" onClick={onClose}>
              Hủy
            </Button>
            <Button type="submit" disabled={loading} className="bg-primary hover:bg-primary/90 text-primary-foreground">
              {loading ? (initialData ? 'Đang cập nhật...' : 'Đang tạo...') : initialData ? 'Cập nhật Voucher' : 'Tạo Voucher'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

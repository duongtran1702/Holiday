import { callApi } from "../../../core/utils/callApi";
import { ApiResponse, PageResponse } from "../../../core/types";

export interface InvoiceDto {
  id: string;
  orderId: string;
  invoiceNumber: string;
  issuedDate: string;
  totalAmount: number;
  paymentStatus: string;
  transactionReference?: string;
}

export interface PaymentRefundDto {
  id: string;
  orderId: string;
  returnRequestId?: string;
  amount: number;
  reason?: string;
  status: "PENDING" | "DONE" | string;
  processedBy?: string;
  processedAt?: string;
  bankReference?: string;
  createdAt: string;
}

export interface PaymentAnomalyDto {
  id: string;
  orderCode: number;
  expectedAmount: number;
  receivedAmount: number;
  type: string;
  resolved: boolean;
  createdAt: string;
}

export const paymentApi = {
  getInvoices: (page = 0, size = 20) =>
    callApi<ApiResponse<PageResponse<InvoiceDto>>>(`/admin/payments/invoices?page=${page}&size=${size}`, "GET"),

  getRefunds: (status?: string, page = 0, size = 20) => {
    const q = new URLSearchParams({ page: String(page), size: String(size) });
    if (status && status !== "ALL") q.set("status", status);
    return callApi<ApiResponse<PageResponse<PaymentRefundDto>>>(`/admin/payments/refunds?${q.toString()}`, "GET");
  },

  completeRefund: (id: string, bankReference?: string) =>
    callApi<ApiResponse<PaymentRefundDto>>(`/admin/payments/refunds/${id}/complete`, "PATCH", {
      bankReference: bankReference || undefined,
    }),

  getAnomalies: (resolved?: boolean, page = 0, size = 20) => {
    const q = new URLSearchParams({ page: String(page), size: String(size) });
    if (typeof resolved === "boolean") q.set("resolved", String(resolved));
    return callApi<ApiResponse<PageResponse<PaymentAnomalyDto>>>(`/admin/payments/anomalies?${q.toString()}`, "GET");
  },

  resolveAnomaly: (id: string) =>
    callApi<ApiResponse<PaymentAnomalyDto>>(`/admin/payments/anomalies/${id}/resolve`, "PATCH"),
};

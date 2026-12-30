import { callApi } from "../../../core/utils/callApi";
import { ApiResponse, PageResponse } from "../../../core/types";

export type ReturnReasonCode =
  | "SIZE_TOO_SMALL"
  | "SIZE_TOO_LARGE"
  | "DEFECTIVE"
  | "WRONG_ITEM"
  | "NOT_AS_DESCRIBED"
  | "OTHER";

export type ReturnResolution = "REFUND" | "EXCHANGE";
export type ItemCondition = "RESELLABLE" | "NOT_RESELLABLE";
export type ReturnStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "RECEIVED" | "REFUNDED";

export const RETURN_REASON_LABELS: Record<ReturnReasonCode, string> = {
  SIZE_TOO_SMALL: "Size quá chật",
  SIZE_TOO_LARGE: "Size quá rộng",
  DEFECTIVE: "Sản phẩm lỗi / hư hỏng",
  WRONG_ITEM: "Giao sai mẫu / sai size",
  NOT_AS_DESCRIBED: "Không đúng mô tả",
  OTHER: "Lý do khác",
};

export interface ReturnItemDto {
  id: string;
  orderItemId: string;
  productId: string;
  productName: string;
  imageUrl?: string;
  selectedSize?: string;
  selectedColor?: string;
  unitPrice: number;
  discountShare?: number;
  quantity: number;
  condition?: ItemCondition | null;
}

export interface ReturnResponseDto {
  id: string;
  orderId: string;
  orderCode: number;
  userId: string;
  status: ReturnStatus;
  resolution: ReturnResolution | string;
  reasonCode: ReturnReasonCode;
  note?: string;
  refundAmount?: number;
  maskedRefundBankInfo?: string;
  rejectionReason?: string;
  photoUrls?: string[];
  items: ReturnItemDto[];
  createdAt: string;
}

export interface CreateReturnRequestDto {
  orderId: string;
  reasonCode: ReturnReasonCode;
  resolution: ReturnResolution;
  note?: string;
  refundBankInfo?: string;
  photoUrls?: string[];
  items: { orderItemId: string; quantity: number }[];
}

export const aftersalesApi = {
  createReturn: (data: CreateReturnRequestDto) =>
    callApi<ApiResponse<ReturnResponseDto>>("/returns", "POST", data),

  getMyReturns: (page = 0, size = 20) =>
    callApi<ApiResponse<PageResponse<ReturnResponseDto>>>(`/returns/my?page=${page}&size=${size}`, "GET"),

  getAllReturns: (page = 0, size = 20) =>
    callApi<ApiResponse<PageResponse<ReturnResponseDto>>>(`/admin/returns?page=${page}&size=${size}`, "GET"),

  approveReturn: (id: string) =>
    callApi<ApiResponse<ReturnResponseDto>>(`/admin/returns/${id}/approve`, "PATCH"),

  rejectReturn: (id: string, reason: string) =>
    callApi<ApiResponse<ReturnResponseDto>>(
      `/admin/returns/${id}/reject?reason=${encodeURIComponent(reason)}`,
      "PATCH"
    ),

  receiveReturn: (id: string, condition: ItemCondition) =>
    callApi<ApiResponse<ReturnResponseDto>>(
      `/admin/returns/${id}/receive?condition=${condition}`,
      "PATCH"
    ),
};

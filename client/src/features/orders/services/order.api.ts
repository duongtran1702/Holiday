import { callApi } from "../../../core/utils/callApi";
import { ApiResponse } from "../../../core/types";

export interface OrderItemRequest {
  productId: string;
  quantity: number;
  selectedColor?: string;
  selectedSize?: string;
}

export interface CreateOrderRequest {
  shippingAddress: string;
  phoneNumber: string;
  paymentMethod: "COD" | "PAYOS";
  voucherCode?: string;
  items: OrderItemRequest[];
}

export interface OrderItemResponse {
  id: string;
  productName: string;
  productImageUrl: string;
  quantity: number;
  price: number;
  selectedColor?: string;
  selectedSize?: string;
}

export interface OrderResponse {
  id: string;
  orderCode: number;
  subtotal?: number;
  discountAmount?: number;
  shippingFee?: number;
  totalAmount: number;
  status: string;
  paymentStatus?: "UNPAID" | "PAID" | "REFUND_PENDING" | "REFUNDED" | string;
  paymentMethod: string;
  paymentUrl?: string;
  paymentExpiresAt?: string;
  deliveredAt?: string;
  createdAt: string;
  shippingStatus?: "NOT_SHIPPED" | "SHIPPING" | "DELIVERED";
  estimatedDeliveryDate?: string;
  items: OrderItemResponse[];
  customerName?: string;
  customerEmail?: string;
  customerPhone?: string;
}

export const orderApi = {
  createOrder: (data: CreateOrderRequest) =>
    callApi<ApiResponse<OrderResponse>>("/orders", "POST", data),
  getMyOrders: () => callApi<ApiResponse<OrderResponse[]>>("/orders/my-orders", "GET"),
  cancelOrder: (orderId: string) =>
    callApi<ApiResponse<OrderResponse>>(`/orders/${orderId}/cancel`, "POST"),
  resendAllFailedEmails: () =>
    callApi<ApiResponse<number>>("/orders/resend-all-failed-emails", "POST"),
  getAllOrders: () => callApi<ApiResponse<OrderResponse[]>>("/orders/all", "GET"),
  updateOrder: (orderId: string, data: { status?: string; shippingStatus?: string }) =>
    callApi<ApiResponse<OrderResponse>>(`/orders/${orderId}`, "PATCH", data),
};

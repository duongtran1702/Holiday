export type ConversationType = "DIRECT" | "GROUP";
export type MemberRole = "MEMBER" | "ADMIN";
export type ContentType = "TEXT" | "IMAGE" | "ORDER" | "FILE" | "SYSTEM";
export type MessageStatus = "SENT" | "DELIVERED" | "READ";

export interface AttachedOrderItemDTO {
    productId?: string;
    productName: string;
    productImageUrl?: string;
    selectedSize?: string;
    selectedColor?: string;
    quantity: number;
    price: number;
}

export interface AttachedOrderDTO {
    orderId: string;
    orderCode?: number;
    status: string;
    paymentStatus?: string;
    paymentMethod?: string;
    totalAmount: number;
    createdAt?: string;
    itemCount?: number;
    items?: AttachedOrderItemDTO[];
}

export interface MessageDTO {
    id: string;
    conversationId: string;
    senderId: string;
    senderName: string;
    senderAvatar?: string;
    content: string;
    contentType: ContentType;
    mediaUrl?: string;
    replyToId?: string;
    attachedOrder?: AttachedOrderDTO;
    status: MessageStatus;
    createdAt: string;
}

export interface ConversationDTO {
    id: string;
    type: ConversationType;
    name: string;
    avatarUrl?: string;
    participantId?: string;
    unreadCount: number;
    lastMessage?: MessageDTO;
    aiEnabled?: boolean;
    expireAt?: string;
    createdAt: string;
}

export interface MessageRequest {
    conversationId: string;
    content: string;
    contentType: ContentType;
    mediaUrl?: string;
    replyToId?: string;
    attachedOrder?: AttachedOrderDTO;
}

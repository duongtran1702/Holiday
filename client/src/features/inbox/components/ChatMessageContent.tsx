import { ExternalLink, Package } from "lucide-react";
import { AttachedOrderDTO, MessageDTO } from "../../../core/types";
import { getImageUrl } from "../../../core/utils/callApi";
import { fmt } from "../../../core/utils/format";

const ORDER_STATUS_LABEL: Record<string, string> = {
  PENDING: "Chờ xác nhận",
  CONFIRMED: "Đã xác nhận",
  SHIPPING: "Đang giao",
  DELIVERED: "Đã giao",
  CANCELLED: "Đã hủy",
};

interface ChatMessageContentProps {
  message: MessageDTO;
  bubbleStyle: string;
  compact?: boolean;
  onInspectOrder?: (order: AttachedOrderDTO) => void;
}

export function ChatMessageContent({
  message,
  bubbleStyle,
  compact = false,
  onInspectOrder,
}: ChatMessageContentProps) {
  const imageClass = compact
    ? "max-w-full max-h-44 rounded-xl border border-border object-cover cursor-pointer hover:opacity-95"
    : "max-w-full max-h-60 rounded-xl border border-border object-cover cursor-pointer hover:opacity-95";

  if (message.contentType === "IMAGE" && message.mediaUrl) {
    const resolvedUrl = getImageUrl(message.mediaUrl);
    return (
      <div className="space-y-1">
        <a href={resolvedUrl} target="_blank" rel="noreferrer" title="Mở ảnh kích thước đầy đủ">
          <img src={resolvedUrl} alt="Ảnh đính kèm" className={imageClass} />
        </a>
        {message.content && message.content !== "[Hình ảnh]" && (
          <div className={`${compact ? "px-3 py-2 text-xs" : "px-3.5 py-2.5 text-sm"} rounded-2xl leading-relaxed whitespace-pre-line ${bubbleStyle}`}>
            {message.content}
          </div>
        )}
      </div>
    );
  }

  if (message.contentType === "ORDER" && message.attachedOrder) {
    const order = message.attachedOrder;
    const statusLabel = ORDER_STATUS_LABEL[order.status?.toUpperCase()] || order.status || "Đang xử lý";
    const items = order.items || [];

    return (
      <div className="space-y-1.5 w-full">
        <div className="bg-card text-card-foreground border border-border rounded-xl p-2.5 shadow-xs space-y-2 text-xs">
          <div className="flex items-center justify-between gap-2">
            <span className="inline-flex items-center gap-1 font-semibold text-foreground">
              <Package size={13} className="text-accent" />
              Đơn #{order.orderCode ?? order.orderId.slice(0, 8)}
            </span>
            <span className="text-[10px] font-medium px-2 py-0.5 rounded-full bg-accent/15 text-accent">
              {statusLabel}
            </span>
          </div>

          {items.length > 0 && (
            <div className="space-y-1 border-t border-border/60 pt-1.5">
              {items.slice(0, 2).map((item, idx) => (
                <div key={`${item.productId || item.productName}-${idx}`} className="flex items-center gap-2">
                  {item.productImageUrl && (
                    <img
                      src={getImageUrl(item.productImageUrl)}
                      alt={item.productName}
                      className="w-8 h-8 rounded object-cover border border-border shrink-0"
                    />
                  )}
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-medium text-[11px]">{item.productName}</p>
                    <p className="text-[10px] text-muted-foreground">
                      {item.selectedSize ? `Size ${item.selectedSize}` : ""}
                      {item.selectedSize ? " · " : ""}
                      SL: {item.quantity}
                    </p>
                  </div>
                </div>
              ))}
              {items.length > 2 && (
                <p className="text-[10px] text-muted-foreground">+{items.length - 2} sản phẩm khác</p>
              )}
            </div>
          )}

          <div className="flex items-center justify-between border-t border-border/60 pt-1.5">
            <span className="font-mono font-bold text-accent">{fmt(order.totalAmount || 0)}</span>
            {onInspectOrder && (
              <button
                type="button"
                onClick={() => onInspectOrder(order)}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-accent hover:underline"
              >
                Xem đơn <ExternalLink size={11} />
              </button>
            )}
          </div>
        </div>

        {message.content && (
          <div className={`${compact ? "px-3 py-2 text-xs" : "px-3.5 py-2.5 text-sm"} rounded-2xl leading-relaxed whitespace-pre-line ${bubbleStyle}`}>
            {message.content}
          </div>
        )}
      </div>
    );
  }

  return (
    <div className={`${compact ? "px-3 py-2 text-xs" : "px-3.5 py-2.5 text-sm"} rounded-2xl leading-relaxed whitespace-pre-line ${bubbleStyle}`}>
      {message.content}
    </div>
  );
}

import { useState, useEffect, useRef } from "react";
import { useNavigate } from "react-router-dom";
import { X, MessageCircle, Send, Headphones, ImagePlus, Package, Loader2, Bot } from "lucide-react";
import { useSelector } from "react-redux";
import { toast } from "sonner";
import {
  ChatMessageContent,
  chatApi,
  renderMessageStatusIcon,
  useChatUiHelpers,
  useChatWebSocket,
} from "../../../features/inbox";
import { orderApi, OrderResponse } from "../../../features/orders/services/order.api";
import { AttachedOrderDTO, MessageDTO } from "../../types";
import { fmt } from "../../utils/format";

const FAQ_BUTTONS = [
  { label: "Chính sách đổi trả" },
  { label: "Phí vận chuyển" },
  { label: "Tư vấn chọn size S - XL" },
];

export function ChatWidget({ loggedInAs }: Readonly<{ loggedInAs?: { name: string; role: "customer" } }>) {
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const [input, setInput] = useState("");
  const [unread, setUnread] = useState(0);
  const [faqSent, setFaqSent] = useState(false);
  const [uploadingImage, setUploadingImage] = useState(false);
  const [orderPickerOpen, setOrderPickerOpen] = useState(false);
  const [loadingOrders, setLoadingOrders] = useState(false);
  const [orders, setOrders] = useState<OrderResponse[]>([]);
  const [draftOrder, setDraftOrder] = useState<AttachedOrderDTO | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const isAfterHours = new Date().getHours() >= 22 || new Date().getHours() < 7;
  const [conversationId, setConversationId] = useState<string | null>(null);

  const token = useSelector((state: any) => state.auth.accessToken);
  const user = useSelector((state: any) => state.auth.user);
  
  const isReady = !!loggedInAs || !!user;
  const userName = loggedInAs?.name ?? user?.fullName;

  const { messages, sendMessage, isConnected, hasMore, isLoadingMore, loadMore, typingUsers, sendTyping } = useChatWebSocket({ 
    token, 
    conversationId, 
    isViewing: open,
    userId: user?.id,
    userName: userName,
    userAvatar: user?.avatarUrl,
    onNewMessage: (msg: MessageDTO) => {
      if (!open && msg.senderId !== "user" && msg.senderId !== user?.id) {
        setUnread(prev => prev + 1);
      }
    }
  });

  const { messagesContainerRef, bottomRef, handleScroll, notifyTyping } = useChatUiHelpers({
    messages,
    hasMore,
    isLoadingMore,
    loadMore,
    sendTyping,
    scrollKey: String(open),
  });

  const handleInput = (val: string) => {
    setInput(val);
    notifyTyping();
  };

  useEffect(() => {
    if (isReady && token && !conversationId) {
      chatApi.getMyConversations().then((res: any) => {
        if (res?.data && res.data.length > 0) {
          const conv = res.data[0];
          setConversationId(conv.id);
          if (!open) {
            setUnread(conv.unreadCount);
          }
        } else if (open) {
          chatApi.startConversation().then((startRes: any) => {
            if (startRes && startRes.data) {
              setConversationId(startRes.data.id);
            }
          }).catch((err: any) => console.error("Could not start chat:", err));
        }
      }).catch((err: any) => console.error("Could not fetch conversation:", err));
    }
  }, [open, isReady, token, conversationId]);

  useEffect(() => {
    if (open) {
      setUnread(0);
    }
  }, [open]);

  const sendMsg = (text: string) => {
    if (!isConnected) return;
    const trimmed = text.trim();
    if (draftOrder) {
      sendMessage(trimmed || `Cho mình hỏi về đơn hàng #${draftOrder.orderCode ?? ""}`, "ORDER", undefined, draftOrder);
      setDraftOrder(null);
      setInput("");
      return;
    }
    if (!trimmed) return;
    sendMessage(trimmed, "TEXT");
    setInput("");
  };

  const handleImageUpload = async (file?: File) => {
    if (!file || !isConnected) return;
    if (!file.type.startsWith("image/")) {
      toast.error("Vui lòng chọn tệp hình ảnh hợp lệ");
      return;
    }
    try {
      setUploadingImage(true);
      const res = await chatApi.uploadChatImage(file);
      if (res?.mediaUrl) {
        const caption = input.trim() || "[Hình ảnh]";
        sendMessage(caption, "IMAGE", res.mediaUrl);
        setInput("");
      }
    } catch {
      toast.error("Tải ảnh lên thất bại");
    } finally {
      setUploadingImage(false);
    }
  };

  const handlePaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    const item = Array.from(e.clipboardData?.items || []).find((i) => i.type.startsWith("image/"));
    const file = item?.getAsFile();
    if (file) {
      e.preventDefault();
      handleImageUpload(file);
    }
  };

  const toggleOrderPicker = async () => {
    const next = !orderPickerOpen;
    setOrderPickerOpen(next);
    if (next && orders.length === 0) {
      try {
        setLoadingOrders(true);
        const res = await orderApi.getMyOrders();
        setOrders(Array.isArray(res?.data) ? res.data : []);
      } catch {
        toast.error("Không thể tải danh sách đơn hàng");
      } finally {
        setLoadingOrders(false);
      }
    }
  };

  const selectOrderToAttach = (order: OrderResponse) => {
    setDraftOrder({
      orderId: order.id,
      orderCode: order.orderCode,
      status: order.status,
      paymentStatus: order.paymentStatus,
      paymentMethod: order.paymentMethod,
      totalAmount: order.totalAmount,
      createdAt: order.createdAt,
      itemCount: order.items?.length || 0,
      items: (order.items || []).map((i) => ({
        productName: i.productName,
        productImageUrl: i.productImageUrl,
        selectedSize: i.selectedSize,
        selectedColor: i.selectedColor,
        quantity: i.quantity,
        price: i.price,
      })),
    });
    setOrderPickerOpen(false);
  };

  const sendFaq = (faq: typeof FAQ_BUTTONS[0]) => {
    if (!isConnected) return;
    sendMessage(faq.label, "TEXT");
    setFaqSent(true);
  };

  return (
    <div className="fixed bottom-5 right-5 z-50 flex flex-col items-end gap-3" style={{ fontFamily: "'DM Sans', sans-serif" }}>
      {/* Chat window */}
      {open && (
        <div className="w-80 bg-card border border-border rounded-2xl shadow-2xl overflow-hidden flex flex-col" style={{ height: "480px" }}>
          {/* Header */}
          <div className="bg-primary text-primary-foreground px-4 py-3 flex items-center gap-3 shrink-0">
            <div className="relative">
              <div className="w-9 h-9 bg-accent rounded-full flex items-center justify-center text-sm font-bold">A</div>
              <span className={`absolute -bottom-0.5 -right-0.5 w-3 h-3 rounded-full border-2 border-primary ${isConnected ? 'bg-emerald-400' : 'bg-gray-400'}`} />
            </div>
            <div className="flex-1 min-w-0">
              <p className="text-sm font-semibold">Hỗ trợ Holiday Fashion</p>
              <p className="text-xs text-primary-foreground/50">{isAfterHours ? "Ngoài giờ làm việc" : (isConnected ? "Đang trực tuyến" : "Đang kết nối...")}</p>
            </div>
            <button onClick={() => setOpen(false)} className="text-primary-foreground/50 hover:text-primary-foreground p-1 transition-colors">
              <X size={16} />
            </button>
          </div>

          {/* Guest form (if not logged in, though we need token so user should be logged in realistically) */}
          {!isReady ? (
            <div className="flex-1 flex flex-col justify-center px-5 py-6 space-y-4">
              <div className="text-center">
                <div className="w-14 h-14 bg-accent/10 rounded-full flex items-center justify-center mx-auto mb-3">
                  <Headphones size={24} className="text-accent" />
                </div>
                <h3 className="font-semibold text-sm">Bắt đầu trò chuyện</h3>
                <p className="text-xs text-muted-foreground mt-1">Vui lòng đăng nhập để chat với nhân viên</p>
                <button
                  type="button"
                  onClick={() => {
                    setOpen(false);
                    navigate("/login", { state: { from: "/b2c" } });
                  }}
                  className="mt-4 px-4 py-2 rounded-xl bg-primary text-primary-foreground text-xs font-semibold hover:bg-primary/90 transition-colors"
                >
                  Đăng nhập ngay
                </button>
              </div>
            </div>
          ) : (
            <>
              {/* Notice AI + 3-day TTL */}
              <div className="px-3 py-1.5 bg-muted/50 border-b border-border text-[10px] text-muted-foreground flex items-center justify-between gap-2 shrink-0">
                <span className="inline-flex items-center gap-1">
                  <Bot size={11} className="text-accent" /> AI trả lời sau 15s nếu nhân viên bận
                </span>
                <span>Lưu 3 ngày</span>
              </div>

              {/* Messages */}
              <div className="flex-1 overflow-y-auto px-3 py-3 space-y-3" ref={messagesContainerRef} onScroll={handleScroll}>
                {isLoadingMore && (
                  <div className="flex justify-center py-2">
                    <div className="animate-pulse flex gap-1">
                      <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce"></div>
                      <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.2s' }}></div>
                      <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.4s' }}></div>
                    </div>
                  </div>
                )}
                
                {messages.length === 0 && isConnected && (
                  <div className="flex gap-2">
                     <div className="w-6 h-6 rounded-full flex items-center justify-center text-xs font-bold shrink-0 mt-auto bg-muted text-muted-foreground">🤖</div>
                     <div className="max-w-[75%] items-start flex flex-col gap-0.5">
                       <div className="px-3 py-2 rounded-2xl text-xs leading-relaxed bg-muted text-foreground rounded-tl-sm">
                         {isAfterHours 
                           ? "Hiện tại cửa hàng đã nghỉ. Vui lòng để lại lời nhắn, chúng tôi sẽ liên hệ lại vào sáng mai 🌙"
                           : `Chào ${userName || "bạn"}! Cửa hàng thời trang Atmin có thể giúp gì cho bạn? 😊`}
                       </div>
                     </div>
                  </div>
                )}

                {messages.map(msg => {
                  const isUser = msg.senderId === user?.id || msg.senderId === "user";
                  const isBot = msg.senderId === "bot" || msg.senderId === "ai-assistant";
                  const bubbleStyle = isUser
                    ? "bg-primary text-primary-foreground rounded-tr-sm"
                    : isBot
                    ? "bg-muted text-foreground border border-accent/25 rounded-tl-sm"
                    : "bg-muted text-foreground rounded-tl-sm";

                  return (
                    <div key={msg.id} className={`flex gap-2 ${isUser ? "flex-row-reverse" : ""}`}>
                      {isUser ? (
                        user?.avatarUrl ? (
                          <img src={user.avatarUrl} alt="" className="w-6 h-6 rounded-full object-cover shrink-0 mt-auto bg-primary/10" />
                        ) : (
                          <div className="w-6 h-6 rounded-full flex items-center justify-center text-xs font-bold shrink-0 mt-auto bg-primary text-primary-foreground">
                            {userName?.[0] || "U"}
                          </div>
                        )
                      ) : (
                        msg.senderAvatar ? (
                          <img src={msg.senderAvatar} alt="" className="w-6 h-6 rounded-full object-cover shrink-0 mt-auto bg-accent/10" />
                        ) : (
                          <div className={`w-6 h-6 rounded-full flex items-center justify-center text-xs font-bold shrink-0 mt-auto ${isBot ? "bg-accent/15 text-accent" : "bg-accent text-white"}`}>
                            {isBot ? "🤖" : "A"}
                          </div>
                        )
                      )}
                      <div className={`max-w-[78%] ${isUser ? "items-end" : "items-start"} flex flex-col gap-0.5`}>
                        {isBot && (
                          <span className="text-[10px] font-medium text-accent px-1">Trợ lý AI Holiday</span>
                        )}
                        <ChatMessageContent
                          message={msg}
                          bubbleStyle={bubbleStyle}
                          compact
                          onInspectOrder={() => {
                            setOpen(false);
                            navigate("/orders");
                          }}
                        />
                        <span className="text-[10px] text-muted-foreground px-1 flex items-center gap-1 justify-end">
                          {new Date(msg.createdAt).toLocaleTimeString([], {hour: '2-digit', minute:'2-digit'})}
                          {isUser && (() => {
                            const tick = renderMessageStatusIcon(msg.status);
                            return <span className={tick.className}>{tick.symbol}</span>;
                          })()}
                        </span>
                      </div>
                    </div>
                  );
                })}

                {/* FAQ quick buttons */}
                {messages.length > 0 && !faqSent && (
                  <div className="space-y-1.5 pt-1">
                    <p className="text-xs text-muted-foreground text-center">Câu hỏi thường gặp:</p>
                    {FAQ_BUTTONS.map(faq => (
                      <button key={faq.label} onClick={() => sendFaq(faq)}
                        className="w-full text-left text-xs px-3 py-2 border border-accent/30 text-accent bg-accent/5 rounded-xl hover:bg-accent/10 transition-colors">
                        {faq.label}
                      </button>
                    ))}
                  </div>
                )}
                <div ref={bottomRef} />
              </div>

              {/* Typing indicator */}
              {typingUsers.length > 0 && (
                <div className="px-4 pb-2 flex gap-2 items-center">
                  <div className="w-6 h-6 rounded-full flex items-center justify-center text-xs font-bold bg-accent/20 text-accent">
                    A
                  </div>
                  <div className="px-3 py-2 rounded-2xl bg-muted text-foreground flex gap-1 items-center rounded-tl-sm h-8">
                    <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce"></div>
                    <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.2s' }}></div>
                    <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.4s' }}></div>
                  </div>
                </div>
              )}

              {/* Order picker popover */}
              {orderPickerOpen && (
                <div className="shrink-0 max-h-44 overflow-y-auto border-t border-border bg-muted/40 p-2.5 space-y-1.5">
                  <div className="flex items-center justify-between px-1">
                    <span className="text-[11px] font-semibold text-foreground">Chọn đơn hàng để hỏi</span>
                    <button
                      type="button"
                      onClick={() => setOrderPickerOpen(false)}
                      className="text-muted-foreground hover:text-foreground"
                    >
                      <X size={13} />
                    </button>
                  </div>
                  {loadingOrders ? (
                    <div className="py-4 text-center"><Loader2 className="w-4 h-4 animate-spin mx-auto text-accent" /></div>
                  ) : orders.length === 0 ? (
                    <p className="text-[11px] text-muted-foreground text-center py-3">Bạn chưa có đơn hàng nào.</p>
                  ) : (
                    orders.slice(0, 10).map((ord) => (
                      <button
                        key={ord.id}
                        type="button"
                        onClick={() => selectOrderToAttach(ord)}
                        className="w-full text-left p-2 rounded-lg bg-card border border-border hover:border-accent transition-colors text-xs flex items-center justify-between gap-2"
                      >
                        <div className="min-w-0">
                          <p className="font-semibold truncate">
                            Đơn #{ord.orderCode} · {fmt(ord.totalAmount)}
                          </p>
                          <p className="text-[10px] text-muted-foreground truncate">
                            {ord.items?.[0]?.productName || "Sản phẩm"}
                            {(ord.items?.length || 0) > 1 ? ` +${ord.items.length - 1} món` : ""}
                          </p>
                        </div>
                        <span className="text-[10px] px-1.5 py-0.5 rounded bg-accent/15 text-accent shrink-0">
                          Chọn
                        </span>
                      </button>
                    ))
                  )}
                </div>
              )}

              {/* Draft attached order pill */}
              {draftOrder && (
                <div className="shrink-0 px-3 py-1.5 bg-accent/10 border-t border-accent/20 flex items-center justify-between gap-2 text-xs">
                  <span className="inline-flex items-center gap-1.5 truncate text-accent font-medium">
                    <Package size={13} /> Đính kèm Đơn #{draftOrder.orderCode} ({fmt(draftOrder.totalAmount)})
                  </span>
                  <button
                    type="button"
                    onClick={() => setDraftOrder(null)}
                    aria-label="Gỡ đơn hàng đính kèm"
                    className="text-muted-foreground hover:text-foreground shrink-0"
                  >
                    <X size={13} />
                  </button>
                </div>
              )}

              {/* Input */}
              <div className="shrink-0 border-t border-border px-2.5 py-2.5 flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={toggleOrderPicker}
                  disabled={!isConnected}
                  title="Đính kèm đơn hàng đã đặt"
                  aria-label="Đính kèm đơn hàng"
                  className={`p-1.5 rounded-lg transition-colors ${orderPickerOpen ? "bg-accent/15 text-accent" : "text-muted-foreground hover:text-foreground hover:bg-muted"} disabled:opacity-40`}
                >
                  <Package size={16} />
                </button>
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  disabled={!isConnected || uploadingImage}
                  title="Gửi ảnh"
                  aria-label="Gửi ảnh"
                  className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition-colors disabled:opacity-40"
                >
                  {uploadingImage ? <Loader2 size={16} className="animate-spin text-accent" /> : <ImagePlus size={16} />}
                </button>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/*"
                  className="hidden"
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (file) handleImageUpload(file);
                    e.target.value = "";
                  }}
                />
                <input
                  value={input}
                  onChange={e => handleInput(e.target.value)}
                  onPaste={handlePaste}
                  onKeyDown={e => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); sendMsg(input); } }}
                  placeholder={draftOrder ? "Nhập câu hỏi về đơn hàng..." : "Nhập tin nhắn hoặc dán ảnh..."}
                  className="flex-1 min-w-0 text-xs px-3 py-2 rounded-xl border border-border bg-input-background focus:outline-none focus:ring-1 focus:ring-accent/30"
                />
                <button
                  type="button"
                  onClick={() => sendMsg(input)}
                  disabled={(!input.trim() && !draftOrder) || !isConnected}
                  className="w-8 h-8 shrink-0 bg-accent text-white rounded-xl flex items-center justify-center hover:bg-accent/90 transition-colors disabled:opacity-40"
                >
                  <Send size={13} />
                </button>
              </div>
            </>
          )}
        </div>
      )}

      {/* Floating bubble */}
      <button onClick={() => { setOpen(v => !v); setUnread(0); }}
        className="w-13 h-13 bg-accent text-white rounded-full shadow-xl flex items-center justify-center hover:bg-accent/90 hover:scale-105 transition-all relative"
        style={{ width: 52, height: 52 }}>
        {open ? <X size={20} /> : <MessageCircle size={22} />}
        {!open && unread > 0 && (
          <span className="absolute -top-1 -right-1 bg-destructive text-white text-xs w-5 h-5 rounded-full flex items-center justify-center font-bold animate-pulse">
            {unread}
          </span>
        )}
      </button>
    </div>
  );
}
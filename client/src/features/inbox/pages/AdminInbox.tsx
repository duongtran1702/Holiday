import { useState, useEffect, useRef } from "react";
import { useNavigate } from "react-router-dom";
import { Send, ArrowLeft, ImagePlus, Bot, Loader2 } from "lucide-react";
import { useSelector } from "react-redux";
import { toast } from "sonner";
import { useChatWebSocket } from "../hooks/useChatWebSocket";
import { renderMessageStatusIcon, useChatUiHelpers } from "../hooks/useChatUiHelpers";
import { ChatMessageContent } from "../components/ChatMessageContent";
import { chatApi } from "../services/chat.api";
import { ConversationDTO } from "../../../core/types";

const ROLE_COLOR: Record<string, string> = {
  DIRECT: "bg-blue-50 text-blue-700",
  GROUP: "bg-purple-50 text-purple-700",
};

const ROLE_LABEL: Record<string, string> = {
  DIRECT: "Trực tiếp",
  GROUP: "Nhóm",
};

const formatTimeAgo = (dateStr: string) => {
  const date = new Date(dateStr);
  const now = new Date();
  const diffInSeconds = Math.floor((now.getTime() - date.getTime()) / 1000);
  if (diffInSeconds < 60) return "vừa xong";
  const diffInMinutes = Math.floor(diffInSeconds / 60);
  if (diffInMinutes < 60) return `${diffInMinutes} phút trước`;
  const diffInHours = Math.floor(diffInMinutes / 60);
  if (diffInHours < 24) return `${diffInHours} giờ trước`;
  return date.toLocaleDateString();
};

export function AdminInbox() {
  const navigate = useNavigate();
  const [convos, setConvos] = useState<ConversationDTO[]>([]);
  const [activeId, setActiveId] = useState<string>("");
  const [reply, setReply] = useState("");
  const [layout, setLayout] = useState<"standard" | "reversed">("standard");
  const [uploadingImage, setUploadingImage] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Auth token
  const token = useSelector((state: any) => state.auth.accessToken);
  const user = useSelector((state: any) => state.auth.user);

  const fetchConvos = () => {
    chatApi.getAllConversations().then(res => {
      if (res?.data) {
        setConvos(res.data);
      }
    });
  };

  const { messages, sendMessage, isConnected, hasMore, isLoadingMore, loadMore, typingUsers, sendTyping, presenceMap } = useChatWebSocket({ 
    token, 
    conversationId: activeId,
    onAdminUpdate: () => fetchConvos(),
    userId: user?.id,
    userName: user?.fullName,
    userAvatar: user?.avatarUrl
  });

  const { messagesContainerRef, bottomRef, handleScroll, notifyTyping } = useChatUiHelpers({
    messages,
    hasMore,
    isLoadingMore,
    loadMore,
    sendTyping,
    scrollKey: activeId,
  });

  const handleInput = (val: string) => {
    setReply(val);
    notifyTyping();
  };

  const active = convos.find(c => c.id === activeId);
  const staffOnRight = layout === "standard";

  // Load conversations
  useEffect(() => {
    if (token) {
      fetchConvos();
    }
  }, [token]);

  const sendReply = () => {
    if (!reply.trim() || !activeId || !isConnected) return;
    sendMessage(reply.trim(), "TEXT");
    setReply("");
  };

  const handleImageUpload = async (file?: File) => {
    if (!file || !activeId || !isConnected) return;
    if (!file.type.startsWith("image/")) {
      toast.error("Vui lòng chọn tệp hình ảnh hợp lệ");
      return;
    }
    try {
      setUploadingImage(true);
      const res = await chatApi.uploadChatImage(file);
      if (res?.mediaUrl) {
        sendMessage(reply.trim() || "[Hình ảnh]", "IMAGE", res.mediaUrl);
        setReply("");
      }
    } catch {
      toast.error("Tải ảnh lên thất bại");
    } finally {
      setUploadingImage(false);
    }
  };

  const handleToggleAi = async () => {
    if (!active) return;
    const next = !(active.aiEnabled ?? true);
    try {
      const res = await chatApi.toggleAiAssistant(active.id, next);
      if (res?.data) {
        setConvos(prev => prev.map(c => c.id === active.id ? res.data : c));
      }
      toast.success(next ? "Đã bật Trợ lý AI tự động sau 15s" : "Đã tạm tắt Trợ lý AI cho hội thoại này");
    } catch {
      toast.error("Không thể cập nhật trạng thái AI");
    }
  };

  const markRead = (id: string) => {
    setActiveId(id);
    setConvos(prev => prev.map(c => c.id === id ? { ...c, unreadCount: 0 } : c));
  };

  const totalUnread = convos.reduce((s, c) => s + c.unreadCount, 0);
  const unreadConversations = convos.filter(c => c.unreadCount > 0).length;

  return (
    <div className="flex h-full gap-0 -m-5 overflow-hidden rounded-xl border border-border bg-card" style={{ height: "calc(100vh - 120px)" }}>
      {/* Left: conversation list */}
      <div className="w-64 shrink-0 border-r border-border flex flex-col">
        <div className="px-4 py-3 border-b border-border flex items-center justify-between">
          <div>
            <h2 className="text-sm font-semibold">Hộp thư hỗ trợ</h2>
            {totalUnread > 0 && <p className="text-xs text-accent mt-0.5">{unreadConversations} khách / {totalUnread} tin mới</p>}
          </div>
          <span className="text-xs bg-muted text-muted-foreground px-2 py-0.5 rounded-full">{convos.length}</span>
        </div>
        <div className="flex-1 overflow-y-auto divide-y divide-border">
          {convos.map(c => (
            <button key={c.id} onClick={() => markRead(c.id)}
              className={`w-full text-left px-4 py-3 hover:bg-muted/40 transition-colors ${activeId === c.id ? "bg-accent/5 border-l-2 border-accent" : ""}`}>
              <div className="flex items-start gap-2.5">
                {c.avatarUrl ? (
                  <div className="relative shrink-0 mt-0.5">
                    <img src={c.avatarUrl} alt="" className="w-8 h-8 rounded-full object-cover" />
                    {c.participantId && presenceMap[c.participantId]?.online && (
                      <span className="absolute bottom-0 right-0 w-2.5 h-2.5 bg-green-500 border-2 border-white rounded-full"></span>
                    )}
                  </div>
                ) : (
                  <div className={`relative shrink-0 mt-0.5 w-8 h-8 rounded-full flex items-center justify-center text-xs font-bold ${c.type === "GROUP" ? "bg-purple-100 text-purple-700" : "bg-blue-100 text-blue-700"}`}>
                    {c.name ? c.name[0] : "K"}
                    {c.participantId && presenceMap[c.participantId]?.online && (
                      <span className="absolute bottom-0 right-0 w-2.5 h-2.5 bg-green-500 border-2 border-white rounded-full"></span>
                    )}
                  </div>
                )}
                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1 mb-0.5">
                    <p className="text-xs font-semibold truncate">{c.name || "Khách hàng"}</p>
                    <span className="text-xs text-muted-foreground shrink-0">
                      {c.lastMessage ? new Date(c.lastMessage.createdAt).toLocaleTimeString([], {hour: '2-digit', minute:'2-digit'}) : ""}
                    </span>
                  </div>
                  <p className="text-xs text-muted-foreground truncate leading-relaxed">
                    {c.lastMessage ? c.lastMessage.content : "Chưa có tin nhắn"}
                  </p>
                  <div className="flex items-center gap-1 mt-1 flex-wrap">
                    <span className={`text-xs px-1.5 py-0.5 rounded-full font-medium ${ROLE_COLOR[c.type] || ROLE_COLOR.DIRECT}`}>
                      {ROLE_LABEL[c.type] || ROLE_LABEL.DIRECT}
                    </span>
                    {c.unreadCount > 0 && <span className="ml-auto bg-accent text-white text-xs w-4 h-4 rounded-full flex items-center justify-center font-bold">{c.unreadCount}</span>}
                  </div>
                </div>
              </div>
            </button>
          ))}
        </div>
      </div>

      {/* Right: chat detail */}
      <div className="flex-1 flex flex-col min-w-0">
        {active ? (
          <>
            {/* Chat header */}
            <div className="shrink-0 px-5 py-3 border-b border-border flex items-center gap-3 bg-card">
              {active.avatarUrl ? (
                <img src={active.avatarUrl} alt="" className="w-9 h-9 rounded-full object-cover shrink-0" />
              ) : (
                <div className={`w-9 h-9 rounded-full flex items-center justify-center text-sm font-bold shrink-0 ${active.type === "GROUP" ? "bg-purple-100 text-purple-700" : "bg-blue-100 text-blue-700"}`}>
                  {active.name ? active.name[0] : "K"}
                </div>
              )}
              <div className="flex-1 min-w-0">
                <div className="flex items-center gap-2 flex-wrap">
                  <p className="text-sm font-semibold">{active.name || "Khách hàng"}</p>
                  <span className={`text-xs px-2 py-0.5 rounded-full font-medium ${ROLE_COLOR[active.type] || ROLE_COLOR.DIRECT}`}>
                    {ROLE_LABEL[active.type] || ROLE_LABEL.DIRECT}
                  </span>
                </div>
                {(() => {
                  const p = active.participantId ? presenceMap[active.participantId] : null;
                  if (p?.online) {
                    return <p className="text-xs text-green-500 mt-0.5 font-medium">● Đang trực tuyến</p>;
                  }
                  if (p?.lastSeenAt) {
                    return <p className="text-xs text-muted-foreground mt-0.5">Hoạt động {formatTimeAgo(p.lastSeenAt)}</p>;
                  }
                  return <p className="text-xs text-muted-foreground mt-0.5">Ngoại tuyến</p>;
                })()}
              </div>
              {/* Actions */}
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={handleToggleAi}
                  title="Tự động trả lời sau 15 giây nếu nhân viên chưa phản hồi"
                  className={`flex items-center gap-1.5 text-xs px-3 py-1.5 border rounded-lg transition-colors ${
                    (active.aiEnabled ?? true)
                      ? "border-accent/40 bg-accent/10 text-accent font-medium"
                      : "border-border text-muted-foreground hover:bg-muted"
                  }`}
                >
                  <Bot size={13} />
                  {(active.aiEnabled ?? true) ? "AI: Bật (15s)" : "AI: Đang tắt"}
                </button>
                {/* Layout toggle */}
                <button
                  type="button"
                  onClick={() => setLayout(l => l === "standard" ? "reversed" : "standard")}
                  title={layout === "standard" ? "Đang: Tôi bên phải — Nhấn để đổi" : "Đang: Tôi bên trái — Nhấn để đổi"}
                  className="flex items-center gap-1.5 text-xs px-3 py-1.5 border border-border rounded-lg hover:bg-muted transition-colors text-muted-foreground">
                  <ArrowLeft size={12} className={layout === "standard" ? "rotate-180" : ""} />
                  {layout === "standard" ? "Tôi: Phải" : "Tôi: Trái"}
                </button>
              </div>
            </div>
            <div className="px-5 py-1 bg-muted/40 border-b border-border text-[11px] text-muted-foreground flex items-center justify-between">
              <span>Đoạn chat tự động xóa sau 3 ngày nếu không có tương tác mới</span>
              {active.expireAt && (
                <span>Hết hạn: {new Date(active.expireAt).toLocaleString("vi-VN")}</span>
              )}
            </div>

            {/* Messages */}
            <div className="flex-1 overflow-y-auto px-5 py-4 space-y-4 bg-muted/10" ref={messagesContainerRef} onScroll={handleScroll}>
              {isLoadingMore && (
                <div className="flex justify-center py-2">
                  <div className="animate-pulse flex gap-1">
                    <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce"></div>
                    <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.2s' }}></div>
                    <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.4s' }}></div>
                  </div>
                </div>
              )}
              {messages.map(msg => {
                const isFromCustomer = active.participantId
                  ? msg.senderId === active.participantId
                  : msg.senderId !== user?.id && msg.senderId !== "bot" && msg.senderId !== "ai-assistant";
                const isMyMsg = !isFromCustomer;
                const isBotMsg = msg.senderId === "bot" || msg.senderId === "ai-assistant";
                const myOnRight = staffOnRight;
                const bubbleRight = isMyMsg ? myOnRight : !myOnRight;
                const bubbleColor = !isMyMsg
                  ? "bg-muted text-foreground"
                  : isBotMsg
                  ? "bg-muted text-foreground border border-border"
                  : "bg-accent text-white";
                const bubbleCorner = bubbleRight ? "rounded-tr-sm" : "rounded-tl-sm";
                const bubbleStyle = `${bubbleColor} ${bubbleCorner}`;

                return (
                  <div key={msg.id} className={`flex gap-2.5 ${bubbleRight ? "flex-row-reverse" : ""}`}>
                    {/* Avatar */}
                    {isMyMsg ? (
                      msg.senderAvatar ? (
                        <img src={msg.senderAvatar} alt="" className="w-7 h-7 rounded-full object-cover shrink-0 mt-auto bg-accent" />
                      ) : (
                        <div className={`w-7 h-7 rounded-full flex items-center justify-center text-xs font-bold shrink-0 mt-auto ${isBotMsg ? "bg-muted text-muted-foreground" : "bg-accent text-white"}`}>
                          {isBotMsg ? "🤖" : (msg.senderName?.[0] || "NV")}
                        </div>
                      )
                    ) : (
                      msg.senderAvatar || active.avatarUrl ? (
                        <img src={msg.senderAvatar || active.avatarUrl} alt="" className="w-7 h-7 rounded-full object-cover shrink-0 mt-auto bg-blue-100" />
                      ) : (
                        <div className="w-7 h-7 rounded-full flex items-center justify-center text-xs font-bold shrink-0 mt-auto bg-blue-100 text-blue-700">
                          {msg.senderName?.[0] || active.name?.[0] || "K"}
                        </div>
                      )
                    )}
                    {/* Bubble */}
                    <div className={`max-w-[65%] flex flex-col gap-0.5 ${bubbleRight ? "items-end" : "items-start"}`}>
                      <span className="text-xs text-muted-foreground px-1">
                        {isMyMsg ? (msg.senderName || "Tôi") : (msg.senderName || active.name || "Khách hàng")}
                      </span>
                      <ChatMessageContent
                        message={msg}
                        bubbleStyle={bubbleStyle}
                        onInspectOrder={() => navigate("/admin/orders")}
                      />
                      <span className={`text-[10px] text-muted-foreground px-1 flex items-center gap-1 ${bubbleRight ? "justify-end" : "justify-start"}`}>
                        {new Date(msg.createdAt).toLocaleTimeString([], {hour: '2-digit', minute:'2-digit'})}
                        {isMyMsg && (() => {
                          const tick = renderMessageStatusIcon(msg.status);
                          return <span className={tick.className}>{tick.symbol}</span>;
                        })()}
                      </span>
                    </div>
                  </div>
                );
              })}
              <div ref={bottomRef} />
            </div>

            {/* Typing indicator */}
            {typingUsers.length > 0 && (
              <div className="px-5 pb-2 pt-2 bg-muted/10 flex gap-2 items-center">
                <div className="w-6 h-6 rounded-full flex items-center justify-center text-xs font-bold bg-blue-100 text-blue-700">
                  {active.name?.[0] || "K"}
                </div>
                <div className="px-3 py-2 rounded-2xl bg-muted text-foreground flex gap-1 items-center rounded-tl-sm h-8">
                  <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce"></div>
                  <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.2s' }}></div>
                  <div className="w-1.5 h-1.5 bg-accent/50 rounded-full animate-bounce" style={{ animationDelay: '0.4s' }}></div>
                </div>
              </div>
            )}

            {/* Reply input */}
            <div className="shrink-0 border-t border-border px-5 py-3 bg-card">
              <div className="flex items-end gap-2.5">
                <textarea value={reply} onChange={e => handleInput(e.target.value)}
                  onPaste={(e) => {
                    const item = Array.from(e.clipboardData?.items || []).find((i) => i.type.startsWith("image/"));
                    const file = item?.getAsFile();
                    if (file) {
                      e.preventDefault();
                      handleImageUpload(file);
                    }
                  }}
                  onKeyDown={e => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); sendReply(); } }}
                  placeholder={`Trả lời ${active.name || "Khách hàng"} (có thể dán ảnh)...`} rows={2}
                  disabled={!isConnected}
                  className="flex-1 text-sm px-3 py-2 border border-border rounded-xl bg-input-background focus:outline-none focus:ring-1 focus:ring-accent/30 resize-none" />
                <div className="flex flex-col gap-1.5 shrink-0">
                  <button
                    type="button"
                    onClick={sendReply}
                    disabled={!reply.trim() || !isConnected}
                    className="w-9 h-9 bg-accent text-white rounded-xl flex items-center justify-center hover:bg-accent/90 transition-colors disabled:opacity-40"
                    title="Gửi tin nhắn"
                  >
                    <Send size={15} />
                  </button>
                  <button
                    type="button"
                    onClick={() => fileInputRef.current?.click()}
                    disabled={!isConnected || uploadingImage}
                    className="w-9 h-9 border border-border rounded-xl flex items-center justify-center text-muted-foreground hover:text-foreground hover:bg-muted transition-colors disabled:opacity-40"
                    title="Gửi ảnh"
                  >
                    {uploadingImage ? <Loader2 size={14} className="animate-spin text-accent" /> : <ImagePlus size={14} />}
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
                </div>
              </div>
            </div>
          </>
        ) : (
          <div className="flex-1 flex items-center justify-center text-muted-foreground">
            Chọn một cuộc hội thoại để xem
          </div>
        )}
      </div>
    </div>
  );
}

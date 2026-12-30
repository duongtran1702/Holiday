import { useState, useEffect, useCallback, useRef } from 'react';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { toast } from 'sonner';
import { chatApi } from '../services/chat.api';
import { AttachedOrderDTO, ContentType, MessageDTO, MessageRequest } from '../../../core/types';
import { store } from '../../../core/store/store';

interface UseChatOptions {
  token: string | null;
  conversationId: string | null;
  onAdminUpdate?: () => void;
  onNewMessage?: (msg: MessageDTO) => void;
  isViewing?: boolean; // True nếu người dùng đang thực sự mở khung chat/hộp thư
  userId?: string;
  userName?: string;
  userAvatar?: string;
}

export function useChatWebSocket({ token, conversationId, onAdminUpdate, onNewMessage, isViewing = true, userId, userName, userAvatar }: UseChatOptions) {
  const [messages, setMessages] = useState<MessageDTO[]>([]);
  const [isConnected, setIsConnected] = useState(false);
  const [hasMore, setHasMore] = useState(true);
  const [isLoadingMore, setIsLoadingMore] = useState(false);
  const [typingUsers, setTypingUsers] = useState<string[]>([]);
  const [presenceMap, setPresenceMap] = useState<Record<string, { online: boolean, lastSeenAt?: string }>>({});
  const clientRef = useRef<Client | null>(null);
  const subscriptionRef = useRef<StompSubscription | null>(null);
  const typingSubRef = useRef<StompSubscription | null>(null);
  const readSubRef = useRef<StompSubscription | null>(null);
  const errorSubRef = useRef<StompSubscription | null>(null);
  const presenceSubRef = useRef<StompSubscription | null>(null);
  const isViewingRef = useRef(isViewing);
  const userIdRef = useRef(userId);
  const conversationIdRef = useRef(conversationId);
  conversationIdRef.current = conversationId;

  useEffect(() => {
    userIdRef.current = userId;
  }, [userId]);
  const typingTimeoutsRef = useRef<{ [key: string]: ReturnType<typeof setTimeout> }>({});
  const markAsReadTimeout = useRef<ReturnType<typeof setTimeout> | null>(null);
  const onNewMessageRef = useRef(onNewMessage);
  const onAdminUpdateRef = useRef(onAdminUpdate);
  onAdminUpdateRef.current = onAdminUpdate;

  useEffect(() => {
    onNewMessageRef.current = onNewMessage;
  }, [onNewMessage]);

  const triggerMarkAsRead = useCallback((convId: string) => {
    if (markAsReadTimeout.current) clearTimeout(markAsReadTimeout.current);
    markAsReadTimeout.current = setTimeout(() => {
      chatApi.markAsRead(convId).catch(err => console.error("Mark as read failed:", err));
    }, 1000);
  }, []);

  useEffect(() => {
    isViewingRef.current = isViewing;
  }, [isViewing]);

  // Load history when conversation changes
  useEffect(() => {
    if (conversationId && token) {
      chatApi.getMessages(conversationId).then(res => {
        if (res && res.data) {
          // Assuming API returns newest first (desc), we might need to reverse it for chat UI
          setHasMore(res.data.length >= 20);
          setMessages(res.data.reverse());
        }
      });
    } else {
      setMessages([]);
      setHasMore(true);
    }
  }, [conversationId, token]);

  // Load initial presence (chỉ phía Admin/Staff có quyền VIEW_INBOX)
  useEffect(() => {
    if (token && onAdminUpdateRef.current) {
      chatApi.getPresence().then(res => {
        if (res?.data) {
          const initPresence: Record<string, { online: boolean }> = {};
          res.data.forEach(id => {
            initPresence[id] = { online: true };
          });
          setPresenceMap(prev => ({ ...prev, ...initPresence }));
        }
      }).catch(err => console.error("Failed to load presence:", err));
    }
  }, [token]);

  // Optionally mark as read when viewing status changes to true
  useEffect(() => {
    if (conversationId && token && isViewing) {
      triggerMarkAsRead(conversationId);
    }
  }, [conversationId, token, isViewing, triggerMarkAsRead]);

  // Connect STOMP
  useEffect(() => {
    if (!token) return;

    const wsUrl = import.meta.env.VITE_WS_URL || 'http://localhost:8080/ws-chat';
    const client = new Client({
      webSocketFactory: () => new SockJS(wsUrl),
      beforeConnect: () => {
        const latestToken = store.getState().auth.accessToken || token;
        if (latestToken) {
          client.connectHeaders = {
            Authorization: `Bearer ${latestToken}`
          };
        }
      },
      connectHeaders: {
        Authorization: `Bearer ${token}`
      },
      debug: (str) => console.log('STOMP: ', str),
      reconnectDelay: 5000,
      heartbeatIncoming: 4000,
      heartbeatOutgoing: 4000,
    });

    client.onConnect = () => {
      setIsConnected(true);
      const currentConvId = conversationIdRef.current;
      // If we have an active conversation, subscribe to it immediately after connecting
      if (currentConvId) {
        subscribeToConversation(client, currentConvId);
        
        // Fetch missed messages on reconnect
        chatApi.getMessages(currentConvId).then(res => {
          if (res?.data) {
             const fetched = res.data.reverse();
             setMessages(prev => {
               const map = new Map(prev.map(m => [m.id, m]));
               fetched.forEach(m => map.set(m.id, m));
               return Array.from(map.values()).sort((a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime());
             });
          }
        }).catch(err => console.error("Failed to sync messages:", err));
      }
      if (onAdminUpdateRef.current) {
        client.subscribe('/topic/admin/conversations', () => {
          onAdminUpdateRef.current?.();
        });
      }
      
      presenceSubRef.current = client.subscribe('/topic/presence', (msg: IMessage) => {
        try {
          const data = JSON.parse(msg.body);
          setPresenceMap(prev => ({
            ...prev,
            [data.userId]: { online: data.online, lastSeenAt: data.lastSeenAt }
          }));
        } catch (e) {
          console.error("Failed to parse presence msg:", e);
        }
      });
    };

    client.onStompError = (frame) => {
      console.error('Broker reported error: ' + frame.headers['message']);
      console.error('Additional details: ' + frame.body);
    };

    client.onDisconnect = () => {
      setIsConnected(false);
    };

    client.activate();
    clientRef.current = client;

    return () => {
      client.deactivate();
    };
  }, [token]);

  // Handle subscription change when conversationId changes
  useEffect(() => {
    const client = clientRef.current;
    if (client && client.connected && conversationId) {
      subscribeToConversation(client, conversationId);
    }

    return () => {
      if (subscriptionRef.current) {
        subscriptionRef.current.unsubscribe();
        subscriptionRef.current = null;
      }
      if (typingSubRef.current) {
        typingSubRef.current.unsubscribe();
        typingSubRef.current = null;
      }
      if (readSubRef.current) {
        readSubRef.current.unsubscribe();
        readSubRef.current = null;
      }
      if (errorSubRef.current) {
        errorSubRef.current.unsubscribe();
        errorSubRef.current = null;
      }
    };
  }, [conversationId]);

  const subscribeToConversation = (client: Client, convId: string) => {
    if (subscriptionRef.current) subscriptionRef.current.unsubscribe();
    if (typingSubRef.current) typingSubRef.current.unsubscribe();
    if (readSubRef.current) readSubRef.current.unsubscribe();
    if (errorSubRef.current) errorSubRef.current.unsubscribe();

    subscriptionRef.current = client.subscribe(`/topic/conversation/${convId}`, (msg: IMessage) => {
      const newMsg: MessageDTO = JSON.parse(msg.body);

      if (onNewMessageRef.current) {
        onNewMessageRef.current(newMsg);
      }

      setMessages(prev => {
        if (prev.some(m => m.id === newMsg.id)) return prev;

        const tempIndex = prev.findIndex(
          m =>
            m.id.startsWith('temp-') &&
            m.content === newMsg.content &&
            m.contentType === newMsg.contentType &&
            (m.mediaUrl || '') === (newMsg.mediaUrl || '')
        );
        if (tempIndex !== -1) {
          const updated = [...prev];
          updated[tempIndex] = newMsg;
          return updated;
        }

        return [...prev, newMsg];
      });

      if (isViewingRef.current) {
        triggerMarkAsRead(convId);
      }
    });

    errorSubRef.current = client.subscribe(`/topic/conversation/${convId}/errors`, (msg: IMessage) => {
      try {
        const errPayload = JSON.parse(msg.body);
        if (errPayload?.message) {
          toast.error(errPayload.message);
        }
      } catch {
        // Bỏ qua frame lỗi không parse được
      }
    });

    typingSubRef.current = client.subscribe(`/topic/conversation/${convId}/typing`, (msg: IMessage) => {
      const typingUserId = msg.body;
      if (typingUserId !== userId) {
        setTypingUsers(prev => {
          if (!prev.includes(typingUserId)) return [...prev, typingUserId];
          return prev;
        });

        if (typingTimeoutsRef.current[typingUserId]) {
          clearTimeout(typingTimeoutsRef.current[typingUserId]);
        }
        typingTimeoutsRef.current[typingUserId] = setTimeout(() => {
          setTypingUsers(prev => prev.filter(id => id !== typingUserId));
          delete typingTimeoutsRef.current[typingUserId];
        }, 3000);
      }
    });

    readSubRef.current = client.subscribe(`/topic/conversation/${convId}/read`, (msg: IMessage) => {
      let readerId = "";
      try {
        const payload = JSON.parse(msg.body);
        readerId = payload.readerId;
      } catch (e) {
        readerId = msg.body.replace(/"/g, '');
      }
      
      setMessages(prev => prev.map(m => {
        if (m.senderId !== readerId && m.status !== "READ") {
          return { ...m, status: "READ" };
        }
        return m;
      }));
    });
  };

  const sendMessage = useCallback((
    content: string,
    contentType: ContentType = "TEXT",
    mediaUrl?: string,
    attachedOrder?: AttachedOrderDTO
  ) => {
    if (!clientRef.current || !clientRef.current.connected || !conversationId) return;

    const request: MessageRequest = {
      conversationId,
      content,
      contentType,
      mediaUrl,
      attachedOrder
    };

    clientRef.current.publish({
      destination: '/app/chat.send',
      body: JSON.stringify(request)
    });

    const tempId = `temp-${Date.now()}`;
    const optimisticMsg: MessageDTO = {
      id: tempId,
      conversationId,
      senderId: userId || "user",
      senderName: userName || "You",
      senderAvatar: userAvatar,
      content,
      contentType,
      mediaUrl,
      attachedOrder,
      status: "SENT",
      createdAt: new Date().toISOString()
    };
    setMessages(prev => [...prev, optimisticMsg]);
  }, [conversationId, userId, userName, userAvatar]);

  const sendTyping = useCallback(() => {
    if (!clientRef.current || !clientRef.current.connected || !conversationId) return;

    clientRef.current.publish({
      destination: '/app/chat.typing',
      body: JSON.stringify({ conversationId })
    });
  }, [conversationId]);

  const loadMore = useCallback(async () => {
    if (!conversationId || isLoadingMore || !hasMore || messages.length === 0) return;
    setIsLoadingMore(true);
    
    try {
      const oldestMessage = messages[0];
      if (oldestMessage.id.startsWith('temp-')) {
         setIsLoadingMore(false);
         return;
      }
      
      const res = await chatApi.getMessages(conversationId, oldestMessage.id);
      if (res?.data) {
        if (res.data.length < 20) {
          setHasMore(false);
        }
        if (res.data.length > 0) {
          const fetched = res.data.reverse();
          setMessages(prev => {
             const map = new Map();
             fetched.forEach(m => map.set(m.id, m));
             prev.forEach(m => map.set(m.id, m));
             return Array.from(map.values()).sort((a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime());
          });
        }
      }
    } catch (err) {
      console.error("Failed to load more messages:", err);
    } finally {
      setIsLoadingMore(false);
    }
  }, [conversationId, messages, isLoadingMore, hasMore]);

  return {
    messages,
    isConnected,
    sendMessage,
    setMessages, // Expose if we want to optimistically update UI
    hasMore,
    isLoadingMore,
    loadMore,
    typingUsers,
    sendTyping,
    presenceMap
  };
}

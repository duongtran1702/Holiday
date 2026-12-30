import { useEffect, useRef } from "react";
import { MessageDTO } from "../../../core/types";

interface UseChatUiHelpersOptions {
  messages: MessageDTO[];
  hasMore: boolean;
  isLoadingMore: boolean;
  loadMore: () => void;
  sendTyping: () => void;
  scrollKey?: string;
}

export function useChatUiHelpers({
  messages,
  hasMore,
  isLoadingMore,
  loadMore,
  sendTyping,
  scrollKey = "",
}: UseChatUiHelpersOptions) {
  const messagesContainerRef = useRef<HTMLDivElement>(null);
  const bottomRef = useRef<HTMLDivElement>(null);
  const scrollHeightRef = useRef<number>(0);
  const typingTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const handleScroll = (e: React.UIEvent<HTMLDivElement>) => {
    if (e.currentTarget.scrollTop === 0 && hasMore && !isLoadingMore) {
      scrollHeightRef.current = e.currentTarget.scrollHeight;
      loadMore();
    }
  };

  useEffect(() => {
    if (!isLoadingMore && scrollHeightRef.current > 0 && messagesContainerRef.current) {
      messagesContainerRef.current.scrollTop =
        messagesContainerRef.current.scrollHeight - scrollHeightRef.current;
      scrollHeightRef.current = 0;
    }
  }, [messages, isLoadingMore]);

  useEffect(() => {
    if (scrollHeightRef.current === 0) {
      bottomRef.current?.scrollIntoView({ behavior: "smooth" });
    }
  }, [messages, scrollKey]);

  const notifyTyping = () => {
    if (!typingTimeoutRef.current) {
      sendTyping();
      typingTimeoutRef.current = setTimeout(() => {
        typingTimeoutRef.current = null;
      }, 2000);
    }
  };

  useEffect(() => {
    return () => {
      if (typingTimeoutRef.current) {
        clearTimeout(typingTimeoutRef.current);
      }
    };
  }, []);

  return {
    messagesContainerRef,
    bottomRef,
    handleScroll,
    notifyTyping,
  };
}

export function renderMessageStatusIcon(status: MessageDTO["status"]) {
  if (status === "READ") return { symbol: "✓✓", className: "text-blue-500 font-bold" };
  if (status === "DELIVERED") return { symbol: "✓✓", className: "text-muted-foreground font-bold" };
  return { symbol: "✓", className: "text-muted-foreground font-bold" };
}

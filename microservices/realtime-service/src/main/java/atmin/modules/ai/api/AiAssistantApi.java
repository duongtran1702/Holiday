package atmin.modules.ai.api;

public interface AiAssistantApi {

    String AI_SENDER_ID = "ai-assistant";

    String generateChatReply(AiChatContextRequest request);
}

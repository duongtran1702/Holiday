package atmin.modules.chat.service;

public final class ChatActivityEvents {

    private ChatActivityEvents() {
    }

    public record CustomerMessageSent(String conversationId, String messageId) {
    }

    public record StaffReplied(String conversationId) {
    }
}

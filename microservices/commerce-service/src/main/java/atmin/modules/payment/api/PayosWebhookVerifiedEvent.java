package atmin.modules.payment.api;

public record PayosWebhookVerifiedEvent(
        Long orderCode,
        Long amount,
        String transactionReference
) {}

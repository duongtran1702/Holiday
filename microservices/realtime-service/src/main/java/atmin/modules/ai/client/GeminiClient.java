package atmin.modules.ai.client;

import atmin.modules.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
@Slf4j
public class GeminiClient {

    private static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    private static final String GEMINI_ENDPOINT_TEMPLATE =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final AiProperties aiProperties;

    public GeminiClient(ObjectMapper objectMapper, AiProperties aiProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(4_000);
        factory.setReadTimeout(12_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.objectMapper = objectMapper;
        this.aiProperties = aiProperties;
    }

    public boolean isConfigured() {
        return aiProperties.getGeminiApiKey() != null && !aiProperties.getGeminiApiKey().isBlank();
    }

    public Optional<String> generateText(String systemPrompt, String conversationPrompt, String imageUrl) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        try {
            List<Map<String, Object>> parts = new ArrayList<>();
            parts.add(Map.of("text", conversationPrompt));

            if (imageUrl != null && (imageUrl.startsWith("http://") || imageUrl.startsWith("https://"))) {
                fetchInlineImagePart(imageUrl).ifPresent(parts::add);
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
            body.put("contents", List.of(Map.of("role", "user", "parts", parts)));
            body.put("generationConfig", Map.of("temperature", 0.4, "maxOutputTokens", 450));

            String model = (aiProperties.getGeminiModel() == null || aiProperties.getGeminiModel().isBlank())
                    ? "gemini-2.5-flash"
                    : aiProperties.getGeminiModel().trim();
            String endpoint = GEMINI_ENDPOINT_TEMPLATE.formatted(model, aiProperties.getGeminiApiKey().trim());

            String rawJson = restClient.post()
                    .uri(endpoint)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            if (rawJson == null || rawJson.isBlank()) {
                return Optional.empty();
            }

            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (textNode.isMissingNode()) {
                return Optional.empty();
            }
            String reply = textNode.asString();
            return (reply != null && !reply.isBlank()) ? Optional.of(reply.trim()) : Optional.empty();
        } catch (Exception ex) {
            log.warn("[AI Module] Gemini API tạm gián đoạn ({}), chuyển sang trợ lý nội bộ.", ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<Map<String, Object>> fetchInlineImagePart(String url) {
        try {
            byte[] bytes = restClient.get().uri(url).retrieve().body(byte[].class);
            if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) {
                return Optional.empty();
            }
            String lower = url.toLowerCase(Locale.ROOT);
            String mimeType = lower.endsWith(".png") ? "image/png"
                    : lower.endsWith(".webp") ? "image/webp"
                    : "image/jpeg";
            return Optional.of(Map.of("inlineData", Map.of(
                    "mimeType", mimeType,
                    "data", Base64.getEncoder().encodeToString(bytes)
            )));
        } catch (Exception ex) {
            log.debug("[AI Module] Bỏ qua ảnh {} khi gửi Gemini vision: {}", url, ex.getMessage());
            return Optional.empty();
        }
    }
}

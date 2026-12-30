package atmin.modules.ai.client;

import atmin.modules.ai.config.AiProperties;
import atmin.modules.product.api.ProductDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;

@Component
@Slf4j
public class StoreCatalogClient {

    private final RestClient restClient;
    private final AiProperties aiProperties;
    private final String commerceUrl;
    private final String internalKey;

    private volatile List<ProductDto> cachedCatalog = List.of();
    private volatile long catalogFetchedAtMs = 0L;

    public StoreCatalogClient(
            AiProperties aiProperties,
            @Value("${app.services.commerce-url:http://localhost:8082}") String commerceUrl,
            @Value("${jwt.jwks-internal-key:holiday-internal-dev-key}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3_000);
        factory.setReadTimeout(6_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.aiProperties = aiProperties;
        this.commerceUrl = commerceUrl;
        this.internalKey = internalKey;
    }

    public List<ProductDto> fetchActiveCatalog() {
        long now = Instant.now().toEpochMilli();
        long ttlMs = Math.max(5L, aiProperties.getCatalogCacheTtlSeconds()) * 1000L;
        if (!cachedCatalog.isEmpty() && now - catalogFetchedAtMs < ttlMs) {
            return cachedCatalog;
        }
        try {
            List<ProductDto> products = restClient.get()
                    .uri(commerceUrl + "/api/v1/internal/products/all")
                    .header("X-Internal-Key", internalKey)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (products != null) {
                cachedCatalog = products;
                catalogFetchedAtMs = now;
                return products;
            }
        } catch (Exception ex) {
            log.debug("[AI Module] Không tải được catalog từ commerce-service: {}", ex.getMessage());
        }
        return cachedCatalog;
    }
}

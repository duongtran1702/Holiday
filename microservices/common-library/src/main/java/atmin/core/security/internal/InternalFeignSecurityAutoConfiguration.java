package atmin.core.security.internal;

import feign.RequestInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnClass(RequestInterceptor.class)
@EnableConfigurationProperties(InternalApiProperties.class)
public class InternalFeignSecurityAutoConfiguration {

    @Bean
    public RequestInterceptor internalApiKeyFeignInterceptor(InternalApiProperties properties) {
        return template -> {
            if (properties.getKey() != null && !properties.getKey().isBlank()) {
                template.header(InternalApiProperties.HEADER_NAME, properties.getKey());
            }
        };
    }
}

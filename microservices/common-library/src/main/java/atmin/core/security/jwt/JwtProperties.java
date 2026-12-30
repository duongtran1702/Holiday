package atmin.core.security.jwt;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Setter
@Getter
@Configuration
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {
    private String secretKey;
    private String publicKey;
    private String rsaPrivateKey;
    private String keyId = "holiday-rsa-1";
    private String jwksUri;
    private String jwksInternalKey = "holiday-internal-dev-key";
    private Long accessExpiration;
    private Long refreshExpiration;
}

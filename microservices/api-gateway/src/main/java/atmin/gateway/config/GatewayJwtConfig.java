package atmin.gateway.config;

import atmin.core.security.jwt.JwtProperties;
import atmin.core.security.jwt.JwtTokenVerifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class GatewayJwtConfig {

    @Bean
    public JwtTokenVerifier jwtTokenVerifier(JwtProperties jwtProperties) {
        return new JwtTokenVerifier(jwtProperties);
    }
}

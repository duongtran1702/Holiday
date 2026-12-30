package atmin.core.security.internal;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.internal")
public class InternalApiProperties {

    public static final String HEADER_NAME = "X-Internal-Key";

    private String key = "holiday-internal-dev-key";
    private boolean enforce = true;
}

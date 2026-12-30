package atmin.modules.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.ai")
@Getter
@Setter
public class AiProperties {

    private boolean enabled = true;
    private long replyDelaySeconds = 15L;
    private String geminiApiKey = "";
    private String geminiModel = "gemini-2.5-flash";
    private long catalogCacheTtlSeconds = 60L;
}

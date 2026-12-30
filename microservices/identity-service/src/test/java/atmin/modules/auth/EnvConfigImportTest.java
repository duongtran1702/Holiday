package atmin.modules.auth;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EnvConfigImportTest {

    @Test
    void shouldLoadGoogleClientIdAndMailPasswordFromDotEnvWhilePreservingEnvOverrides() {
        boolean hasEnvFile = Files.exists(Path.of(".env"))
                || Files.exists(Path.of("../.env"))
                || Files.exists(Path.of("microservices/.env"));
        Assumptions.assumeTrue(hasEnvFile, "Skipping when local .env file is absent");

        StandardEnvironment env = new StandardEnvironment();
        // Simulate IntelliJ Run Configuration / Docker env var overriding .env
        env.getPropertySources().addFirst(new MapPropertySource(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME + "-test",
                Map.of("KAFKA_BOOTSTRAP_SERVERS", "localhost:29092")
        ));

        ConfigDataEnvironmentPostProcessor.applyTo(env);

        String googleClientId = env.getProperty("google.client-id");
        String mailPassword = env.getProperty("spring.mail.password");
        String kafkaServers = env.getProperty("spring.kafka.bootstrap-servers");

        assertNotNull(googleClientId);
        assertFalse(googleClientId.isBlank(), "google.client-id should be loaded from .env");

        assertNotNull(mailPassword);
        assertFalse(mailPassword.isBlank(), "spring.mail.password should be loaded from .env");

        assertEquals("localhost:29092", kafkaServers, "Explicit env var should override .env value");
    }
}

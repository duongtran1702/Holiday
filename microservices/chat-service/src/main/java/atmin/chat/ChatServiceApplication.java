package atmin.chat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

@SpringBootApplication(scanBasePackages = {"atmin.chat", "atmin.modules.chat", "atmin.core.security", "atmin.shared.client.user"})
@EnableDiscoveryClient
@EnableMongoAuditing
@EnableFeignClients(basePackages = {"atmin.shared.client.user"})
public class ChatServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ChatServiceApplication.class, args);
    }
}

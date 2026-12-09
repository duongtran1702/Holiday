package atmin.chat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;

@SpringBootApplication(scanBasePackages = {"atmin.chat", "atmin.modules.chat", "atmin.core.security", "atmin.shared.client.user"})
@EnableDiscoveryClient
@EnableMongoAuditing
@EnableMongoRepositories(basePackages = "atmin.modules.chat.repository")
@EntityScan(basePackages = "atmin.modules.chat.entity")
@EnableFeignClients(basePackages = {"atmin.shared.client.user"})
public class ChatServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ChatServiceApplication.class, args);
    }
}

package atmin.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;

@SpringBootApplication(scanBasePackages = {"atmin.notification", "atmin.modules.notification", "atmin.shared.client.user"})
@EnableDiscoveryClient
@EnableMongoAuditing
@EnableMongoRepositories(basePackages = "atmin.modules.notification.repository")
@EntityScan(basePackages = "atmin.modules.notification.entity")
@EnableFeignClients(basePackages = {"atmin.shared.client.user"})
public class NotificationServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}

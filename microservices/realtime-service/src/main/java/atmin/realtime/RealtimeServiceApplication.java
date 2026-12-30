package atmin.realtime;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {
        "atmin.realtime",
        "atmin.modules.ai",
        "atmin.modules.notification",
        "atmin.modules.chat",
        "atmin.core.security",
        "atmin.shared.client.user"
})
@EnableMongoAuditing
@EnableScheduling
@EnableMongoRepositories(basePackages = {
        "atmin.modules.notification.repository",
        "atmin.modules.chat.repository"
})
@EntityScan(basePackages = {
        "atmin.modules.notification.entity",
        "atmin.modules.chat.entity"
})
@EnableFeignClients(basePackages = {"atmin.shared.client.user"})
public class RealtimeServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(RealtimeServiceApplication.class, args);
    }
}

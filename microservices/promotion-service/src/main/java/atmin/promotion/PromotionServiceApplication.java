package atmin.promotion;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@SpringBootApplication(scanBasePackages = {"atmin.promotion", "atmin.modules.promotion", "atmin.shared.client.user", "atmin.shared.client.notification"})
@EnableDiscoveryClient
@EnableJpaAuditing
@EnableFeignClients(basePackages = {"atmin.shared.client.user", "atmin.shared.client.notification"})
public class PromotionServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(PromotionServiceApplication.class, args);
    }
}

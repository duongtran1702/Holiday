package atmin.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"atmin.order", "atmin.modules.order", "atmin.modules.dashboard", "atmin.shared.client.user", "atmin.shared.client.notification"})
@EnableDiscoveryClient
@EnableJpaAuditing
@EnableJpaRepositories(basePackages = "atmin.modules.order.repository")
@EntityScan(basePackages = "atmin.modules.order.entity")
@EnableFeignClients(basePackages = {"atmin.order.client", "atmin.shared.client.user", "atmin.shared.client.notification"})
@EnableScheduling
public class OrderServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}

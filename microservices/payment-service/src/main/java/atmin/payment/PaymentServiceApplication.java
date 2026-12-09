package atmin.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"atmin.payment", "atmin.core.config", "atmin.modules.payment"})
@EnableDiscoveryClient
@EnableJpaAuditing
@EnableJpaRepositories(basePackages = "atmin.modules.payment.repository")
@EntityScan(basePackages = "atmin.modules.payment.entity")
@EnableFeignClients(basePackages = {"atmin.modules.payment.client"})
public class PaymentServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}

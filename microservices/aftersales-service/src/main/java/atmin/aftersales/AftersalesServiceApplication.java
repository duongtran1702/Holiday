package atmin.aftersales;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {
        "atmin.aftersales",
        "atmin.modules.returns",
        "atmin.shared.client.user",
        "atmin.shared.client.notification"
})
@EnableJpaAuditing
@EnableJpaRepositories(basePackages = {
        "atmin.aftersales.infrastructure",
        "atmin.modules.returns.repository"
})
@EntityScan(basePackages = {
        "atmin.aftersales.infrastructure",
        "atmin.modules.returns.entity"
})
@EnableFeignClients(basePackages = {
        "atmin.aftersales.client",
        "atmin.shared.client.user",
        "atmin.shared.client.notification"
})
@EnableScheduling
public class AftersalesServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(AftersalesServiceApplication.class, args);
    }
}

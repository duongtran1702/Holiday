package atmin.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication(scanBasePackages = {"atmin.identity", "atmin.core", "atmin.modules.auth", "atmin.modules.user"})
@EnableDiscoveryClient
@EnableJpaAuditing
@EnableAsync
@EnableJpaRepositories(basePackages = "atmin.modules.user.repository")
@EntityScan(basePackages = "atmin.modules.user.entity")
@EnableFeignClients(basePackages = {"atmin.identity.client"})
public class IdentityServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}

package atmin.commerce;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {
        "atmin.commerce",
        "atmin.core.config",
        "atmin.modules.product",
        "atmin.modules.order",
        "atmin.modules.dashboard",
        "atmin.modules.payment",
        "atmin.modules.promotion",
        "atmin.modules.media",
        "atmin.modules.wishlist",
        "atmin.shared.client.user",
        "atmin.shared.client.notification",
        "atmin.shared.client.aftersales"
})
@EnableJpaAuditing
@EnableMongoAuditing
@EnableJpaRepositories(basePackages = {
        "atmin.commerce.infrastructure",
        "atmin.modules.product.repository",
        "atmin.modules.order.repository",
        "atmin.modules.payment.repository",
        "atmin.modules.promotion.repository",
        "atmin.modules.wishlist.repository"
})
@EnableMongoRepositories(basePackages = "atmin.modules.product.catalog.repository")
@EntityScan(basePackages = {
        "atmin.commerce.infrastructure",
        "atmin.modules.product.entity",
        "atmin.modules.product.catalog.document",
        "atmin.modules.order.entity",
        "atmin.modules.payment.entity",
        "atmin.modules.promotion.entity",
        "atmin.modules.wishlist.entity"
})
@EnableFeignClients(basePackages = {
        "atmin.shared.client.user",
        "atmin.shared.client.notification",
        "atmin.shared.client.aftersales"
})
@EnableCaching
@EnableScheduling
@EnableAsync
public class CommerceServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(CommerceServiceApplication.class, args);
    }
}

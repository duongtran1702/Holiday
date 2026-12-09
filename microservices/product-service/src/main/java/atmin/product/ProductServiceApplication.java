package atmin.product;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;

@SpringBootApplication(scanBasePackages = {"atmin.product", "atmin.modules.product"})
@EnableDiscoveryClient
@EnableJpaAuditing
@EnableMongoAuditing
@EnableJpaRepositories(basePackages = "atmin.modules.product.repository")
@EnableMongoRepositories(basePackages = "atmin.modules.product.catalog.repository")
@EntityScan(basePackages = {"atmin.modules.product.entity", "atmin.modules.product.catalog.document"})
@EnableCaching
public class ProductServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProductServiceApplication.class, args);
    }
}

package atmin.modules.product.catalog.repository;

import atmin.modules.product.catalog.document.ProductCatalogDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProductCatalogRepository extends MongoRepository<ProductCatalogDocument, String> {
}

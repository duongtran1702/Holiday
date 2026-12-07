package atmin.modules.product.service;

import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.product.catalog.document.ProductCatalogDocument;
import atmin.modules.product.catalog.repository.ProductCatalogRepository;
import atmin.modules.product.catalog.sync.ProductCatalogChangedEvent;
import atmin.modules.product.dto.CreateProductDto;
import atmin.modules.product.dto.ProductDto;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductCatalogRepository productCatalogRepository;
    private final ProductMapper productMapper;
    private final MongoTemplate mongoTemplate;
    private final ApplicationEventPublisher eventPublisher;

    @Cacheable(value = "products:all")
    public List<ProductDto> getAllProducts() {
        return productCatalogRepository.findAll().stream()
                .map(productMapper::toDto)
                .toList();
    }

    public Page<ProductDto> getProducts(String search, String category, String sort, Pageable pageable) {
        List<Criteria> criteriaList = new ArrayList<>();
        criteriaList.add(Criteria.where("status").is("ACTIVE"));

        if (search != null && !search.trim().isEmpty()) {
            criteriaList.add(Criteria.where("name").regex(Pattern.quote(search.trim()), "i"));
        }
        if (category != null && !category.trim().isEmpty() && !"Tất cả".equalsIgnoreCase(category.trim())) {
            criteriaList.add(Criteria.where("category").is(category.trim()));
        }

        Criteria criteria = new Criteria().andOperator(criteriaList);
        Sort resolvedSort = resolveSort(sort);
        Pageable sortedPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), resolvedSort);

        Query query = Query.query(criteria).with(sortedPageable);
        List<ProductDto> items = mongoTemplate.find(query, ProductCatalogDocument.class).stream()
                .map(productMapper::toDto)
                .toList();

        return PageableExecutionUtils.getPage(
                items,
                sortedPageable,
                () -> mongoTemplate.count(Query.query(criteria), ProductCatalogDocument.class));
    }

    @Cacheable(value = "products:detail", key = "#id")
    public ProductDto getProductById(String id) {
        ProductCatalogDocument doc = productCatalogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        return productMapper.toDto(doc);
    }

    @Transactional
    public ProductDto createProduct(CreateProductDto dto) {
        Product product = new Product();
        productMapper.applyCreateDto(dto, product);
        Product savedProduct = productRepository.save(product);
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(savedProduct.getId()));
        return productMapper.toDto(savedProduct);
    }

    @Transactional
    public ProductDto updateProduct(String id, CreateProductDto dto) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        productMapper.applyCreateDto(dto, product);
        Product updatedProduct = productRepository.save(product);
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(updatedProduct.getId()));
        return productMapper.toDto(updatedProduct);
    }

    @Transactional
    public void deleteProduct(String id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        productRepository.delete(product);
        eventPublisher.publishEvent(ProductCatalogChangedEvent.deleted(id));
    }

    @Cacheable(value = "products:colors")
    public List<String> getAvailableColors() {
        return mongoTemplate.findDistinct(new Query(), "colors", ProductCatalogDocument.class, String.class);
    }

    private Sort resolveSort(String sort) {
        if (sort == null || sort.trim().isEmpty()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        return switch (sort) {
            case "Giá tăng" -> Sort.by(Sort.Direction.ASC, "price");
            case "Giá giảm" -> Sort.by(Sort.Direction.DESC, "price");
            case "Đánh giá" -> Sort.by(Sort.Direction.DESC, "rating");
            default -> Sort.by(Sort.Direction.DESC, "createdAt");
        };
    }
}

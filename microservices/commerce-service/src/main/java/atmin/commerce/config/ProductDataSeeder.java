package atmin.commerce.config;

import atmin.modules.product.catalog.sync.ProductCatalogSyncService;
import atmin.modules.product.entity.CatalogSizeChart;
import atmin.modules.product.entity.Product;
import atmin.modules.product.repository.CatalogSizeChartRepository;
import atmin.modules.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class ProductDataSeeder implements CommandLineRunner {

    private static final List<String> STANDARD_SIZES = List.of("S", "M", "L", "XL");

    private static final Map<String, int[]> STANDARD_SIZE_RANGES = Map.of(
            "XS", new int[]{78, 83, 60, 65, 84, 89, 150, 158, 42, 47},
            "S", new int[]{84, 88, 66, 70, 90, 94, 155, 163, 47, 53},
            "M", new int[]{89, 94, 71, 76, 95, 99, 162, 170, 53, 62},
            "L", new int[]{95, 100, 77, 82, 100, 104, 168, 176, 62, 70},
            "XL", new int[]{101, 107, 83, 89, 105, 110, 173, 182, 70, 80},
            "Freesize", new int[]{80, 104, 62, 84, 86, 108, 150, 175, 42, 68},
            "28", new int[]{84, 89, 71, 74, 88, 92, 162, 170, 52, 58},
            "29", new int[]{88, 93, 75, 78, 92, 96, 166, 174, 58, 64},
            "30", new int[]{92, 97, 79, 82, 96, 100, 170, 178, 64, 70},
            "31", new int[]{96, 101, 83, 86, 100, 104, 174, 182, 70, 76}
    );

    private final ProductRepository productRepository;
    private final CatalogSizeChartRepository sizeChartRepository;
    private final ProductCatalogSyncService productCatalogSyncService;

    @Override
    @Transactional
    public void run(String... args) {
        if (productRepository.count() == 0) {
            log.info("===> Khởi tạo 10 sản phẩm mẫu cho commerce-service...");

            List<Product> products = List.of(
                buildProduct("Áo Polo Atmin Classic", "Áo", 280000, 4.7, 128,
                    "https://images.unsplash.com/photo-1586790170083-2f9ceadc732d?w=600&h=700&fit=crop&auto=format",
                    "Bán chạy", buildSizeStock(15, 22, 18, 10)),
                buildProduct("Đầm Floral Summer", "Đầm/Váy", 490000, 4.9, 87,
                    "https://images.unsplash.com/photo-1515372039744-b8f02a3ae446?w=600&h=700&fit=crop&auto=format",
                    "Mới", buildSizeStock(12, 18, 14, 10)),
                buildProduct("Quần Jeans Slim Fit", "Quần", 420000, 4.5, 203,
                    "https://images.unsplash.com/photo-1542272604-787c3835535d?w=600&h=700&fit=crop&auto=format",
                    "Hot", buildSizeStock(10, 18, 20, 14)),
                buildProduct("Áo Sơ Mi Oxford Nam", "Áo", 350000, 4.8, 156,
                    "https://images.unsplash.com/photo-1596755094514-f87e34085b2c?w=600&h=700&fit=crop&auto=format",
                    "Phổ biến", buildSizeStock(14, 24, 25, 12)),
                buildProduct("Chân Váy Xếp Ly", "Đầm/Váy", 290000, 4.6, 92,
                    "https://images.unsplash.com/photo-1572804013309-59a88b7e92f1?w=600&h=700&fit=crop&auto=format",
                    "Thanh lịch", buildSizeStock(16, 20, 14, 10)),
                buildProduct("Áo Khoác Bomber Streetwear", "Áo Khoác", 650000, 4.7, 114,
                    "https://images.unsplash.com/photo-1591047139829-d91aecb6caea?w=600&h=700&fit=crop&auto=format",
                    "Best Seller", buildSizeStock(12, 20, 22, 14)),
                buildProduct("Áo Thun Cổ Tròn Basic", "Áo", 150000, 4.9, 310,
                    "https://images.unsplash.com/photo-1521572163474-6864f9cf17ab?w=600&h=700&fit=crop&auto=format",
                    "Ưa chuộng", buildSizeStock(30, 50, 45, 25)),
                buildProduct("Quần Âu Dáng Suông", "Quần", 380000, 4.5, 88,
                    "https://images.unsplash.com/photo-1594633312681-425c7b97ccd1?w=600&h=700&fit=crop&auto=format",
                    "Công sở", buildSizeStock(12, 20, 18, 12)),
                buildProduct("Đầm Dạ Hội Sang Trọng", "Đầm/Váy", 890000, 5.0, 45,
                    "https://images.unsplash.com/photo-1566174053879-31528523f8ae?w=600&h=700&fit=crop&auto=format",
                    "Premium", buildSizeStock(8, 12, 10, 6)),
                buildProduct("Áo Len Cardigan Nữ", "Áo Khoác", 450000, 4.8, 134,
                    "https://images.unsplash.com/photo-1620799140408-edc6dcb6d633?w=600&h=700&fit=crop&auto=format",
                    "Mùa đông", buildSizeStock(14, 22, 18, 12))
            );

            productRepository.saveAll(products);
            log.info("===> Đã nạp thành công 10 sản phẩm mẫu chuẩn size S-M-L-XL vào schema holiday_commerce!");
        } else {
            normalizeLegacyColorVariantsIfNeeded();
        }

        seedDefaultSizeChartsIfEmpty();
        productCatalogSyncService.backfillIfEmpty();
    }

    private void normalizeLegacyColorVariantsIfNeeded() {
        List<Product> products = productRepository.findAll();
        List<Product> updated = new ArrayList<>();
        for (Product product : products) {
            boolean changed = false;
            if (product.getMaterial() != null) {
                product.setMaterial(null);
                changed = true;
            }
            boolean hasLegacyColor = product.getVariants() != null && product.getVariants().stream()
                    .anyMatch(v -> v.getColor() != null && !v.getColor().isBlank());
            if (hasLegacyColor) {
                Map<String, Integer> normalizedStock = new LinkedHashMap<>();
                for (String std : STANDARD_SIZES) {
                    normalizedStock.put(std, 0);
                }
                product.getVariants().forEach(v -> {
                    String targetSize = mapLegacySizeToStandard(v.getSize());
                    int qty = v.getQuantity() != null ? v.getQuantity() : 0;
                    normalizedStock.merge(targetSize, qty, Integer::sum);
                });
                for (String std : STANDARD_SIZES) {
                    if (normalizedStock.getOrDefault(std, 0) <= 0) {
                        normalizedStock.put(std, 12);
                    }
                }
                product.syncVariantsFromStockMap(normalizedStock);
                changed = true;
            }
            if (changed) {
                updated.add(product);
            }
        }

        if (!updated.isEmpty()) {
            productRepository.saveAll(updated);
            productRepository.flush();
            syncMissingStandardSizeCharts(updated);
            log.info("===> Đã chuẩn hóa {} sản phẩm cũ (gộp size S-M-L-XL và bỏ chất liệu).", updated.size());
        }
        productCatalogSyncService.reconcileMongoWithMysql();
    }

    private String mapLegacySizeToStandard(String rawSize) {
        if (rawSize == null || rawSize.isBlank()) {
            return "M";
        }
        String upper = rawSize.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "XS", "28" -> "S";
            case "29", "FREESIZE", "FREE SIZE" -> "M";
            case "30" -> "L";
            case "31", "XXL" -> "XL";
            default -> STANDARD_SIZES.contains(upper) ? upper : rawSize.trim();
        };
    }

    private void syncMissingStandardSizeCharts(List<Product> products) {
        List<CatalogSizeChart> missing = new ArrayList<>();
        for (Product product : products) {
            Set<String> existingSizes = sizeChartRepository.findByProductIdOrderBySizeAsc(product.getId()).stream()
                    .map(CatalogSizeChart::getSize)
                    .collect(Collectors.toSet());
            for (String size : STANDARD_SIZES) {
                if (existingSizes.contains(size)) continue;
                int[] r = STANDARD_SIZE_RANGES.get(size);
                if (r == null) continue;
                missing.add(CatalogSizeChart.builder()
                        .productId(product.getId())
                        .size(size)
                        .chestMin(r[0]).chestMax(r[1])
                        .waistMin(r[2]).waistMax(r[3])
                        .hipMin(r[4]).hipMax(r[5])
                        .heightMin(r[6]).heightMax(r[7])
                        .weightMin(r[8]).weightMax(r[9])
                        .build());
            }
        }
        if (!missing.isEmpty()) {
            sizeChartRepository.saveAll(missing);
        }
    }

    private Map<String, Integer> buildSizeStock(int sQty, int mQty, int lQty, int xlQty) {
        Map<String, Integer> stock = new LinkedHashMap<>();
        stock.put("S", sQty);
        stock.put("M", mQty);
        stock.put("L", lQty);
        stock.put("XL", xlQty);
        return stock;
    }

    private void seedDefaultSizeChartsIfEmpty() {
        if (sizeChartRepository.count() > 0) {
            return;
        }
        List<CatalogSizeChart> charts = new ArrayList<>();
        for (Product product : productRepository.findAll()) {
            for (String size : product.extractSizes()) {
                int[] r = STANDARD_SIZE_RANGES.get(size);
                if (r == null) continue;
                charts.add(CatalogSizeChart.builder()
                        .productId(product.getId())
                        .size(size)
                        .chestMin(r[0]).chestMax(r[1])
                        .waistMin(r[2]).waistMax(r[3])
                        .hipMin(r[4]).hipMax(r[5])
                        .heightMin(r[6]).heightMax(r[7])
                        .weightMin(r[8]).weightMax(r[9])
                        .build());
            }
        }
        if (!charts.isEmpty()) {
            sizeChartRepository.saveAll(charts);
            log.info("===> Đã nạp {} dòng bảng size mặc định cho sản phẩm mẫu.", charts.size());
        }
    }

    private Product buildProduct(String name, String category, long price,
                                 double rating, int reviews, String image, String badge,
                                 Map<String, Integer> stockMap) {
        Product product = Product.builder()
                .name(name)
                .category(category)
                .price(BigDecimal.valueOf(price))
                .rating(rating)
                .reviews(reviews)
                .image(image)
                .badge(badge)
                .status("ACTIVE")
                .build();
        product.syncVariantsFromStockMap(stockMap);
        return product;
    }
}

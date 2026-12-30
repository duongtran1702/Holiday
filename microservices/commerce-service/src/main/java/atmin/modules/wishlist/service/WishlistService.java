package atmin.modules.wishlist.service;

import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.modules.wishlist.dto.WishlistAlertToggleRequest;
import atmin.modules.wishlist.dto.WishlistItemResponse;
import atmin.modules.wishlist.dto.WishlistUpsertRequest;
import atmin.modules.wishlist.entity.WishlistItem;
import atmin.modules.wishlist.repository.WishlistItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WishlistService {

    private final WishlistItemRepository wishlistItemRepository;
    private final ProductInternalApi productInternalApi;
    private final UserInternalApi userInternalApi;

    @Transactional(readOnly = true)
    public List<WishlistItemResponse> getMyWishlist(String username) {
        UserDto user = resolveUser(username);
        List<WishlistItem> items = wishlistItemRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        if (items.isEmpty()) {
            return List.of();
        }
        List<String> productIds = items.stream()
                .map(WishlistItem::getProductId)
                .distinct()
                .toList();
        Map<String, ProductDto> productMap = productInternalApi.getProductsByIds(productIds).stream()
                .collect(Collectors.toMap(ProductDto::getId, Function.identity(), (a, b) -> a));

        return items.stream()
                .map(item -> toResponse(item, productMap.get(item.getProductId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public long getMyWishlistCount(String username) {
        UserDto user = resolveUser(username);
        return wishlistItemRepository.countByUserId(user.getId());
    }

    @Transactional
    public WishlistItemResponse upsertItem(String username, WishlistUpsertRequest req) {
        UserDto user = resolveUser(username);
        ProductDto product = productInternalApi.getProductById(req.getProductId().trim());
        if (product == null || !"ACTIVE".equalsIgnoreCase(product.getStatus())) {
            throw new IllegalArgumentException("Sản phẩm không tồn tại hoặc đã ngừng kinh doanh");
        }

        String size = normalizeToken(req.getSize());
        String color = normalizeToken(req.getColor());
        int availableStock = resolveVariantStock(product, size, color);
        BigDecimal effectivePrice = product.resolveEffectivePrice();

        WishlistItem item = wishlistItemRepository
                .findByUserIdAndProductIdAndSizeAndColor(user.getId(), product.getId(), size, color)
                .orElse(null);

        if (item == null) {
            boolean notifyStock = req.getNotifyStock() != null ? req.getNotifyStock() : (availableStock <= 0);
            boolean notifyPrice = req.getNotifyPrice() != null ? req.getNotifyPrice() : true;
            item = WishlistItem.builder()
                    .userId(user.getId())
                    .productId(product.getId())
                    .size(size)
                    .color(color)
                    .notifyStock(notifyStock)
                    .notifyPrice(notifyPrice)
                    .priceAtSave(effectivePrice)
                    .build();
        } else {
            if (req.getNotifyStock() != null) {
                item.setNotifyStock(req.getNotifyStock());
            }
            if (req.getNotifyPrice() != null) {
                item.setNotifyPrice(req.getNotifyPrice());
            }
            if (item.getPriceAtSave() == null) {
                item.setPriceAtSave(effectivePrice);
            }
        }

        WishlistItem saved = wishlistItemRepository.save(item);
        return toResponse(saved, product);
    }

    @Transactional
    public WishlistItemResponse updateAlerts(String username, String id, WishlistAlertToggleRequest req) {
        UserDto user = resolveUser(username);
        WishlistItem item = findOwnedItem(id, user.getId());

        if (req.getNotifyStock() != null) {
            item.setNotifyStock(req.getNotifyStock());
        }
        if (req.getNotifyPrice() != null) {
            item.setNotifyPrice(req.getNotifyPrice());
        }
        WishlistItem saved = wishlistItemRepository.save(item);
        ProductDto product = safeFetchProduct(saved.getProductId());
        return toResponse(saved, product);
    }

    @Transactional
    public void removeItem(String username, String id) {
        UserDto user = resolveUser(username);
        WishlistItem item = findOwnedItem(id, user.getId());
        wishlistItemRepository.delete(item);
    }

    private WishlistItem findOwnedItem(String id, String userId) {
        WishlistItem item = wishlistItemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("WishlistItem", "id", id));
        if (!Objects.equals(item.getUserId(), userId)) {
            throw new AccessDeniedException("Bạn không có quyền thao tác mục yêu thích này");
        }
        return item;
    }

    private UserDto resolveUser(String username) {
        UserDto user = userInternalApi.getUserByEmail(username);
        if (user == null || user.getId() == null || user.getId().isBlank()) {
            throw new IllegalStateException("Không thể xác định tài khoản người dùng đang đăng nhập");
        }
        return user;
    }

    private ProductDto safeFetchProduct(String productId) {
        try {
            return productInternalApi.getProductById(productId);
        } catch (Exception ex) {
            return null;
        }
    }

    private WishlistItemResponse toResponse(WishlistItem item, ProductDto product) {
        if (product == null) {
            BigDecimal fallbackPrice = item.getPriceAtSave() != null ? item.getPriceAtSave() : BigDecimal.ZERO;
            return WishlistItemResponse.builder()
                    .id(item.getId())
                    .productId(item.getProductId())
                    .productName("Sản phẩm không còn kinh doanh")
                    .status("UNAVAILABLE")
                    .size(item.getSize())
                    .color(item.getColor())
                    .availableStock(0)
                    .inStock(false)
                    .originalPrice(fallbackPrice)
                    .currentPrice(fallbackPrice)
                    .discountPercent(0)
                    .priceAtSave(fallbackPrice)
                    .priceDropped(false)
                    .priceDropAmount(BigDecimal.ZERO)
                    .notifyStock(item.isNotifyStock())
                    .notifyPrice(item.isNotifyPrice())
                    .lastStockNotifiedAt(item.getLastStockNotifiedAt())
                    .createdAt(item.getCreatedAt())
                    .build();
        }

        int stock = resolveVariantStock(product, item.getSize(), item.getColor());
        BigDecimal currentPrice = product.resolveEffectivePrice();
        BigDecimal originalPrice = product.getPrice() != null ? product.getPrice() : currentPrice;
        int discountPercent = calculateDiscountPercent(originalPrice, product.getSalePrice());
        BigDecimal savedPrice = item.getPriceAtSave() != null ? item.getPriceAtSave() : currentPrice;
        boolean priceDropped = currentPrice.compareTo(savedPrice) < 0;
        BigDecimal dropAmount = priceDropped ? savedPrice.subtract(currentPrice) : BigDecimal.ZERO;

        return WishlistItemResponse.builder()
                .id(item.getId())
                .productId(product.getId())
                .productName(product.getName())
                .category(product.getCategory())
                .image(product.getImage())
                .status(product.getStatus())
                .size(item.getSize())
                .color(item.getColor())
                .availableStock(stock)
                .inStock(stock > 0)
                .originalPrice(originalPrice)
                .salePrice(product.getSalePrice())
                .currentPrice(currentPrice)
                .discountPercent(discountPercent)
                .priceAtSave(savedPrice)
                .priceDropped(priceDropped)
                .priceDropAmount(dropAmount)
                .notifyStock(item.isNotifyStock())
                .notifyPrice(item.isNotifyPrice())
                .lastStockNotifiedAt(item.getLastStockNotifiedAt())
                .createdAt(item.getCreatedAt())
                .availableSizes(product.getSizes())
                .availableColors(product.getColors())
                .stock(product.getStock())
                .build();
    }

    private int resolveVariantStock(ProductDto product, String size, String color) {
        Map<String, Integer> stock = product.getStock();
        if (stock == null || stock.isEmpty()) {
            return 0;
        }
        String compositeKey = color.isEmpty() ? size : size + "-" + color;
        Integer qty = stock.get(compositeKey);
        if (qty == null && !size.isEmpty()) {
            qty = stock.get(size);
        }
        return qty != null ? Math.max(qty, 0) : 0;
    }

    private int calculateDiscountPercent(BigDecimal price, BigDecimal salePrice) {
        if (price == null || salePrice == null
                || salePrice.compareTo(BigDecimal.ZERO) <= 0
                || salePrice.compareTo(price) >= 0) {
            return 0;
        }
        int pct = price.subtract(salePrice)
                .multiply(BigDecimal.valueOf(100))
                .divide(price, 0, RoundingMode.HALF_UP)
                .intValue();
        return Math.max(pct, 1);
    }

    private String normalizeToken(String raw) {
        return raw == null ? "" : raw.trim();
    }
}

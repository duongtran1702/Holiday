package atmin.modules.wishlist.service;

import atmin.common.event.CommerceEvents.ProductPriceDroppedEvent;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.modules.wishlist.entity.WishlistItem;
import atmin.modules.wishlist.repository.WishlistItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class WishlistNotificationService {

    private static final int MAX_BATCH_SIZE = 100;

    private final WishlistItemRepository wishlistItemRepository;
    private final UserInternalApi userInternalApi;
    private final NotificationInternalApi notificationInternalApi;
    private final WishlistEmailService wishlistEmailService;

    @Transactional
    public void handleVariantRestocked(VariantRestockedEvent event) {
        if (event == null || event.productId() == null) {
            return;
        }
        String size = safeTrim(event.size());
        String color = safeTrim(event.color());
        List<WishlistItem> waiters = wishlistItemRepository
                .findByProductIdAndSizeAndColorAndNotifyStockTrueOrderByCreatedAtAsc(event.productId(), size, color);
        if (waiters.isEmpty()) {
            return;
        }

        // Khi nhập về số lượng ít, ưu tiên báo theo thứ tự đăng ký trước (FIFO)
        int capacity = event.newQuantity() != null && event.newQuantity() > 0 ? event.newQuantity() : 1;
        List<WishlistItem> selected = waiters.size() > capacity ? waiters.subList(0, capacity) : waiters;

        LocalDateTime now = LocalDateTime.now();
        for (WishlistItem item : selected) {
            item.setNotifyStock(false);
            item.setLastStockNotifiedAt(now);
        }
        wishlistItemRepository.saveAll(selected);

        String productName = event.productName() != null ? event.productName() : "Sản phẩm yêu thích";
        String variantLabel = formatVariantLabel(size, color);
        String title = "Có hàng lại: " + productName;
        String message = productName + " (" + variantLabel + ") vừa có lại " + capacity + " sản phẩm. Bấm để mua ngay!";
        String actionUrl = buildProductActionUrl(event.productId(), size, color);

        dispatchAlerts(selected, "WISHLIST_RESTOCKED", event.productId(), title, message,
                productName, capacity + " sản phẩm", size, color, actionUrl, null);
    }

    @Transactional
    public void handleProductPriceDropped(ProductPriceDroppedEvent event) {
        if (event == null || event.productId() == null || event.newEffectivePrice() == null) {
            return;
        }
        BigDecimal newPrice = event.newEffectivePrice();
        List<WishlistItem> watchers = wishlistItemRepository.findByProductIdAndNotifyPriceTrue(event.productId());
        if (watchers.isEmpty()) {
            return;
        }

        List<WishlistItem> toNotify = watchers.stream()
                .filter(w -> w.getPriceAtSave() != null && newPrice.compareTo(w.getPriceAtSave()) < 0)
                .filter(w -> w.getLastNotifiedPrice() == null || newPrice.compareTo(w.getLastNotifiedPrice()) < 0)
                .toList();
        if (toNotify.isEmpty()) {
            return;
        }

        for (WishlistItem item : toNotify) {
            item.setLastNotifiedPrice(newPrice);
        }
        wishlistItemRepository.saveAll(toNotify);

        String productName = event.productName() != null ? event.productName() : "Sản phẩm yêu thích";
        String formattedPrice = formatVnd(newPrice);
        String discountText = event.discountPercent() != null && event.discountPercent() > 0
                ? String.valueOf(event.discountPercent())
                : null;
        String title = "Giảm giá: " + productName;
        String message = productName + " vừa giảm giá"
                + (discountText != null ? " -" + discountText + "%" : "")
                + ", chỉ còn " + formattedPrice + ".";

        Map<String, UserDto> usersById = fetchUsersBatch(toNotify);
        for (WishlistItem item : toNotify) {
            String actionUrl = buildProductActionUrl(event.productId(), item.getSize(), item.getColor());
            UserDto user = usersById.get(item.getUserId());
            notifySingleUser(item.getUserId(), user, "WISHLIST_PRICE_DROPPED", event.productId(),
                    title, message, productName, formattedPrice, item.getSize(), item.getColor(), actionUrl, discountText);
        }
    }

    private void dispatchAlerts(
            List<WishlistItem> items,
            String type,
            String productId,
            String title,
            String message,
            String productName,
            String priceText,
            String size,
            String color,
            String actionUrl,
            String discountPercent) {
        Map<String, UserDto> usersById = fetchUsersBatch(items);
        for (WishlistItem item : items) {
            UserDto user = usersById.get(item.getUserId());
            notifySingleUser(item.getUserId(), user, type, productId, title, message,
                    productName, priceText, size, color, actionUrl, discountPercent);
        }
    }

    private void notifySingleUser(
            String userId,
            UserDto user,
            String type,
            String productId,
            String title,
            String message,
            String productName,
            String priceText,
            String size,
            String color,
            String actionUrl,
            String discountPercent) {
        try {
            notificationInternalApi.createNotification(
                    type, "PRODUCT", productId, title, message, "INFO", "CUSTOMER", userId, actionUrl, null);
        } catch (Exception ex) {
            log.warn("[Wishlist Alert] Không thể đẩy SSE notification cho user {}: {}", userId, ex.getMessage());
        }
        if (user != null) {
            wishlistEmailService.sendWishlistAlertEmail(
                    user, type, productName, priceText, size, color, actionUrl, discountPercent);
        }
    }

    private Map<String, UserDto> fetchUsersBatch(List<WishlistItem> items) {
        List<String> userIds = items.stream()
                .map(WishlistItem::getUserId)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<String, UserDto> result = new HashMap<>();
        for (int i = 0; i < userIds.size(); i += MAX_BATCH_SIZE) {
            List<String> chunk = userIds.subList(i, Math.min(i + MAX_BATCH_SIZE, userIds.size()));
            List<UserDto> users = userInternalApi.getUsersByIds(chunk);
            if (users != null) {
                users.stream()
                        .filter(u -> u.getId() != null)
                        .forEach(u -> result.putIfAbsent(u.getId(), u));
            }
        }
        return result;
    }

    private String buildProductActionUrl(String productId, String size, String color) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/b2c")
                .queryParam("productId", productId);
        if (size != null && !size.isBlank()) {
            builder.queryParam("size", size);
        }
        if (color != null && !color.isBlank()) {
            builder.queryParam("color", color);
        }
        return builder.build().encode().toUriString();
    }

    private String formatVariantLabel(String size, String color) {
        if (!size.isEmpty() && !color.isEmpty()) {
            return "Size " + size + " · " + color;
        }
        return !size.isEmpty() ? "Size " + size : (!color.isEmpty() ? color : "Mặc định");
    }

    private String formatVnd(BigDecimal amount) {
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.of("vi", "VN"));
        return nf.format(amount) + "đ";
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}

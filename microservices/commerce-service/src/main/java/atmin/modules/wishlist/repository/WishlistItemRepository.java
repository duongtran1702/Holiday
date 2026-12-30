package atmin.modules.wishlist.repository;

import atmin.modules.wishlist.entity.WishlistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WishlistItemRepository extends JpaRepository<WishlistItem, String> {

    List<WishlistItem> findByUserIdOrderByCreatedAtDesc(String userId);

    Optional<WishlistItem> findByUserIdAndProductIdAndSizeAndColor(
            String userId, String productId, String size, String color);

    long countByUserId(String userId);

    List<WishlistItem> findByProductIdAndSizeAndColorAndNotifyStockTrueOrderByCreatedAtAsc(
            String productId, String size, String color);

    List<WishlistItem> findByProductIdAndNotifyPriceTrue(String productId);
}

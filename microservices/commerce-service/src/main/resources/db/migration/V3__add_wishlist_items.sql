-- Flyway V3: Danh sách yêu thích và theo dõi có hàng lại / giảm giá theo biến thể

CREATE TABLE wishlist_items (
    id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    product_id VARCHAR(36) NOT NULL,
    size VARCHAR(50) NOT NULL DEFAULT '',
    color VARCHAR(50) NOT NULL DEFAULT '',
    notify_stock BIT(1) NOT NULL DEFAULT b'0',
    notify_price BIT(1) NOT NULL DEFAULT b'1',
    price_at_save DECIMAL(19, 2) NOT NULL,
    last_notified_price DECIMAL(19, 2) NULL,
    last_stock_notified_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_wishlist_user_prod_variant UNIQUE (user_id, product_id, size, color),
    INDEX idx_wishlist_user_created (user_id, created_at),
    INDEX idx_wishlist_stock_watch (product_id, size, color, notify_stock, created_at),
    INDEX idx_wishlist_price_watch (product_id, notify_price)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

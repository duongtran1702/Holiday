-- Flyway V1: Khoi tao schema cho commerce-service (holiday_commerce)

CREATE TABLE catalog_products (
    id VARCHAR(36) NOT NULL,
    name VARCHAR(255),
    description TEXT,
    category VARCHAR(255),
    price DECIMAL(38, 2),
    material VARCHAR(255),
    rating DOUBLE,
    reviews INT,
    image VARCHAR(255),
    badge VARCHAR(255),
    status VARCHAR(255) DEFAULT 'ACTIVE',
    available_from DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    INDEX idx_products_status_category_created (status, category, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE catalog_variants (
    id VARCHAR(36) NOT NULL,
    product_id VARCHAR(36) NOT NULL,
    sku VARCHAR(100) NOT NULL,
    size VARCHAR(50) NOT NULL,
    color VARCHAR(50) NOT NULL,
    quantity INT NOT NULL DEFAULT 0,
    low_stock_threshold INT NOT NULL DEFAULT 5,
    PRIMARY KEY (id),
    CONSTRAINT uk_catalog_variants_sku UNIQUE (sku),
    CONSTRAINT uk_catalog_variant_prod_size_color UNIQUE (product_id, size, color),
    CONSTRAINT fk_catalog_variants_product FOREIGN KEY (product_id) REFERENCES catalog_products (id),
    CONSTRAINT chk_catalog_variant_qty CHECK (quantity >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE catalog_product_images (
    id VARCHAR(36) NOT NULL,
    product_id VARCHAR(36) NOT NULL,
    url VARCHAR(500) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    INDEX idx_catalog_images_product (product_id, sort_order),
    CONSTRAINT fk_catalog_images_product FOREIGN KEY (product_id) REFERENCES catalog_products (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE catalog_size_charts (
    id VARCHAR(36) NOT NULL,
    product_id VARCHAR(36) NOT NULL,
    size VARCHAR(20) NOT NULL,
    chest_min INT,
    chest_max INT,
    waist_min INT,
    waist_max INT,
    hip_min INT,
    hip_max INT,
    height_min INT,
    height_max INT,
    weight_min INT,
    weight_max INT,
    PRIMARY KEY (id),
    CONSTRAINT uk_size_chart_prod_size UNIQUE (product_id, size),
    CONSTRAINT fk_catalog_size_charts_product FOREIGN KEY (product_id) REFERENCES catalog_products (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE catalog_stock_movements (
    id VARCHAR(36) NOT NULL,
    variant_id VARCHAR(36) NOT NULL,
    delta INT NOT NULL,
    reason VARCHAR(50) NOT NULL,
    ref_type VARCHAR(50) NOT NULL,
    ref_id VARCHAR(100) NOT NULL,
    actor_id VARCHAR(36),
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_stock_movement_ref UNIQUE (reason, ref_type, ref_id, variant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE promotion_promotions (
    id VARCHAR(36) NOT NULL,
    code VARCHAR(50) NOT NULL,
    discount_percentage DOUBLE,
    discount_amount DECIMAL(38, 2),
    max_discount_amount DECIMAL(15, 0),
    min_order_value DECIMAL(38, 2) NOT NULL,
    type VARCHAR(20) NOT NULL,
    start_date DATETIME(6),
    expiry_date DATETIME(6),
    usage_limit INT,
    used_count INT NOT NULL DEFAULT 0,
    per_user_limit INT,
    target_type VARCHAR(30) NOT NULL,
    status VARCHAR(20) DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    CONSTRAINT uk_promotions_code UNIQUE (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE promotion_wallets (
    id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    promotion_id VARCHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    INDEX idx_uvw_user_id (user_id),
    INDEX idx_uvw_promotion_id (promotion_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE promotion_usages (
    id VARCHAR(36) NOT NULL,
    promotion_id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_promotion_usage UNIQUE (promotion_id, user_id, order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ordering_orders (
    id VARCHAR(36) NOT NULL,
    order_code BIGINT NOT NULL,
    idempotency_key VARCHAR(100),
    payment_url VARCHAR(500),
    user_id VARCHAR(255) NOT NULL,
    subtotal DECIMAL(15, 0),
    discount_amount DECIMAL(15, 0) DEFAULT 0,
    shipping_fee DECIMAL(15, 0) DEFAULT 0,
    total_amount DECIMAL(38, 2) NOT NULL,
    voucher_code VARCHAR(50),
    status ENUM('PENDING', 'PENDING_PAYMENT', 'CONFIRMED', 'PAID', 'SHIPPING', 'DELIVERED', 'COMPLETED', 'CANCELLED') NOT NULL,
    payment_status VARCHAR(20) NOT NULL DEFAULT 'UNPAID',
    payment_method ENUM('COD', 'PAYOS') NOT NULL,
    payment_expires_at DATETIME(6),
    shipping_address VARCHAR(255),
    phone_number VARCHAR(255),
    shipping_status ENUM('NOT_SHIPPED', 'SHIPPING', 'DELIVERED') NOT NULL,
    estimated_delivery_date DATE,
    delivered_at DATETIME(6),
    email_status ENUM('PENDING', 'SENT', 'FAILED'),
    email_retry_count INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    CONSTRAINT uk_orders_order_code UNIQUE (order_code),
    CONSTRAINT uk_orders_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT uk_ordering_user_idempotency UNIQUE (user_id, idempotency_key),
    INDEX idx_orders_user_created (user_id, created_at),
    INDEX idx_orders_status_created (status, created_at),
    INDEX idx_orders_email_status (email_status),
    INDEX idx_ordering_status_expires (status, payment_expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ordering_order_items (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    product_id VARCHAR(255) NOT NULL,
    variant_id VARCHAR(36),
    sku VARCHAR(100),
    product_name VARCHAR(255),
    image_url VARCHAR(255),
    quantity INT NOT NULL,
    unit_price DECIMAL(38, 2) NOT NULL,
    color VARCHAR(255),
    size VARCHAR(255),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    INDEX idx_order_items_order_id (order_id),
    INDEX idx_order_items_product_id (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ordering_order_events (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    from_status VARCHAR(30),
    to_status VARCHAR(30) NOT NULL,
    actor VARCHAR(36),
    reason VARCHAR(500),
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_order_events_order (order_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_invoices (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(255) NOT NULL,
    invoice_number VARCHAR(255) NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    total_amount DECIMAL(38, 2) NOT NULL,
    payment_status VARCHAR(255),
    transaction_reference VARCHAR(255),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    CONSTRAINT uk_invoices_order_id UNIQUE (order_id),
    CONSTRAINT uk_invoices_invoice_number UNIQUE (invoice_number),
    INDEX idx_invoices_issued_date (issued_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_refunds (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    return_request_id VARCHAR(36),
    amount DECIMAL(15, 0) NOT NULL,
    reason VARCHAR(255),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    processed_by VARCHAR(36),
    processed_at DATETIME(6),
    bank_reference VARCHAR(100),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_refund_return UNIQUE (return_request_id),
    INDEX idx_payment_refunds_order (order_id),
    INDEX idx_payment_refunds_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_anomalies (
    id VARCHAR(36) NOT NULL,
    order_code BIGINT NOT NULL,
    expected_amount DECIMAL(15, 0) NOT NULL,
    received_amount DECIMAL(15, 0) NOT NULL,
    type VARCHAR(50) NOT NULL,
    resolved BIT(1) NOT NULL DEFAULT b'0',
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_payment_anomalies_resolved (resolved, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE outbox_events (
    event_id VARCHAR(36) NOT NULL,
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    topic VARCHAR(100) NOT NULL,
    payload LONGTEXT NOT NULL,
    status ENUM('PENDING', 'PUBLISHED', 'FAILED') NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    error_message VARCHAR(500),
    created_at DATETIME(6) NOT NULL,
    published_at DATETIME(6),
    PRIMARY KEY (event_id),
    INDEX idx_outbox_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE processed_events (
    event_id VARCHAR(150) NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

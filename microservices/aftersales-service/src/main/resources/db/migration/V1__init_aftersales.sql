-- Flyway V1: Khoi tao schema cho aftersales-service (holiday_aftersales)

CREATE TABLE returns_requests (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    order_code BIGINT NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    status ENUM('REQUESTED', 'APPROVED', 'REJECTED', 'RECEIVED', 'REFUNDED') NOT NULL,
    resolution VARCHAR(20),
    reason_code ENUM('SIZE_TOO_SMALL', 'SIZE_TOO_LARGE', 'DEFECTIVE', 'WRONG_ITEM', 'NOT_AS_DESCRIBED', 'OTHER') NOT NULL,
    note VARCHAR(500),
    refund_amount DECIMAL(15, 0),
    refund_bank_info VARCHAR(500),
    rejection_reason VARCHAR(500),
    handled_by VARCHAR(36),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (id),
    INDEX idx_ret_user (user_id),
    INDEX idx_ret_order (order_id),
    INDEX idx_ret_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE returns_photos (
    return_request_id VARCHAR(36) NOT NULL,
    photo_url VARCHAR(500),
    CONSTRAINT fk_returns_photos_request FOREIGN KEY (return_request_id) REFERENCES returns_requests (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE returns_items (
    id VARCHAR(36) NOT NULL,
    return_request_id VARCHAR(36) NOT NULL,
    order_item_id VARCHAR(36) NOT NULL,
    product_id VARCHAR(36) NOT NULL,
    variant_id VARCHAR(36),
    product_name VARCHAR(255) NOT NULL,
    image_url VARCHAR(500),
    size VARCHAR(20),
    color VARCHAR(50),
    unit_price DECIMAL(15, 0) NOT NULL,
    discount_share DECIMAL(15, 0) DEFAULT 0,
    quantity INT NOT NULL,
    item_condition ENUM('RESELLABLE', 'NOT_RESELLABLE'),
    PRIMARY KEY (id),
    INDEX idx_ret_item_req (return_request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE returns_item_quotas (
    order_item_id VARCHAR(36) NOT NULL,
    purchased_quantity INT NOT NULL,
    returned_quantity INT NOT NULL DEFAULT 0,
    PRIMARY KEY (order_item_id),
    CONSTRAINT chk_returns_quota CHECK (returned_quantity <= purchased_quantity)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE sizing_body_profiles (
    user_id VARCHAR(36) NOT NULL,
    height_cm INT NOT NULL,
    weight_kg INT NOT NULL,
    chest_cm INT,
    waist_cm INT,
    hip_cm INT,
    fit_preference VARCHAR(20) DEFAULT 'REGULAR',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6),
    created_by VARCHAR(36),
    updated_by VARCHAR(36),
    PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE outbox_events (
    event_id VARCHAR(36) NOT NULL,
    topic VARCHAR(100) NOT NULL,
    aggregate_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT DEFAULT 0,
    created_at DATETIME(6),
    published_at DATETIME(6),
    PRIMARY KEY (event_id),
    INDEX idx_aftersales_outbox_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE processed_events (
    event_id VARCHAR(150) NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

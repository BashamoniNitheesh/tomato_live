CREATE TABLE users (
    id VARCHAR(36) NOT NULL,
    email VARCHAR(150) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email),
    INDEX idx_users_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE customers (
    id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(30) NULL,
    default_address VARCHAR(500) NULL,
    default_lat DOUBLE NULL,
    default_lng DOUBLE NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_customers_user (user_id),
    CONSTRAINT fk_customers_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE restaurants (
    id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    name VARCHAR(150) NOT NULL,
    phone VARCHAR(30) NULL,
    address VARCHAR(500) NOT NULL,
    lat DOUBLE NOT NULL,
    lng DOUBLE NOT NULL,
    cuisine VARCHAR(100) NULL,
    menu_json TEXT NULL,
    is_open BIT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_restaurants_user (user_id),
    INDEX idx_restaurants_open (is_open),
    CONSTRAINT fk_restaurants_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE riders (
    id VARCHAR(36) NOT NULL,
    user_id VARCHAR(36) NOT NULL,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(30) NULL,
    status VARCHAR(20) NOT NULL,
    max_capacity INT NOT NULL,
    active_order_count INT NOT NULL DEFAULT 0,
    last_seen_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_riders_user (user_id),
    INDEX idx_riders_status_capacity (status, active_order_count, max_capacity),
    INDEX idx_riders_last_seen (status, last_seen_at),
    CONSTRAINT chk_rider_capacity CHECK (active_order_count >= 0 AND active_order_count <= max_capacity AND max_capacity >= 1),
    CONSTRAINT fk_riders_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE orders (
    id VARCHAR(36) NOT NULL,
    customer_id VARCHAR(36) NOT NULL,
    restaurant_id VARCHAR(36) NOT NULL,
    rider_id VARCHAR(36) NULL,
    status VARCHAR(20) NOT NULL,
    payment_status VARCHAR(20) NOT NULL,
    total DECIMAL(12, 2) NOT NULL,
    delivery_address VARCHAR(500) NOT NULL,
    delivery_lat DOUBLE NOT NULL,
    delivery_lng DOUBLE NOT NULL,
    placed_at DATETIME(6) NOT NULL,
    accepted_at DATETIME(6) NULL,
    ready_at DATETIME(6) NULL,
    assigned_at DATETIME(6) NULL,
    picked_up_at DATETIME(6) NULL,
    delivered_at DATETIME(6) NULL,
    cancelled_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_orders_customer_created (customer_id, created_at),
    INDEX idx_orders_restaurant_status (restaurant_id, status),
    INDEX idx_orders_rider_status (rider_id, status),
    INDEX idx_orders_status_created (status, created_at),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_orders_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT fk_orders_rider FOREIGN KEY (rider_id) REFERENCES riders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE order_items (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    item_name VARCHAR(150) NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    line_total DECIMAL(12, 2) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_order_items_order (order_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE idempotency_keys (
    id VARCHAR(36) NOT NULL,
    customer_id VARCHAR(36) NOT NULL,
    idempotency_key VARCHAR(150) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_idem_customer_key (customer_id, idempotency_key),
    INDEX idx_idem_order (order_id),
    CONSTRAINT fk_idem_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT fk_idem_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payments (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    provider_event_id VARCHAR(120) NULL,
    paid_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payments_order (order_id),
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payment_webhook_events (
    id VARCHAR(36) NOT NULL,
    event_id VARCHAR(150) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    signature_timestamp BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_webhook_event_id (event_id),
    INDEX idx_webhook_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE rider_offers (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    rider_id VARCHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL,
    active_order_key VARCHAR(36) NULL,
    expires_at DATETIME(6) NOT NULL,
    responded_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_offer_active_order (active_order_key),
    INDEX idx_offer_rider_status (rider_id, status, expires_at),
    INDEX idx_offer_status_expires (status, expires_at),
    INDEX idx_offer_order_rider (order_id, rider_id),
    CONSTRAINT fk_offer_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_offer_rider FOREIGN KEY (rider_id) REFERENCES riders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE rider_assignments (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    rider_id VARCHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL,
    active_order_key VARCHAR(36) NULL,
    assigned_at DATETIME(6) NOT NULL,
    completed_at DATETIME(6) NULL,
    cancelled_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_assignment_active_order (active_order_key),
    INDEX idx_assignment_rider_status (rider_id, status),
    CONSTRAINT fk_assignment_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_assignment_rider FOREIGN KEY (rider_id) REFERENCES riders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE order_status_history (
    id VARCHAR(36) NOT NULL,
    order_id VARCHAR(36) NOT NULL,
    from_status VARCHAR(20) NULL,
    to_status VARCHAR(20) NOT NULL,
    changed_by VARCHAR(100) NOT NULL,
    reason VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_history_order_created (order_id, created_at),
    CONSTRAINT fk_history_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

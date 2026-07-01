-- ============================================================================
-- E-Mart Online — Production Database Schema
-- Target: MySQL 8.0+ (InnoDB)
-- ============================================================================
-- Performance Design Decisions:
--   1. InnoDB engine throughout for row-level locking under high concurrency
--   2. utf8mb4 charset for full Unicode support (emoji in product reviews, etc.)
--   3. Composite indexes aligned to actual query patterns (WHERE + ORDER BY)
--   4. Optimistic locking via `version` columns on write-contention tables
--   5. Inventory separated from Products to reduce lock contention scope
--   6. ENUM types for bounded status values (avoids JOIN to lookup tables)
--   7. Timestamps with DEFAULT CURRENT_TIMESTAMP for audit trail
--   8. Foreign keys with appropriate CASCADE/RESTRICT behaviors
-- ============================================================================

CREATE DATABASE IF NOT EXISTS EMart_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE EMart_db;

-- ============================================================================
-- 1. CUSTOMERS
-- Purpose: Customer account management with authentication support.
-- Index Strategy: Unique email for login lookups; composite on status+created
--   for admin filtering active customers by registration date.
-- ============================================================================
CREATE TABLE customers (
    customer_id   BIGINT          AUTO_INCREMENT PRIMARY KEY,
    email         VARCHAR(255)    NOT NULL,
    password_hash VARCHAR(255)    NOT NULL,
    first_name    VARCHAR(100)    NOT NULL,
    last_name     VARCHAR(100)    NOT NULL,
    phone         VARCHAR(20)     DEFAULT NULL,
    address       TEXT            DEFAULT NULL,
    status        ENUM('ACTIVE', 'SUSPENDED', 'DEACTIVATED') NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    version       INT             NOT NULL DEFAULT 0,

    CONSTRAINT uq_customer_email UNIQUE (email),
    INDEX idx_customer_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 2. CATEGORIES
-- Purpose: Hierarchical product categorization (self-referencing for subcategories).
-- Index Strategy: parent_id indexed for tree traversal queries;
--   name indexed for category search/autocomplete.
-- ============================================================================
CREATE TABLE categories (
    category_id   BIGINT          AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(150)    NOT NULL,
    description   TEXT            DEFAULT NULL,
    parent_id     BIGINT          DEFAULT NULL,
    display_order INT             NOT NULL DEFAULT 0,
    is_active     BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_category_parent
        FOREIGN KEY (parent_id) REFERENCES categories(category_id)
        ON DELETE SET NULL ON UPDATE CASCADE,

    INDEX idx_category_parent (parent_id),
    INDEX idx_category_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 3. PRODUCTS
-- Purpose: Full product catalog with category relationship.
-- Index Strategy:
--   - FULLTEXT on name+description for search queries (ProductSearchService)
--   - Composite idx on (category_id, status) for filtered category browsing
--   - idx on sku for unique product lookups from external systems
-- Critical: price stored as DECIMAL(12,2) for financial precision (never FLOAT)
-- ============================================================================
CREATE TABLE products (
    product_id    BIGINT          AUTO_INCREMENT PRIMARY KEY,
    sku           VARCHAR(50)     NOT NULL,
    name          VARCHAR(255)    NOT NULL,
    description   TEXT            DEFAULT NULL,
    price         DECIMAL(12, 2)  NOT NULL CHECK (price >= 0),
    image_url     VARCHAR(500)    DEFAULT NULL,
    category_id   BIGINT          DEFAULT NULL,
    status        ENUM('ACTIVE', 'DISCONTINUED', 'OUT_OF_STOCK') NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    version       INT             NOT NULL DEFAULT 0,

    CONSTRAINT uq_product_sku UNIQUE (sku),
    CONSTRAINT fk_product_category
        FOREIGN KEY (category_id) REFERENCES categories(category_id)
        ON DELETE SET NULL ON UPDATE CASCADE,

    INDEX idx_product_category_status (category_id, status),
    INDEX idx_product_status (status),
    FULLTEXT INDEX ft_product_search (name, description)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 4. INVENTORY
-- Purpose: Separated from Products to isolate write contention.
--   Under 10,000+ concurrent users, inventory updates are the hottest write path.
--   Separating inventory into its own table means product reads (catalog browsing)
--   do not contend with inventory writes (purchase decrements).
-- Index Strategy: product_id is the primary lookup; version for optimistic locking.
-- ============================================================================
CREATE TABLE inventory (
    inventory_id  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    item_id       BIGINT          NOT NULL,
    item_name     VARCHAR(255)    NOT NULL,
    quantity      INT             NOT NULL DEFAULT 0 CHECK (quantity >= 0),
    price         DECIMAL(12, 2)  NOT NULL DEFAULT 0.00,
    reserved      INT             NOT NULL DEFAULT 0 CHECK (reserved >= 0),
    reorder_level INT             NOT NULL DEFAULT 10,
    warehouse     VARCHAR(100)    DEFAULT 'PRIMARY',
    last_restock  TIMESTAMP       NULL DEFAULT NULL,
    updated_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    version       INT             NOT NULL DEFAULT 0,

    CONSTRAINT uq_inventory_product UNIQUE (item_id),
    INDEX idx_inventory_low_stock (quantity, reorder_level),
    INDEX idx_inventory_warehouse (warehouse)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 5. ORDERS
-- Purpose: Order header with customer relationship and lifecycle status tracking.
-- Index Strategy:
--   - Composite on (customer_id, created_at) for "my orders" sorted by date
--   - idx on status for admin dashboard filtered views
--   - idx on created_at for time-range reporting queries
-- ============================================================================
CREATE TABLE orders (
    order_id        BIGINT          AUTO_INCREMENT PRIMARY KEY,
    customer_id     BIGINT          DEFAULT NULL,
    customer_email  VARCHAR(255)    NOT NULL,
    total_amount    DECIMAL(12, 2)  NOT NULL DEFAULT 0.00,
    status          ENUM('PENDING', 'PROCESSING', 'PROCESSED', 'COMPLETED', 'CANCELLED', 'REFUNDED')
                                    NOT NULL DEFAULT 'PENDING',
    payment_method  VARCHAR(50)     DEFAULT NULL,
    shipping_address TEXT           DEFAULT NULL,
    notes           TEXT            DEFAULT NULL,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    version         INT             NOT NULL DEFAULT 0,

    CONSTRAINT fk_order_customer
        FOREIGN KEY (customer_id) REFERENCES customers(customer_id)
        ON DELETE SET NULL ON UPDATE CASCADE,

    INDEX idx_order_customer_date (customer_id, created_at DESC),
    INDEX idx_order_status (status),
    INDEX idx_order_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 6. ORDER ITEMS
-- Purpose: Line items within an order. Stores snapshot of price at purchase time
--   to preserve historical accuracy even if product price changes later.
-- Index Strategy: Composite on (order_id, product_id) covers the JOIN pattern
--   used in order detail views.
-- ============================================================================
CREATE TABLE order_items (
    order_item_id   BIGINT          AUTO_INCREMENT PRIMARY KEY,
    order_id        BIGINT          NOT NULL,
    product_id      BIGINT          DEFAULT NULL,
    product_name    VARCHAR(255)    NOT NULL,
    quantity        INT             NOT NULL CHECK (quantity > 0),
    unit_price      DECIMAL(12, 2)  NOT NULL,
    subtotal        DECIMAL(12, 2)  GENERATED ALWAYS AS (quantity * unit_price) STORED,

    CONSTRAINT fk_order_item_order
        FOREIGN KEY (order_id) REFERENCES orders(order_id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_order_item_product
        FOREIGN KEY (product_id) REFERENCES products(product_id)
        ON DELETE SET NULL ON UPDATE CASCADE,

    INDEX idx_order_item_order (order_id),
    INDEX idx_order_item_product (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 7. SHOPPING CART / CART ITEMS
-- Purpose: Server-side persistent cart for session recovery. If a Stateful EJB
--   is passivated or a user session expires, the cart state survives in the DB.
-- Index Strategy: customer_id for quick cart retrieval on login.
-- ============================================================================
CREATE TABLE shopping_cart (
    cart_id       BIGINT          AUTO_INCREMENT PRIMARY KEY,
    customer_id   BIGINT          NOT NULL,
    created_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_cart_customer
        FOREIGN KEY (customer_id) REFERENCES customers(customer_id)
        ON DELETE CASCADE ON UPDATE CASCADE,

    CONSTRAINT uq_cart_customer UNIQUE (customer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE cart_items (
    cart_item_id  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    cart_id       BIGINT          NOT NULL,
    product_id    BIGINT          NOT NULL,
    quantity      INT             NOT NULL DEFAULT 1 CHECK (quantity > 0),
    added_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_cart_item_cart
        FOREIGN KEY (cart_id) REFERENCES shopping_cart(cart_id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_cart_item_product
        FOREIGN KEY (product_id) REFERENCES products(product_id)
        ON DELETE CASCADE ON UPDATE CASCADE,

    CONSTRAINT uq_cart_product UNIQUE (cart_id, product_id),
    INDEX idx_cart_item_cart (cart_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- 8. AUDIT LOG
-- Purpose: Immutable audit trail for compliance and debugging.
--   INSERT-only table (no UPDATEs or DELETEs in application code).
-- Index Strategy:
--   - Composite on (entity_type, entity_id) for entity-specific audit queries
--   - idx on performed_at for time-range audit reports
--   - idx on performed_by for user activity tracking
-- ============================================================================
CREATE TABLE audit_log (
    audit_id      BIGINT          AUTO_INCREMENT PRIMARY KEY,
    entity_type   VARCHAR(50)     NOT NULL,
    entity_id     BIGINT          NOT NULL,
    action        ENUM('CREATE', 'UPDATE', 'DELETE', 'STATUS_CHANGE') NOT NULL,
    old_value     JSON            DEFAULT NULL,
    new_value     JSON            DEFAULT NULL,
    performed_by  VARCHAR(255)    DEFAULT 'SYSTEM',
    performed_at  TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    INDEX idx_audit_entity (entity_type, entity_id),
    INDEX idx_audit_time (performed_at),
    INDEX idx_audit_user (performed_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- ============================================================================
-- Performance Verification Queries
-- Run these after schema creation to confirm index effectiveness:
--
--   SHOW INDEX FROM products;
--   SHOW INDEX FROM inventory;
--   SHOW INDEX FROM orders;
--   EXPLAIN SELECT * FROM products WHERE category_id = 1 AND status = 'ACTIVE';
--   EXPLAIN SELECT * FROM orders WHERE customer_id = 1 ORDER BY created_at DESC;
-- ============================================================================

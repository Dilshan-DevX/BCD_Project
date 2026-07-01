CREATE DATABASE IF NOT EXISTS EMart_db;
USE EMart_db;


CREATE TABLE IF NOT EXISTS inventory (
    item_id INT AUTO_INCREMENT PRIMARY KEY,
    product_name VARCHAR(255) NOT NULL,
    quantity INT NOT NULL CHECK (quantity >= 0),
    price DECIMAL(10, 2) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    INDEX idx_inventory_lookup (item_id, version) 
) ENGINE=InnoDB;


CREATE TABLE IF NOT EXISTS orders (
    order_id INT AUTO_INCREMENT PRIMARY KEY,
    customer_email VARCHAR(255) NOT NULL,
    order_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    total_amount DECIMAL(12, 2) NOT NULL,
    status VARCHAR(50) NOT NULL,
    payment_method VARCHAR(50) NOT NULL,
    INDEX idx_customer_email (customer_email)
) ENGINE=InnoDB;


CREATE TABLE IF NOT EXISTS order_items (
    order_item_id INT AUTO_INCREMENT PRIMARY KEY,
    order_id INT NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    unit_price DECIMAL(10, 2) NOT NULL,
    FOREIGN KEY (order_id) REFERENCES orders(order_id) ON DELETE CASCADE,
    INDEX idx_order_id (order_id)
) ENGINE=InnoDB;


CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    entity_name VARCHAR(100) NOT NULL,
    entity_id BIGINT,
    action VARCHAR(50) NOT NULL,
    user_id VARCHAR(100) NOT NULL,
    timestamp DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    details TEXT
) ENGINE=InnoDB;


INSERT INTO inventory (product_name, quantity, price, version) VALUES 
('Enterprise Java Architecture Book', 1000, 45.00, 1),
('MacBook Pro M3 Max', 50, 3500.00, 1),
('Logitech MX Master 3S', 500, 99.99, 1),
('Dell UltraSharp 27 Monitor', 150, 450.00, 1)
ON DUPLICATE KEY UPDATE quantity = quantity;

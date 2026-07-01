
-- Categories
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (1, 'Laptops', 'High-performance laptops and notebooks', NULL, 1);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (2, 'Smartphones', 'Latest smartphones and mobile devices', NULL, 2);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (3, 'Audio', 'Headphones, speakers, and audio equipment', NULL, 3);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (4, 'Accessories', 'Computer and mobile accessories', NULL, 4);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (5, 'Gaming Laptops', 'Laptops optimized for gaming workloads', 1, 1);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (6, 'Ultrabooks', 'Thin and light productivity notebooks', 1, 2);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (7, 'Wireless Audio', 'Bluetooth headphones and wireless speakers', 3, 1);
INSERT INTO categories (category_id, name, description, parent_id, display_order) VALUES (8, 'Wired Audio', 'Professional studio headphones and wired earbuds', 3, 2);

-- Products
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (1, 'LPT-ASUS-ROG-01', 'Asus ROG Strix G16', 'Intel Core i9-14900HX, RTX 4070, 16GB DDR5, 1TB NVMe SSD, 16-inch QHD 240Hz', 189999.00, 5, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (2, 'LPT-ASUS-ZEN-01', 'Asus ZenBook 14 OLED', 'Intel Core Ultra 7, 16GB LPDDR5X, 512GB SSD, 14-inch 3K OLED, Thunderbolt 4', 129999.00, 6, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (3, 'LPT-LENOVO-LP5-01', 'Lenovo Legion Pro 5', 'AMD Ryzen 9 7945HX, RTX 4060, 32GB DDR5, 1TB SSD, 16-inch WQXGA 165Hz', 174999.00, 5, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (4, 'PHN-SAM-S24U-01', 'Samsung Galaxy S24 Ultra', '6.8-inch Dynamic AMOLED, Snapdragon 8 Gen 3, 200MP Camera, 5000mAh, S Pen', 134999.00, 2, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (5, 'PHN-IPH-15PM-01', 'Apple iPhone 15 Pro Max', '6.7-inch Super Retina XDR, A17 Pro chip, 48MP Camera System, Titanium Design', 159999.00, 2, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (6, 'AUD-SONY-WH1K-01', 'Sony WH-1000XM5', 'Industry-leading noise cancellation, 30hr battery, Hi-Res Audio, Multipoint', 29999.00, 7, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (7, 'AUD-APPLE-APM-01', 'Apple AirPods Max', 'Computational audio, Active Noise Cancellation, spatial audio, 20hr battery', 59999.00, 7, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (8, 'ACC-LOG-MX3S-01', 'Logitech MX Master 3S', 'Wireless ergonomic mouse, 8K DPI, MagSpeed scroll, USB-C, multi-device', 9999.00, 4, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (9, 'LPT-HP-SPX-01', 'HP Spectre x360 16', 'Intel Core Ultra 9, 32GB RAM, 2TB SSD, 16-inch 4K OLED Touch, 2-in-1 Convertible', 199999.00, 6, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO products (product_id, sku, name, description, price, category_id, status, created_at, updated_at, version) VALUES (10, 'AUD-SENN-HD660-01', 'Sennheiser HD 660S2', 'Open-back reference headphones, 300 Ohm, hand-selected transducers, detachable cable', 49999.00, 8, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

-- Inventory
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (1, 'Asus ROG Strix G16', 50, 189999.00, 0, 10, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (2, 'Asus ZenBook 14 OLED', 75, 129999.00, 0, 15, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (3, 'Lenovo Legion Pro 5', 40, 174999.00, 0, 8, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (4, 'Samsung Galaxy S24 Ultra', 120, 134999.00, 0, 20, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (5, 'Apple iPhone 15 Pro Max', 100, 159999.00, 0, 20, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (6, 'Sony WH-1000XM5', 200, 29999.00, 0, 30, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (7, 'Apple AirPods Max', 60, 59999.00, 0, 10, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (8, 'Logitech MX Master 3S', 300, 9999.00, 0, 50, 'SECONDARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (9, 'HP Spectre x360 16', 35, 199999.00, 0, 5, 'PRIMARY', 0, CURRENT_TIMESTAMP);
INSERT INTO inventory (item_id, item_name, quantity, price, reserved, reorder_level, warehouse, version, updated_at) VALUES (10, 'Sennheiser HD 660S2', 80, 49999.00, 0, 15, 'SECONDARY', 0, CURRENT_TIMESTAMP);

-- Customers
INSERT INTO customers (customer_id, email, password_hash, first_name, last_name, phone, status, created_at, updated_at, version) VALUES (1, 'nimsara@EMart.com', '$2a$12$placeholder_hash_nimsara', 'Nimsara', 'Perera', '+94771234567', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO customers (customer_id, email, password_hash, first_name, last_name, phone, status, created_at, updated_at, version) VALUES (2, 'customer@EMart.com', '$2a$12$placeholder_hash_customer', 'Demo', 'Customer', '+94777654321', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO customers (customer_id, email, password_hash, first_name, last_name, phone, status, created_at, updated_at, version) VALUES (3, 'admin@EMart.com', '$2a$12$placeholder_hash_admin', 'System', 'Admin', '+94770000000', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);
INSERT INTO customers (customer_id, email, password_hash, first_name, last_name, phone, status, created_at, updated_at, version) VALUES (4, 'test.buyer@EMart.com', '$2a$12$placeholder_hash_testbuyer', 'Test', 'Buyer', '+94779876543', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0);

-- Orders
INSERT INTO orders (order_id, customer_id, customer_email, total_amount, status, payment_method, order_date, version) VALUES (1, 1, 'nimsara@EMart.com', 219998.00, 'COMPLETED', 'CREDIT_CARD', CURRENT_TIMESTAMP, 0);
INSERT INTO orders (order_id, customer_id, customer_email, total_amount, status, payment_method, order_date, version) VALUES (2, 2, 'customer@EMart.com', 29999.00, 'PROCESSING', 'DEBIT_CARD', CURRENT_TIMESTAMP, 0);
INSERT INTO orders (order_id, customer_id, customer_email, total_amount, status, payment_method, order_date, version) VALUES (3, 1, 'nimsara@EMart.com', 9999.00, 'PENDING', 'CASH_ON_DELIVERY', CURRENT_TIMESTAMP, 0);

-- Order Items
INSERT INTO order_items (order_id, product_name, quantity, unit_price) VALUES (1, 'Asus ROG Strix G16', 1, 189999.00);
INSERT INTO order_items (order_id, product_name, quantity, unit_price) VALUES (1, 'Sony WH-1000XM5', 1, 29999.00);
INSERT INTO order_items (order_id, product_name, quantity, unit_price) VALUES (2, 'Sony WH-1000XM5', 1, 29999.00);
INSERT INTO order_items (order_id, product_name, quantity, unit_price) VALUES (3, 'Logitech MX Master 3S', 1, 9999.00);

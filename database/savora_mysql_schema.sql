-- =====================================================================
-- SAVORA - RESTAURANT MANAGEMENT SYSTEM (MySQL 8.0+)
-- UNIFIED ONE-CLICK DATABASE INITIALIZATION & SEED SCRIPT
-- Run this single file in MySQL Workbench to create all tables,
-- triggers, indexes, and sample seed data for the entire team.
-- =====================================================================

DROP DATABASE IF EXISTS savora_db_test;
CREATE DATABASE savora_db_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE savora_db_test;

-- ---------------------------------------------------------------------
-- 1. Table: ROLES (Role-based access control: ADMIN, CUSTOMER, STAFF, CHEF)
-- ---------------------------------------------------------------------
CREATE TABLE roles (
    role_id INT AUTO_INCREMENT PRIMARY KEY,
    role_name VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 2. Table: USERS (System accounts & OAuth2 social accounts)
-- ---------------------------------------------------------------------
CREATE TABLE users (
    user_id INT AUTO_INCREMENT PRIMARY KEY,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    phone VARCHAR(20),
    password_hash VARCHAR(255) NOT NULL,
    avatar_url VARCHAR(500) DEFAULT 'https://res.cloudinary.com/dej5mxdrt/image/upload/v1780061324/OIP_dbbjuo.jpg',
    gender ENUM('MALE', 'FEMALE', 'OTHER') DEFAULT 'OTHER',
    date_of_birth DATE,
    status ENUM('PENDING', 'ACTIVE', 'LOCKED') NOT NULL DEFAULT 'ACTIVE',
    address VARCHAR(500),
    otp_failed_date DATE NULL,
    otp_failed_count_today INT NOT NULL DEFAULT 0,
    otp_locked_until DATETIME NULL,
    otp_cycle_started_at DATETIME NULL,
    otp_cycle_send_count INT NOT NULL DEFAULT 0,
    wallet_balance DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 3. Table: USER_ROLES (Many-to-Many join table between Users and Roles)
-- ---------------------------------------------------------------------
CREATE TABLE user_roles (
    user_id INT NOT NULL,
    role_id INT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles(role_id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 4. Table: EMAIL_VERIFICATIONS (OTP codes for email verification / password reset)
-- ---------------------------------------------------------------------
CREATE TABLE email_verifications (
    verification_id INT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(150) NOT NULL,
    otp_code VARCHAR(10) NOT NULL,
    expired_at DATETIME NOT NULL,
    is_used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_email_otp (email, otp_code)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 5. Table: CATEGORIES (Menu categories)
-- ---------------------------------------------------------------------
CREATE TABLE categories (
    category_id INT AUTO_INCREMENT PRIMARY KEY,
    category_name VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    image_url VARCHAR(500),
    display_order INT DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 6. Table: DISHES (Restaurant menu items)
-- ---------------------------------------------------------------------
CREATE TABLE dishes (
    dish_id INT AUTO_INCREMENT PRIMARY KEY,
    category_id INT NOT NULL,
    dish_name VARCHAR(200) NOT NULL,
    description TEXT,
    price DECIMAL(12, 2) NOT NULL,
    discount_price DECIMAL(12, 2),
    thumbnail_url VARCHAR(500),
    is_signature BOOLEAN NOT NULL DEFAULT FALSE,
    preparation_time_minutes INT DEFAULT 15,
    status ENUM('AVAILABLE', 'OUT_OF_STOCK', 'HIDDEN') NOT NULL DEFAULT 'AVAILABLE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_dishes_category FOREIGN KEY (category_id) REFERENCES categories(category_id),
    INDEX idx_dishes_category_status (category_id, status)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 7. Table: DISH_IMAGES (Gallery images for each dish)
-- ---------------------------------------------------------------------
CREATE TABLE dish_images (
    image_id INT AUTO_INCREMENT PRIMARY KEY,
    dish_id INT NOT NULL,
    image_url VARCHAR(500) NOT NULL,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_dish_images_dish FOREIGN KEY (dish_id) REFERENCES dishes(dish_id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 8. Table: DINING_TABLES (Real-time restaurant table statuses)
-- ---------------------------------------------------------------------
CREATE TABLE dining_tables (
    table_id INT AUTO_INCREMENT PRIMARY KEY,
    table_code VARCHAR(30) NOT NULL UNIQUE, -- e.g. T1-B01, T2-B01, VIP-01
    qr_token VARCHAR(64),
    table_name VARCHAR(100) NOT NULL,
    area VARCHAR(100) NOT NULL,             -- e.g. 1st Floor, 2nd Floor, VIP Zone
    capacity INT NOT NULL DEFAULT 4,
    status ENUM('AVAILABLE', 'RESERVED', 'OCCUPIED', 'CLEANING', 'MAINTENANCE') NOT NULL DEFAULT 'AVAILABLE',
    note VARCHAR(255),
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT chk_table_capacity CHECK (capacity > 0),
    INDEX idx_tables_status_capacity (status, capacity),
    INDEX idx_tables_area (area)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 9. Table: VOUCHERS (Promotional offers for PasGo-style booking & checkout)
-- ---------------------------------------------------------------------
CREATE TABLE vouchers (
    voucher_id INT AUTO_INCREMENT PRIMARY KEY,
    voucher_code VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255),
    discount_percent INT,
    max_discount_amount DECIMAL(12, 2),
    min_order_value DECIMAL(12, 2) DEFAULT 0,
    quantity INT NOT NULL DEFAULT 100,
    start_date DATETIME NOT NULL,
    end_date DATETIME NOT NULL,
    status ENUM('ACTIVE', 'EXPIRED', 'DISABLED') NOT NULL DEFAULT 'ACTIVE'
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 10. Table: RESERVATIONS (PasGo-style online table reservations & time slots)
-- ---------------------------------------------------------------------
CREATE TABLE reservations (
    reservation_id INT AUTO_INCREMENT PRIMARY KEY,
    reservation_code VARCHAR(50) NOT NULL UNIQUE,
    customer_id INT,                        -- Linked Customer account (nullable for phone walk-in bookings)
    customer_name VARCHAR(150) NOT NULL,
    customer_phone VARCHAR(20) NOT NULL,
    customer_email VARCHAR(150),
    table_id INT,                           -- Selected / assigned dining table
    voucher_id INT,                         -- Promotional voucher selected during PasGo booking
    preferred_area VARCHAR(100),            -- Preferred dining zone (1st Floor, 2nd Floor, VIP Zone)
    occasion VARCHAR(100),                  -- Dining occasion (Birthday, Dating, Family, Business, Anniversary)
    reservation_date DATE NOT NULL,
    reservation_time TIME NOT NULL,
    duration_minutes INT NOT NULL DEFAULT 120,
    end_time TIME NOT NULL,                 -- Automatically calculated: reservation_time + duration_minutes
    adult_count INT NOT NULL DEFAULT 2,     -- Number of adults (PasGo form field)
    child_count INT NOT NULL DEFAULT 0,     -- Number of children (PasGo form field)
    guest_count INT NOT NULL DEFAULT 2,     -- Total guests = adult_count + child_count
    special_request VARCHAR(500),
    cancel_reason VARCHAR(255),
    deposit_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    deposit_status ENUM('NOT_REQUIRED', 'PENDING', 'PAID', 'APPLIED', 'REFUNDED', 'FORFEITED', 'FAILED') NOT NULL DEFAULT 'NOT_REQUIRED',
    pre_order_total DECIMAL(12, 2) NOT NULL DEFAULT 0,
    pre_order_summary VARCHAR(1000),
    status ENUM('PENDING', 'CONFIRMED', 'SEATED', 'COMPLETED', 'CANCELLED', 'NO_SHOW') NOT NULL DEFAULT 'PENDING',
    pending_expires_at DATETIME NULL,
    customer_notified BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_reservations_customer FOREIGN KEY (customer_id) REFERENCES users(user_id) ON DELETE SET NULL,
    CONSTRAINT fk_reservations_table FOREIGN KEY (table_id) REFERENCES dining_tables(table_id) ON DELETE SET NULL,
    CONSTRAINT fk_reservations_voucher FOREIGN KEY (voucher_id) REFERENCES vouchers(voucher_id) ON DELETE SET NULL,
    CONSTRAINT chk_reservation_adults CHECK (adult_count > 0),
    CONSTRAINT chk_reservation_children CHECK (child_count >= 0),
    CONSTRAINT chk_reservation_guests CHECK (guest_count > 0),
    CONSTRAINT chk_reservation_duration CHECK (duration_minutes > 0),
    INDEX idx_reservations_conflict (table_id, reservation_date, status, reservation_time, end_time),
    INDEX idx_reservations_date_time (reservation_date, reservation_time),
    INDEX idx_reservations_customer (customer_id, reservation_date),
    INDEX idx_reservations_pending_exp (status, pending_expires_at)
) ENGINE=InnoDB;

-- Triggers for reservations: auto-compute guest_count, end_time, and pending_expires_at
DELIMITER $$
CREATE TRIGGER trg_reservations_before_insert
BEFORE INSERT ON reservations
FOR EACH ROW
BEGIN
    IF NEW.adult_count IS NULL OR NEW.adult_count <= 0 THEN
        SET NEW.adult_count = 2;
    END IF;
    IF NEW.child_count IS NULL OR NEW.child_count < 0 THEN
        SET NEW.child_count = 0;
    END IF;
    SET NEW.guest_count = NEW.adult_count + NEW.child_count;

    IF NEW.duration_minutes IS NULL OR NEW.duration_minutes <= 0 THEN
        SET NEW.duration_minutes = 120;
    END IF;
    SET NEW.end_time = ADDTIME(NEW.reservation_time, SEC_TO_TIME(NEW.duration_minutes * 60));

    IF NEW.status = 'PENDING' AND NEW.pending_expires_at IS NULL THEN
        SET NEW.pending_expires_at = DATE_ADD(NOW(), INTERVAL 15 MINUTE);
    END IF;
END$$

CREATE TRIGGER trg_reservations_before_update
BEFORE UPDATE ON reservations
FOR EACH ROW
BEGIN
    IF NEW.adult_count IS NULL OR NEW.adult_count <= 0 THEN
        SET NEW.adult_count = 2;
    END IF;
    IF NEW.child_count IS NULL OR NEW.child_count < 0 THEN
        SET NEW.child_count = 0;
    END IF;
    SET NEW.guest_count = NEW.adult_count + NEW.child_count;

    IF NEW.duration_minutes IS NULL OR NEW.duration_minutes <= 0 THEN
        SET NEW.duration_minutes = 120;
    END IF;
    SET NEW.end_time = ADDTIME(NEW.reservation_time, SEC_TO_TIME(NEW.duration_minutes * 60));
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 11. Table: RESTAURANT_ORDERS (Dine-in, Takeaway & Pre-order synchronized with tables)
-- ---------------------------------------------------------------------
CREATE TABLE restaurant_orders (
    order_id INT AUTO_INCREMENT PRIMARY KEY,
    order_code VARCHAR(50) NOT NULL UNIQUE,
    customer_id INT,
    staff_id INT,
    table_id INT,                           -- Always NULL if order_type = 'TAKEAWAY'
    reservation_id INT,
    voucher_id INT,
    voucher_detached BOOLEAN NOT NULL DEFAULT FALSE,
    event_occasion VARCHAR(100) NULL,
    order_type ENUM('DINE_IN', 'TAKEAWAY', 'PRE_ORDER') NOT NULL DEFAULT 'DINE_IN',
    subtotal_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    tax_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    total_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    status ENUM('OPEN', 'PREPARING', 'SERVED', 'PAID', 'CLOSED', 'CANCELLED') NOT NULL DEFAULT 'OPEN',
    note VARCHAR(500),
    payment_qr_amount DECIMAL(12, 2) NULL,
    payment_qr_expires_at DATETIME NULL,
    closed_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES users(user_id) ON DELETE SET NULL,
    CONSTRAINT fk_orders_staff FOREIGN KEY (staff_id) REFERENCES users(user_id) ON DELETE SET NULL,
    CONSTRAINT fk_orders_table FOREIGN KEY (table_id) REFERENCES dining_tables(table_id) ON DELETE SET NULL,
    CONSTRAINT fk_orders_reservation FOREIGN KEY (reservation_id) REFERENCES reservations(reservation_id) ON DELETE SET NULL,
    CONSTRAINT fk_orders_voucher FOREIGN KEY (voucher_id) REFERENCES vouchers(voucher_id) ON DELETE SET NULL,
    INDEX idx_orders_table_status (table_id, status, order_type),
    INDEX idx_orders_customer_created (customer_id, created_at),
    INDEX idx_orders_reservation (reservation_id)
) ENGINE=InnoDB;

-- Triggers for restaurant_orders: ensure TAKEAWAY orders never occupy a dining table
DELIMITER $$
CREATE TRIGGER trg_orders_before_insert
BEFORE INSERT ON restaurant_orders
FOR EACH ROW
BEGIN
    IF NEW.order_type = 'TAKEAWAY' THEN
        SET NEW.table_id = NULL;
    END IF;
END$$

CREATE TRIGGER trg_orders_before_update
BEFORE UPDATE ON restaurant_orders
FOR EACH ROW
BEGIN
    IF NEW.order_type = 'TAKEAWAY' THEN
        SET NEW.table_id = NULL;
    END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------
-- 12. Table: ORDER_ITEMS (Line items in each restaurant order)
-- ---------------------------------------------------------------------
CREATE TABLE order_items (
    order_item_id INT AUTO_INCREMENT PRIMARY KEY,
    order_id INT NOT NULL,
    dish_id INT NOT NULL,
    dish_name_snapshot VARCHAR(200),
    quantity INT NOT NULL DEFAULT 1,
    unit_price DECIMAL(12, 2) NOT NULL,
    note VARCHAR(255),
    item_status ENUM('PENDING', 'COOKING', 'READY', 'SERVED', 'CANCELLED') NOT NULL DEFAULT 'PENDING',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES restaurant_orders(order_id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_dish FOREIGN KEY (dish_id) REFERENCES dishes(dish_id),
    INDEX idx_order_items_order_status (order_id, item_status)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 13. Table: PAYMENTS (Order billing & transaction records)
-- ---------------------------------------------------------------------
CREATE TABLE payments (
    payment_id INT AUTO_INCREMENT PRIMARY KEY,
    order_id INT NULL,
    reservation_id INT NULL,
    payment_purpose ENUM('DEPOSIT', 'SETTLEMENT', 'REFUND') NOT NULL DEFAULT 'SETTLEMENT',
    payment_method ENUM('CASH', 'BANK_TRANSFER', 'WALLET', 'VN_PAY', 'CARD') NOT NULL DEFAULT 'CASH',
    payment_status ENUM('UNPAID', 'PAID', 'FAILED', 'REFUNDED') NOT NULL DEFAULT 'UNPAID',
    paid_amount DECIMAL(12, 2) NOT NULL,
    transaction_ref VARCHAR(100),
    paid_at DATETIME,
    cashier_id INT,
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES restaurant_orders(order_id) ON DELETE CASCADE,
    CONSTRAINT fk_payments_reservation FOREIGN KEY (reservation_id) REFERENCES reservations(reservation_id) ON DELETE SET NULL,
    CONSTRAINT fk_payments_cashier FOREIGN KEY (cashier_id) REFERENCES users(user_id) ON DELETE SET NULL,
    INDEX idx_payments_order (order_id),
    INDEX idx_payments_reservation (reservation_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 13B. Table: WALLET_TRANSACTIONS (Customer Prepaid Wallet & 15m VietQR Top-Up Ledger)
-- ---------------------------------------------------------------------
CREATE TABLE wallet_transactions (
    tx_id INT AUTO_INCREMENT PRIMARY KEY,
    tx_code VARCHAR(50) NOT NULL UNIQUE,
    user_id INT NOT NULL,
    tx_type ENUM('TOPUP', 'DEPOSIT_HOLD', 'DEPOSIT_REFUND') NOT NULL,
    payment_method ENUM('CASH', 'BANK_TRANSFER', 'WALLET', 'VN_PAY', 'CARD') NOT NULL DEFAULT 'BANK_TRANSFER',
    amount DECIMAL(12, 2) NOT NULL,
    balance_before DECIMAL(12, 2) NULL,
    balance_after DECIMAL(12, 2) NULL,
    status ENUM('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED') NOT NULL DEFAULT 'PENDING',
    expires_at DATETIME NULL,
    customer_notified BOOLEAN NOT NULL DEFAULT FALSE,
    transfer_note VARCHAR(500),
    reject_reason VARCHAR(255),
    reservation_id INT NULL,
    approved_by INT NULL,
    approved_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_wallet_tx_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_wallet_tx_reservation FOREIGN KEY (reservation_id) REFERENCES reservations(reservation_id) ON DELETE SET NULL,
    CONSTRAINT fk_wallet_tx_approver FOREIGN KEY (approved_by) REFERENCES users(user_id) ON DELETE SET NULL,
    INDEX idx_wallet_tx_user (user_id, created_at),
    INDEX idx_wallet_tx_status (status, expires_at)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 13C. Table: BANK_WEBHOOK_LOGS (SePay Auto-Reconciliation & Idempotency Audit)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bank_webhook_logs (
    log_id INT AUTO_INCREMENT PRIMARY KEY,
    provider VARCHAR(32) NOT NULL DEFAULT 'SEPAY',
    sepay_tx_id BIGINT NULL UNIQUE,
    reference_code VARCHAR(120),
    gateway VARCHAR(80),
    account_number VARCHAR(64),
    transfer_type VARCHAR(20),
    transfer_amount DECIMAL(12, 2),
    payment_code VARCHAR(80),
    content TEXT,
    match_status VARCHAR(40) NOT NULL,
    note VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_bank_webhook_created (created_at),
    INDEX idx_bank_webhook_code (payment_code)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 14. Table: REVIEWS (Customer & Table QR 1-tap dish ratings)
-- ---------------------------------------------------------------------
CREATE TABLE reviews (
    review_id INT AUTO_INCREMENT PRIMARY KEY,
    customer_id INT NULL,
    dish_id INT,
    order_id INT,
    order_item_id INT NULL,
    table_code VARCHAR(30) NULL,
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_reviews_order_item UNIQUE (order_item_id),
    CONSTRAINT fk_reviews_customer FOREIGN KEY (customer_id) REFERENCES users(user_id) ON DELETE SET NULL,
    CONSTRAINT fk_reviews_dish FOREIGN KEY (dish_id) REFERENCES dishes(dish_id) ON DELETE SET NULL,
    CONSTRAINT fk_reviews_order FOREIGN KEY (order_id) REFERENCES restaurant_orders(order_id) ON DELETE SET NULL,
    CONSTRAINT fk_reviews_order_item FOREIGN KEY (order_item_id) REFERENCES order_items(order_item_id) ON DELETE SET NULL,
    INDEX idx_reviews_dish (dish_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 15. Table: USER_ACTIVITY_LOGS (Admin Tracking: Login History, Locations & Visited Pages)
-- ---------------------------------------------------------------------
CREATE TABLE user_activity_logs (
    log_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NULL,
    user_email VARCHAR(150),
    user_full_name VARCHAR(150),
    user_role VARCHAR(40),
    action_type VARCHAR(30) NOT NULL,           -- 'LOGIN' or 'PAGE_VISIT'
    page_path VARCHAR(255) NOT NULL,            -- e.g. '/home', '/qr/table/T1-B01', '/staff/tables'
    page_title VARCHAR(200),
    ip_address VARCHAR(64),
    location VARCHAR(160),
    device_info VARCHAR(160),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_activity_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE SET NULL,
    INDEX idx_activity_created (created_at),
    INDEX idx_activity_action (action_type, created_at),
    INDEX idx_activity_user (user_id, created_at)
) ENGINE=InnoDB;

-- =====================================================================
-- Guest messages submitted through the Contact form
CREATE TABLE guest_feedback (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    feedback_code VARCHAR(32) UNIQUE,
    name VARCHAR(150) NOT NULL,
    email VARCHAR(254) NOT NULL,
    message TEXT NOT NULL,
    status ENUM('PENDING', 'REPLIED') NOT NULL DEFAULT 'PENDING',
    admin_reply TEXT,
    replied_by VARCHAR(150),
    replied_at DATETIME(6),
    email_sent BOOLEAN NOT NULL DEFAULT FALSE,
    submitted_at DATETIME(6) NOT NULL,
    INDEX idx_feedback_submitted (submitted_at, id),
    INDEX idx_feedback_status (status, submitted_at)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 17. Table: AI_CHAT_CONFIG (Dynamic Gemini API settings managed by Admin)
-- ---------------------------------------------------------------------
CREATE TABLE ai_chat_config (
    config_id INT AUTO_INCREMENT PRIMARY KEY,
    provider VARCHAR(30) NOT NULL DEFAULT 'GEMINI',
    api_token VARCHAR(512),
    model_name VARCHAR(100) NOT NULL DEFAULT 'gemini-3.8-flash',
    ai_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    temperature DOUBLE NOT NULL DEFAULT 0.7,
    max_output_tokens INT NOT NULL DEFAULT 2048,
    custom_system_prompt TEXT,
    updated_by VARCHAR(150),
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- 18. Table: AI_CHAT_USAGE_LOGS (AI Concierge token & latency telemetry)
-- ---------------------------------------------------------------------
CREATE TABLE ai_chat_usage_logs (
    log_id INT AUTO_INCREMENT PRIMARY KEY,
    provider VARCHAR(30) NOT NULL,
    model_name VARCHAR(100),
    status VARCHAR(30) NOT NULL,
    prompt_tokens INT NOT NULL DEFAULT 0,
    output_tokens INT NOT NULL DEFAULT 0,
    total_tokens INT NOT NULL DEFAULT 0,
    latency_ms BIGINT,
    user_message_preview VARCHAR(255),
    error_message VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_ai_usage_created (created_at),
    INDEX idx_ai_usage_status (status, created_at)
) ENGINE=InnoDB;

-- SAMPLE SEED DATA (READY FOR IMMEDIATE TESTING BY ALL TEAM MEMBERS)
-- =====================================================================

-- 1. Roles
INSERT INTO roles (role_id, role_name, description) VALUES
(1, 'ADMIN', 'System Administrator / Restaurant Owner'),
(2, 'CUSTOMER', 'Guest / Member booking tables and ordering dishes'),
(3, 'STAFF', 'Service Staff / Cashier / Floor Coordinator'),
(4, 'CHEF', 'Executive & Kitchen Chef managing dish preparation');

-- 2. Default Users (Default password for all 4 accounts: 123456)
INSERT INTO users (user_id, first_name, last_name, email, phone, password_hash, gender, status) VALUES
(1, 'Admin', 'Savora', 'admin@savora.vn', '0901000001', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE', 'ACTIVE'),
(2, 'Minh', 'Nguyen', 'customer@savora.vn', '0901000002', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE', 'ACTIVE'),
(3, 'Lan', 'Tran', 'staff@savora.vn', '0901000003', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE'),
(4, 'Hoang', 'Le', 'chef@savora.vn', '0901000004', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE', 'ACTIVE');

INSERT INTO user_roles (user_id, role_id) VALUES
(1, 1),
(2, 2),
(3, 3),
(4, 4);

-- 3. Categories
INSERT INTO categories (category_id, category_name, description, display_order) VALUES
(1, 'Starters & Salads', 'Refreshing organic salads, artisan bisques, and light appetizers', 1),
(2, 'Prime Steaks & Seafood', 'Imported Australian Wagyu, Norwegian salmon, and live Nha Trang seafood', 2),
(3, 'Hotpot & Grill', 'Signature table-side hotpot and charcoal grill sets', 3),
(4, 'Artisan Desserts', 'French pastries, Italian gelato, and seasonal fruit platters', 4),
(5, 'Wines & Cocktails', 'Fine vintage wines, craft cocktails, mocktails, and cold-brewed teas', 5);

-- 4. Dishes
INSERT INTO dishes (dish_id, category_id, dish_name, description, price, discount_price, thumbnail_url, is_signature, preparation_time_minutes, status) VALUES
(1, 1, 'Pan-Seared Norwegian Salmon Salad', 'Pan-seared Norwegian salmon fillet served over organic Da Lat greens with passion fruit vinaigrette.', 165000, 149000, 'https://images.unsplash.com/photo-1546069901-ba9599a7e63c?w=600', TRUE, 10, 'AVAILABLE'),
(2, 1, 'Roasted Kabocha Pumpkin & Black Truffle Soup', 'Velvety Japanese pumpkin bisque finished with French heavy cream and black truffle oil.', 95000, NULL, 'https://images.unsplash.com/photo-1547592166-23ac45744acd?w=600', FALSE, 10, 'AVAILABLE'),
(3, 2, 'Lava-Stone Grilled Australian Tenderloin (250g)', 'Prime grass-fed Australian beef tenderloin grilled medium-rare, served with truffle mash and peppercorn jus.', 420000, 389000, 'https://images.unsplash.com/photo-1558030006-450675393462?w=600', TRUE, 20, 'AVAILABLE'),
(4, 2, 'Oven-Baked Spiny Lobster with Mozzarella', 'Whole fresh spiny lobster baked with aged Parmigiano-Reggiano, melted mozzarella, and garlic herb butter.', 690000, 650000, 'https://images.unsplash.com/photo-1559737558-2f5a35f4523b?w=600', TRUE, 25, 'AVAILABLE'),
(5, 3, 'Savora Royal Seafood Hotpot Set', 'Aromatic lemongrass broth accompanied by tiger prawns, squid, octopus, Manila clams, and wild mushrooms.', 450000, NULL, 'https://images.unsplash.com/photo-1569718212165-3a8278d5f624?w=600', TRUE, 15, 'AVAILABLE'),
(6, 4, 'Belgian Molten Chocolate Lava Cake & Gelato', 'Warm 70% dark Belgian chocolate fondant with a liquid ganache center, paired with Madagascar vanilla gelato.', 89000, NULL, 'https://images.unsplash.com/photo-1606313564200-e75d5e30476c?w=600', FALSE, 12, 'AVAILABLE'),
(7, 5, 'Savora Signature Peach, Orange & Lemongrass Brew', 'Cold-brewed artisanal black tea infused with crisp white peach slices, Valencia orange, and fresh lemongrass.', 65000, NULL, 'https://images.unsplash.com/photo-1556679343-c7306c1976bc?w=600', FALSE, 5, 'AVAILABLE'),
(8, 2, 'Japanese Kobe A5 Wagyu Striploin (250g)', 'Authentic BMS-11 Hyogo Japanese Kobe A5 Wagyu striploin seared to perfection, served with 24K gold leaf accent, roasted bone marrow, and black truffle jus.', 3850000, 3490000, '/assets/images/dishes/kobe-a5-wagyu.jpg', TRUE, 20, 'AVAILABLE'),
(9, 3, 'Savora Royal Wagyu Beef Pho (Phở Bò Wagyu)', '24-hour roasted Wagyu bone & star anise consommé poured table-side over silky artisanal pho noodles, torched Japanese A5 Wagyu ribeye slices, and poached organic egg yolk.', 680000, 590000, '/assets/images/dishes/wagyu-pho.jpg', TRUE, 15, 'AVAILABLE'),
(10, 1, 'Imperial Beluga Caviar & Buckwheat Blini (30g)', '30g sustainably harvested Imperial Beluga caviar presented in a mother-of-pearl bowl over crushed ice with warm buckwheat blinis, crème fraîche, and gold-plated spoons.', 4200000, NULL, '/assets/images/dishes/beluga-caviar.jpg', TRUE, 10, 'AVAILABLE'),
(11, 1, 'Pan-Seared French Rougié Foie Gras & Fig Compote', 'Caramelized French Rougié duck foie gras medallions served on toasted truffle brioche with caramelized black fig compote and aged Tawny Port glaze.', 790000, 720000, '/assets/images/dishes/foie-gras.jpg', TRUE, 12, 'AVAILABLE'),
(12, 1, 'Bluefin Tuna Otoro Tartare & Périgord Black Truffle', 'Hand-diced Japanese Hon-Maguro Otoro belly dressed in aged yuzu ponzu and olive oil, finished with freshly shaved Périgord black truffle and crispy nori.', 950000, NULL, '/assets/images/dishes/otoro-tartare.jpg', TRUE, 12, 'AVAILABLE'),
(13, 2, 'Steamed Alaskan Red King Crab Legs (800g)', 'Sweet wild-caught Alaskan Red King Crab legs steamed table-side and glazed with vintage Champagne saffron butter, charred Amalfi lemon, and tarragon.', 3200000, 2950000, '/assets/images/dishes/king-crab.jpg', TRUE, 25, 'AVAILABLE'),
(14, 2, 'Herb-Crusted New Zealand Rack of Lamb', 'Pasture-raised Te Mana New Zealand lamb rack roasted with Dijon herb crust, served medium-rare alongside roasted garlic confit and rosemary veal demi-glace.', 880000, NULL, '/assets/images/dishes/lamb-rack.jpg', FALSE, 22, 'AVAILABLE'),
(15, 3, 'Charcoal-Grilled Miyazaki A5 Wagyu Ribeye (300g)', 'Prize-winning Miyazaki A5 Wagyu ribeye grilled over Kishu Binchotan white charcoal, accompanied by Maldon sea salt flakes, fresh wasabi, and crispy garlic chips.', 3450000, 3150000, '/assets/images/dishes/miyazaki-ribeye.jpg', TRUE, 18, 'AVAILABLE'),
(16, 3, 'Braised South African Abalone Imperial Hotpot', 'Whole South African abalone braised slowly with cordyceps, sea cucumber, dry matsutake mushrooms, and golden saffron collagen broth.', 2450000, 2200000, '/assets/images/dishes/abalone-hotpot.jpg', TRUE, 25, 'AVAILABLE'),
(17, 4, '24K Gold Leaf Valrhona Chocolate Mille-Feuille', 'Crisp caramelized inverted puff pastry layered with Guanaja 70% dark Valrhona chocolate ganache, Piedmont hazelnut praline cream, and edible 24K gold leaf.', 390000, NULL, 'https://images.unsplash.com/photo-1606313564200-e75d5e30476c?auto=format&fit=crop&w=900&q=80', TRUE, 10, 'AVAILABLE'),
(18, 5, 'Château Margaux Pavillon Rouge Bordeaux (750ml)', 'Premier Grand Cru estate second wine from Margaux, Bordeaux featuring velvety blackcurrant, cedarwood, violet aromatics, and an opulent silky finish.', 6800000, 6200000, '/assets/images/dishes/bordeaux-wine.jpg', TRUE, 5, 'AVAILABLE'),
(19, 5, 'Dom Pérignon Vintage Brut Champagne (750ml)', 'Iconic prestige cuvée vintage Champagne crafted in Hautvillers, bursting with brioche, white blossom, citrus zest, and remarkably fine persistent bubbles.', 7900000, NULL, '/assets/images/dishes/vintage-champagne.jpg', TRUE, 5, 'AVAILABLE'),
(20, 5, 'San Pellegrino Sparkling Fine Mineral Water (750ml)', 'Imported Italian sparkling natural mineral water from the foothills of the Alps near Bergamo, prized by sommeliers for delicate effervescence alongside Wagyu and caviar.', 185000, NULL, '/assets/images/dishes/sparkling-mineral-water.jpg', FALSE, 3, 'AVAILABLE');

-- 5. Dining Tables (8 tables covering all 5 operational statuses)
INSERT INTO dining_tables (table_id, table_code, qr_token, table_name, area, capacity, status, note) VALUES
(1, 'T1-B01', REPLACE(UUID(), '-', ''), 'Table 01 — Window Side', '1st Floor', 2, 'AVAILABLE', 'Romantic window-side table for two'),
(2, 'T1-B02', REPLACE(UUID(), '-', ''), 'Table 02 — Main Hall', '1st Floor', 4, 'AVAILABLE', 'Standard family booth (4 seats)'),
(3, 'T1-B03', REPLACE(UUID(), '-', ''), 'Table 03 — Main Hall', '1st Floor', 4, 'OCCUPIED', 'Active dine-in order in progress'),
(4, 'T1-B04', REPLACE(UUID(), '-', ''), 'Table 04 — Main Hall', '1st Floor', 4, 'CLEANING', 'Guests departed — staff sanitizing table'),
(5, 'T2-B01', REPLACE(UUID(), '-', ''), 'Table 01 — Garden Terrace', '2nd Floor', 6, 'RESERVED', 'Reserved for evening dining slot'),
(6, 'T2-B02', REPLACE(UUID(), '-', ''), 'Table 02 — Garden Terrace', '2nd Floor', 8, 'AVAILABLE', 'Spacious group dining table overlooking terrace'),
(7, 'VIP-01', REPLACE(UUID(), '-', ''), 'VIP Lotus Private Suite', 'VIP Zone', 12, 'AVAILABLE', 'Private suite with projector & sound system'),
(8, 'VIP-02', REPLACE(UUID(), '-', ''), 'VIP Royal Banquet Room', 'VIP Zone', 16, 'MAINTENANCE', 'Scheduled air-conditioning maintenance');

-- 6. Vouchers (PasGo-style booking & bill promotions)
INSERT INTO vouchers (voucher_id, voucher_code, description, discount_percent, max_discount_amount, min_order_value, quantity, start_date, end_date, status) VALUES
(1, 'SAVORA10', '10% OFF total dine-in bill (up to 100,000 VND for orders from 500,000 VND)', 10, 100000, 500000, 100, '2026-01-01 00:00:00', '2026-12-31 23:59:59', 'ACTIVE'),
(2, 'WELCOME50', '15% OFF first online table reservation (up to 150,000 VND for orders from 300,000 VND)', 15, 150000, 300000, 50, '2026-01-01 00:00:00', '2026-12-31 23:59:59', 'ACTIVE'),
(3, 'VIPPARTY20', '20% OFF VIP Private Suite booking for birthday & corporate parties (up to 300,000 VND)', 20, 300000, 1000000, 30, '2026-01-01 00:00:00', '2026-12-31 23:59:59', 'ACTIVE');

-- 7. Sample Reservations (Demonstrating PasGo fields: adult_count, child_count, voucher_id, occasion, preferred_area)
INSERT INTO reservations (
    reservation_code, customer_id, customer_name, customer_phone, customer_email,
    table_id, voucher_id, preferred_area, occasion,
    reservation_date, reservation_time, duration_minutes,
    adult_count, child_count, special_request, status
) VALUES
(
    'SAV-1001', 2, 'Minh Nguyen', '0901000002', 'customer@savora.vn',
    5, 2, '2nd Floor', 'Birthday',
    CURDATE(), '19:00:00', 120,
    4, 2, 'Need 1 baby high chair and a window-side view for birthday cake.', 'CONFIRMED'
),
(
    'SAV-1002', 2, 'Minh Nguyen', '0901000002', 'customer@savora.vn',
    2, 1, '1st Floor', 'Family Dining',
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), '18:30:00', 120,
    4, 0, 'Quiet corner table preferred.', 'PENDING'
);

-- 8. Sample Reviews
INSERT INTO reviews (customer_id, dish_id, rating, comment) VALUES
(2, 3, 5, 'The Australian Tenderloin was cooked to perfection and the online table booking with promotional voucher was super convenient!'),
(2, 4, 5, 'Fresh lobster and wonderful service in the Garden Terrace area.');

-- 9. Sample User Activity Logs (Login Date/Time, Locations & Visited Pages for Admin Tracking Dashboard)
INSERT INTO user_activity_logs (user_id, user_email, user_full_name, user_role, action_type, page_path, page_title, ip_address, location, device_info, created_at) VALUES
(2, 'customer@savora.vn', 'Minh Nguyen', 'CUSTOMER', 'LOGIN', '/login → /home', 'User Sign-In (Home & Online Table Booking)', '14.162.145.28', 'Hoa Lac Hi-Tech Park, Hanoi, VN', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 45 MINUTE)),
(2, 'customer@savora.vn', 'Minh Nguyen', 'CUSTOMER', 'PAGE_VISIT', '/home', 'Home & Online Table Reservation', '14.162.145.28', 'Hoa Lac Hi-Tech Park, Hanoi, VN', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 44 MINUTE)),
(2, 'customer@savora.vn', 'Minh Nguyen', 'CUSTOMER', 'PAGE_VISIT', '/customer/reservations', 'Customer Booking History', '14.162.145.28', 'Hoa Lac Hi-Tech Park, Hanoi, VN', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 40 MINUTE)),
(NULL, 'anonymous@guest.savora.vn', 'Dine-In QR Guest', 'GUEST', 'PAGE_VISIT', '/qr/table/T1-B01', 'Table QR Digital Menu (Table T1-B01)', '113.190.232.14', 'Savora Dining Hall (1st Floor), Hanoi, VN', 'Apple Safari • iOS Mobile', DATE_SUB(NOW(), INTERVAL 32 MINUTE)),
(4, 'chef@savora.vn', 'Hoang Le', 'CHEF', 'LOGIN', '/login → /staff/kitchen', 'User Sign-In (Chef Kitchen Display KDS)', '192.168.1.40', 'Savora Executive Kitchen, Hoa Lac, Hanoi, VN', 'Microsoft Edge • Windows 10/11', DATE_SUB(NOW(), INTERVAL 25 MINUTE)),
(4, 'chef@savora.vn', 'Hoang Le', 'CHEF', 'PAGE_VISIT', '/staff/kitchen', 'Chef Kitchen Display System (KDS)', '192.168.1.40', 'Savora Executive Kitchen, Hoa Lac, Hanoi, VN', 'Microsoft Edge • Windows 10/11', DATE_SUB(NOW(), INTERVAL 24 MINUTE)),
(3, 'staff@savora.vn', 'Lan Tran', 'STAFF', 'LOGIN', '/login → /staff/tables', 'User Sign-In (Waiter Floor & Order Portal)', '192.168.1.25', 'Savora Service Counter, Hoa Lac, Hanoi, VN', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 18 MINUTE)),
(3, 'staff@savora.vn', 'Lan Tran', 'STAFF', 'PAGE_VISIT', '/staff/tables', 'Waiter Floor & Table Order Portal', '192.168.1.25', 'Savora Service Counter, Hoa Lac, Hanoi, VN', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 17 MINUTE)),
(1, 'admin@savora.vn', 'Admin Savora', 'ADMIN', 'LOGIN', '/login → /admin/dashboard', 'User Sign-In (Executive Admin Control Center)', '127.0.0.1', 'Hoa Lac Hi-Tech Park, Hanoi, VN (Local Network)', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 8 MINUTE)),
(1, 'admin@savora.vn', 'Admin Savora', 'ADMIN', 'PAGE_VISIT', '/admin/dashboard', 'Executive Admin Control Center', '127.0.0.1', 'Hoa Lac Hi-Tech Park, Hanoi, VN (Local Network)', 'Google Chrome • Windows 10/11', DATE_SUB(NOW(), INTERVAL 7 MINUTE));

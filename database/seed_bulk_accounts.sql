-- =====================================================================
-- SAVORA - Bulk Account Seed Script (10 Customers, 6 Chefs, 10 Staff)
-- Target database: savora_db (MySQL 8.0+)
-- Default password for all 26 accounts: 123456
-- Safe & idempotent: skips duplicate emails/roles without touching
-- existing users or resetting AUTO_INCREMENT IDs.
-- =====================================================================

USE savora_db_test;
SET NAMES utf8mb4;

-- 1. Ensure roles exist
INSERT IGNORE INTO roles (role_name, description) VALUES
('CUSTOMER', 'Guest / Member booking tables and ordering dishes'),
('STAFF',    'Service Staff / Cashier / Floor Coordinator'),
('CHEF',     'Executive & Kitchen Chef managing dish preparation');

-- 2. Insert 10 CUSTOMER accounts (password: 123456)
INSERT IGNORE INTO users (first_name, last_name, email, phone, password_hash, gender, status, address) VALUES
('An',    'Nguyen',  'customer1@savora.vn',  '0902000001', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Ba Dinh, Hanoi'),
('Binh',  'Tran',    'customer2@savora.vn',  '0902000002', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Cau Giay, Hanoi'),
('Chi',   'Le',      'customer3@savora.vn',  '0902000003', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Dong Da, Hanoi'),
('Dung',  'Pham',    'customer4@savora.vn',  '0902000004', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Hoan Kiem, Hanoi'),
('Giang', 'Hoang',   'customer5@savora.vn',  '0902000005', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Tay Ho, Hanoi'),
('Hai',   'Vu',      'customer6@savora.vn',  '0902000006', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Hai Ba Trung, Hanoi'),
('Khanh', 'Do',      'customer7@savora.vn',  '0902000007', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Thanh Xuan, Hanoi'),
('Linh',  'Bui',     'customer8@savora.vn',  '0902000008', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Nam Tu Liem, Hanoi'),
('Nam',   'Dang',    'customer9@savora.vn',  '0902000009', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Long Bien, Hanoi'),
('Phuong','Ngo',     'customer10@savora.vn', '0902000010', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Ha Dong, Hanoi');

-- 3. Insert 6 CHEF accounts (password: 123456)
INSERT IGNORE INTO users (first_name, last_name, email, phone, password_hash, gender, status, address) VALUES
('Huy',   'Nguyen',  'chef1@savora.vn', '0904000001', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Main Kitchen - Savora'),
('Hung',  'Tran',    'chef2@savora.vn', '0904000002', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Grill Station - Savora'),
('Thao',  'Le',      'chef3@savora.vn', '0904000003', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Pastry Station - Savora'),
('Tuan',  'Vo',      'chef4@savora.vn', '0904000004', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Hotpot Station - Savora'),
('My',    'Dinh',    'chef5@savora.vn', '0904000005', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Cold Garde Manger - Savora'),
('Quan',  'Trinh',   'chef6@savora.vn', '0904000006', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Seafood Station - Savora');

-- 4. Insert 10 STAFF accounts (password: 123456)
INSERT IGNORE INTO users (first_name, last_name, email, phone, password_hash, gender, status, address) VALUES
('Anh',   'Dao',     'staff1@savora.vn',  '0903000001', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', '1st Floor Service - Savora'),
('Bao',   'Duong',   'staff2@savora.vn',  '0903000002', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', '1st Floor Service - Savora'),
('Cuc',   'Cao',     'staff3@savora.vn',  '0903000003', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', '2nd Floor Terrace - Savora'),
('Dat',   'Ly',      'staff4@savora.vn',  '0903000004', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', '2nd Floor Terrace - Savora'),
('Ha',    'Mai',     'staff5@savora.vn',  '0903000005', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'VIP Zone Host - Savora'),
('Kien',  'Phan',    'staff6@savora.vn',  '0903000006', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Cashier Desk - Savora'),
('Ngoc',  'Ho',      'staff7@savora.vn',  '0903000007', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Cashier Desk - Savora'),
('Phong', 'Truong',  'staff8@savora.vn',  '0903000008', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'Reception Desk - Savora'),
('Quynh', 'Luong',   'staff9@savora.vn',  '0903000009', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'FEMALE', 'ACTIVE', 'Bar & Beverage - Savora'),
('Son',   'Ta',      'staff10@savora.vn', '0903000010', '$2a$10$Uf98CaGQTkZ1qUU23ZEsKe4T..TaRod5UjllPZommV7d0RDig2pXO', 'MALE',   'ACTIVE', 'VIP Floor Service - Savora');

-- 5. Assign roles cleanly via email -> role_name lookup
INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.user_id, r.role_id
FROM users u
JOIN roles r ON r.role_name = 'CUSTOMER'
WHERE u.email IN (
    'customer1@savora.vn', 'customer2@savora.vn', 'customer3@savora.vn', 'customer4@savora.vn', 'customer5@savora.vn',
    'customer6@savora.vn', 'customer7@savora.vn', 'customer8@savora.vn', 'customer9@savora.vn', 'customer10@savora.vn'
);

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.user_id, r.role_id
FROM users u
JOIN roles r ON r.role_name = 'CHEF'
WHERE u.email IN (
    'chef1@savora.vn', 'chef2@savora.vn', 'chef3@savora.vn',
    'chef4@savora.vn', 'chef5@savora.vn', 'chef6@savora.vn'
);

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.user_id, r.role_id
FROM users u
JOIN roles r ON r.role_name = 'STAFF'
WHERE u.email IN (
    'staff1@savora.vn', 'staff2@savora.vn', 'staff3@savora.vn', 'staff4@savora.vn', 'staff5@savora.vn',
    'staff6@savora.vn', 'staff7@savora.vn', 'staff8@savora.vn', 'staff9@savora.vn', 'staff10@savora.vn'
);

-- Khởi tạo 3 database độc lập cho kiến trúc Service-based của Holiday Project
CREATE DATABASE IF NOT EXISTS `holiday_identity` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS `holiday_commerce` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS `holiday_aftersales` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- Tài khoản DB riêng theo nguyên tắc tối thiểu quyền cho từng service
CREATE USER IF NOT EXISTS 'holiday_identity_user'@'%' IDENTIFIED BY 'holiday_identity_pass';
CREATE USER IF NOT EXISTS 'holiday_commerce_user'@'%' IDENTIFIED BY 'holiday_commerce_pass';
CREATE USER IF NOT EXISTS 'holiday_aftersales_user'@'%' IDENTIFIED BY 'holiday_aftersales_pass';

GRANT ALL PRIVILEGES ON `holiday_identity`.* TO 'holiday_identity_user'@'%';
GRANT ALL PRIVILEGES ON `holiday_commerce`.* TO 'holiday_commerce_user'@'%';
GRANT ALL PRIVILEGES ON `holiday_aftersales`.* TO 'holiday_aftersales_user'@'%';

-- Cấp quyền root cho vận hành/dev cục bộ
GRANT ALL PRIVILEGES ON *.* TO 'root'@'%' WITH GRANT OPTION;
FLUSH PRIVILEGES;

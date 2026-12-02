-- Optional, synthetic sample rows. Run only against a fresh demo database.
-- Passwords are intentionally disabled until Task 3 adds real demo account creation.
INSERT INTO users (email, password, name, student_id, department, is_verified) VALUES
    ('seller@example.invalid', '!disabled!', '示範賣家', 'DEMO-SELLER', '示範系所', true),
    ('buyer@example.invalid', '!disabled!', '示範買家', 'DEMO-BUYER', '示範系所', true);

INSERT INTO products (title, price, description, images, category, seller_id, location)
SELECT '示範課本', 250, '僅供本機展示的測試商品', '[]', '教科書/筆記', id, '校園'
FROM users WHERE email = 'seller@example.invalid';

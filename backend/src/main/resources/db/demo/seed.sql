-- Optional synthetic demo accounts, only for a local classroom database.
-- Both accounts use the publicly documented password DemoOnly2026!.
-- This file is never run automatically by Flyway.
INSERT INTO users (email, password, name, student_id, department, is_verified) VALUES
    ('seller@example.invalid', '$2y$10$4GSPttr/ID/r/F1bgDukte/Wfz7WggcW0HqZ0ZCBWEp4OpzIKqGmC', '示範賣家', 'DEMO-SELLER', '示範系所', true),
    ('buyer@example.invalid', '$2y$10$4GSPttr/ID/r/F1bgDukte/Wfz7WggcW0HqZ0ZCBWEp4OpzIKqGmC', '示範買家', 'DEMO-BUYER', '示範系所', true)
ON CONFLICT (email) DO NOTHING;

INSERT INTO products (title, price, description, images, category, seller_id, location)
SELECT '示範課本', 250, '僅供本機展示的測試商品', '[]', '教科書/筆記', id, '校園'
FROM users WHERE email = 'seller@example.invalid'
  AND NOT EXISTS (SELECT 1 FROM products WHERE title = '示範課本' AND seller_id = users.id);

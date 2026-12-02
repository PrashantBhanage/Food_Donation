-- Reference data and one local-development administrator account.
-- This script is safe to re-run: categories are inserted only when absent,
-- and the admin account is inserted only when its email is not already present.

USE food_donation;

INSERT IGNORE INTO categories (category_name)
VALUES ('Veg'), ('Non-veg');

-- Development-only seed credentials:
-- Email:    admin@fooddonation.local
-- Password: FoodAdmin@2026
-- The password is stored as a BCrypt hash (cost factor 12), not plaintext.
-- Change this password before using the database in any shared environment.

INSERT INTO users (
    name,
    email,
    password_hash,
    phone,
    address,
    role,
    is_blocked
)
SELECT
    'Development Admin',
    'admin@fooddonation.local',
    '$2a$12$IS1zEZ7lfvZ3WUKbX6fREu10mXJ/Ht9NaBxt7Hj5TrVpn8yq0BrMO',
    '+91-9999999999',
    'Local development account',
    'ADMIN',
    FALSE
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1
    FROM users
    WHERE email = 'admin@fooddonation.local'
);

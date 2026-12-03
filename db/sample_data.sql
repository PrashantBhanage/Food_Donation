USE food_donation;

INSERT IGNORE INTO categories (category_name) VALUES ('Veg'), ('Non-veg');

-- Local-development administrator account.
-- Email: admin@fooddonation.local
-- Password: FoodAdmin@2026
-- PBKDF2WithHmacSHA256, 210000 iterations. Change before sharing the app.
INSERT INTO users (name,email,password_hash,phone,address,role,is_blocked)
SELECT 'Development Admin','admin@fooddonation.local',
  'PBKDF2$210000$7R0y7r9yW3b9bdg5yAuHdg==$Rk6L/NSNrpMfeI5pQ21CywFe/sFZxYCezPL4AqcJDUc=',
  '+91-9999999999','Local development account','ADMIN',FALSE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE email='admin@fooddonation.local');
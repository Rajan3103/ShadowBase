-- Demo 8: merge customer_profiles into customers (BREAKING)
-- Show: a longer script with mixed risks: LOW (new columns) and HIGH (the old table is gone).
ALTER TABLE customers ADD COLUMN phone VARCHAR(20);
ALTER TABLE customers ADD COLUMN city VARCHAR(100);
UPDATE customers c SET phone = p.phone, city = p.city
  FROM customer_profiles p WHERE p.customer_id = c.id;
DROP TABLE customer_profiles;

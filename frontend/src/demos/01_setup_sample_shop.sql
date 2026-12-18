-- Demo 1: create the sample shop (run this first)
-- Show: a fresh sandbox becomes a small shop with customers, profiles and orders.
-- Safe to run again. Ids start at 9001 so they never clash with rows replayed from production.
CREATE TABLE IF NOT EXISTS customers (
  id INT PRIMARY KEY,
  name VARCHAR(100),
  email VARCHAR(255)
);
CREATE TABLE IF NOT EXISTS customer_profiles (
  customer_id INT PRIMARY KEY,
  phone VARCHAR(20),
  city VARCHAR(100)
);
CREATE TABLE IF NOT EXISTS orders (
  id INT PRIMARY KEY,
  customer_id INT NOT NULL,
  amount NUMERIC(10, 2) NOT NULL,
  status VARCHAR(20) NOT NULL
);

INSERT INTO customers (id, name, email) VALUES
  (9001, 'Asha Iyer', 'asha@example.com'),
  (9002, 'Ravi Sharma', 'ravi@example.com'),
  (9003, 'Meena Nair', 'meena@example.com')
ON CONFLICT (id) DO NOTHING;

INSERT INTO customer_profiles (customer_id, phone, city) VALUES
  (9001, '9000000001', 'Chennai'),
  (9002, '9000000002', 'Mumbai'),
  (9003, '9000000003', 'Kochi')
ON CONFLICT (customer_id) DO NOTHING;

INSERT INTO orders (id, customer_id, amount, status) VALUES
  (9101, 9001, 1499.00, 'PAID'),
  (9102, 9001, 349.50, 'SHIPPED'),
  (9103, 9002, 2750.00, 'PAID'),
  (9104, 9003, 120.00, 'CANCELLED')
ON CONFLICT (id) DO NOTHING;

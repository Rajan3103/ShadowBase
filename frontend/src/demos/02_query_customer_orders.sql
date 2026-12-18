-- Demo 2: a typical query of the live application
-- Show: click Run. It reads customers.email, so a migration that removes email breaks it.
SELECT c.id, c.name, c.email, COUNT(o.id) AS orders, COALESCE(SUM(o.amount), 0) AS total
FROM customers c
LEFT JOIN orders o ON o.customer_id = c.id
GROUP BY c.id, c.name, c.email
ORDER BY total DESC;

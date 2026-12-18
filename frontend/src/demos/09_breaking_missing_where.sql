-- Demo 9: a classic mistake (no WHERE)
-- Show: Check Risk reports HIGH twice. The first line changes every order, the second
-- deletes every profile. In a sandbox this is harmless: run "Reset" to start again.
UPDATE orders SET status = 'CANCELLED';
DELETE FROM customer_profiles;

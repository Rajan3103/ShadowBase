-- Demo 6: a BREAKING migration that looks harmless
-- Show: Check Risk reports HIGH. No data is lost, but every live query that still says
-- "email" fails. Demo 7 makes the same change the safe way.
ALTER TABLE customers RENAME COLUMN email TO email_address;

-- Demo 5: a BREAKING migration (the main demo)
-- Show: Check Risk marks this CRITICAL, because live traffic still uses customers.email a lot.
-- Apply it while traffic is running: the Dashboard turns to "Breaking" and the error console
-- fills with: column "email" of relation "customers" does not exist.
ALTER TABLE customers DROP COLUMN email;

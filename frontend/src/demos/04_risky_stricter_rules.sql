-- Demo 4: a RISKY migration (stricter rules)
-- Show: Check Risk reports MEDIUM. It works on today's rows, but live inserts without an
-- email, or with a name longer than 60 characters, will start to fail.
ALTER TABLE customers ALTER COLUMN email SET NOT NULL;
ALTER TABLE customers ALTER COLUMN name TYPE VARCHAR(60);

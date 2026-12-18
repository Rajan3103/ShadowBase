-- Demo 3: a SAFE migration
-- Show: Check Risk reports only LOW. After Apply Migration, replayed traffic keeps working,
-- because old inserts may leave these columns out (one allows NULL, one has a DEFAULT).
ALTER TABLE customers ADD COLUMN nickname VARCHAR(50);
ALTER TABLE customers ADD COLUMN loyalty_points INT NOT NULL DEFAULT 0;

-- Demo 7: the same rename done SAFELY (step 1 of the Expand-Contract pattern)
-- Show: Check Risk reports only LOW. Old and new code both work, because both columns exist.
-- Next steps in a real project: make the application write and read email_address, copy the
-- remaining rows again, and remove the old column only when nothing uses it any more.
ALTER TABLE customers ADD COLUMN email_address VARCHAR(255);
UPDATE customers SET email_address = email WHERE email_address IS NULL;

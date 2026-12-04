INSERT INTO store (name, timezone, currency)
SELECT 'FreshLoop', 'Asia/Kolkata', 'INR'
WHERE NOT EXISTS (SELECT 1 FROM store);

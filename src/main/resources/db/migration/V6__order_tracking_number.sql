-- Store the parcel tracking number once per order, shared by its return items.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS tracking_number VARCHAR(80);

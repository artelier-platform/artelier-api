-- Shipping guide number recorded when an admin marks an order as shipped.
ALTER TABLE orders ADD COLUMN tracking_guide VARCHAR(50);

-- Seed data for local runs, executed after Hibernate creates the schema
-- (spring.jpa.defer-datasource-initialization=true).
--
-- The database is in-memory and rebuilt on every start, so plain inserts are safe here; they would
-- duplicate rows against a persistent file. Identities are omitted so H2 assigns 1..N in insertion
-- order, which the product rows below reference by category_id. created_at/updated_at are set
-- explicitly because this script bypasses the entity's @PrePersist callback.

insert into categories (name, description) values
    ('Hardware',    'Physical components and devices'),
    ('Software',    'Licences and downloadable products'),
    ('Accessories', 'Cables, adapters and peripherals');

insert into products (sku, name, description, price, quantity_in_stock, category_id, created_at, updated_at) values
    ('HW-0001', 'Mechanical Keyboard',   'Tenkeyless layout with hot-swappable switches',  89.99,  42, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('HW-0002', '27in 4K Monitor',       'IPS panel, 144Hz refresh rate',                 429.00,  15, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('HW-0003', 'USB-C Docking Station', 'Dual display output, 100W passthrough charging', 179.50,   8, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('SW-0001', 'IDE Licence (1 year)',  'Single-user subscription, includes updates',     149.00, 500, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('SW-0002', 'Database Server',       'Perpetual single-instance licence',             1299.00,   3, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('AC-0001', 'USB-C Cable 2m',        'Braided, 240W rated',                             19.99, 240, 3, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('AC-0002', 'Laptop Stand',          'Aluminium, adjustable height',                    45.00,  60, 3, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

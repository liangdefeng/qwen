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

insert into products (name, description, price, quantity_in_stock, category_id, created_at, updated_at) values
    ('Mechanical Keyboard',   'Tenkeyless layout with hot-swappable switches',  89.99,  42, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('27in 4K Monitor',       'IPS panel, 144Hz refresh rate',                 429.00,  15, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('USB-C Docking Station', 'Dual display output, 100W passthrough charging', 179.50,   8, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('IDE Licence (1 year)',  'Single-user subscription, includes updates',     149.00, 500, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('Database Server',       'Perpetual single-instance licence',             1299.00,   3, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('USB-C Cable 2m',        'Braided, 240W rated',                             19.99, 240, 3, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('Laptop Stand',          'Aluminium, adjustable height',                    45.00,  60, 3, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- A product carries one or more SKUs. Most have a single code; the keyboard and the docking
-- station also carry an alternate, so the seed data exercises the one-to-many instead of leaving
-- it indistinguishable from a one-to-one. product_id is selected by name rather than by number,
-- so this does not depend on the order H2 assigns identities in and runs unchanged on PostgreSQL.
insert into product_skus (code, product_id) select 'HW-0001',    id from products where name = 'Mechanical Keyboard';
insert into product_skus (code, product_id) select 'HW-0001-B',  id from products where name = 'Mechanical Keyboard';
insert into product_skus (code, product_id) select 'HW-0002',    id from products where name = '27in 4K Monitor';
insert into product_skus (code, product_id) select 'HW-0003',    id from products where name = 'USB-C Docking Station';
insert into product_skus (code, product_id) select 'HW-0003-EU', id from products where name = 'USB-C Docking Station';
insert into product_skus (code, product_id) select 'SW-0001',    id from products where name = 'IDE Licence (1 year)';
insert into product_skus (code, product_id) select 'SW-0002',    id from products where name = 'Database Server';
insert into product_skus (code, product_id) select 'AC-0001',    id from products where name = 'USB-C Cable 2m';
insert into product_skus (code, product_id) select 'AC-0002',    id from products where name = 'Laptop Stand';

-- Customers, who orders are placed for. Email is the natural key, so these are distinct; two
-- customers may share a name, which is why name is not the unique column.
insert into customers (name, email, shipping_address) values
    ('Ada Lovelace', 'ada@example.com',   '12 Analytical Way, London'),
    ('Grace Hopper', 'grace@example.com', '1 Mark Yard, New York'),
    ('Alan Turing',  'alan@example.com',  '3 Enigma Close, Manchester');

-- Orders and their lines. The numeric customer_id and product_id below rest on the same
-- insertion-order identity assumption the product rows make about categories (see the header):
-- customers are 1 Ada, 2 Grace, 3 Alan; products are 1 Keyboard, 2 Monitor, 3 Dock, 4 IDE,
-- 5 Database Server, 6 USB-C Cable, 7 Laptop Stand.
--
-- unit_price is a snapshot of the product's price and status is stored as the enum name. Note that
-- seeding an order does NOT re-run the stock decrement that placing one through the API performs,
-- so the quantity_in_stock figures above are taken as already current and these rows are history
-- rather than an input to inventory.
insert into orders (customer_id, status, created_at, updated_at) values
    (1, 'PAID',    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (2, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (3, 'SHIPPED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

insert into order_items (order_id, product_id, quantity, unit_price) values
    (1, 1, 2,  89.99),
    (1, 6, 3,  19.99),
    (2, 2, 1, 429.00),
    (3, 7, 1,  45.00),
    (3, 6, 2,  19.99);

-- Access control seed data.
--
-- Permission names are the authority strings SecurityConfig matches requests against; the two lists
-- must stay in step. Join-table rows are selected by name rather than by numeric id, so this script
-- does not depend on the order H2 happens to assign identities in and would run unchanged against
-- PostgreSQL.

insert into permissions (name, description) values
    ('category:read',    'List and fetch categories'),
    ('category:write',   'Create, update and delete categories'),
    ('product:read',     'List and fetch products'),
    ('product:write',    'Create, update and delete products'),
    ('customer:read',    'List and fetch customers'),
    ('customer:write',   'Create, update and delete customers'),
    ('order:read',       'List and fetch orders'),
    ('order:write',      'Place orders, move them between states, and delete cancelled ones'),
    ('permission:read',  'List and fetch permissions'),
    ('permission:write', 'Create, update and delete permissions'),
    ('group:read',       'List and fetch groups'),
    ('group:write',      'Create, update and delete groups'),
    ('role:read',        'List and fetch roles'),
    ('role:write',       'Create, update and delete roles'),
    ('user:read',        'List and fetch users'),
    ('user:write',       'Create, update and delete users');

insert into roles (name, description) values
    ('ADMIN',            'Unrestricted access, including user and role administration'),
    ('CATALOGUE_EDITOR', 'Maintains the catalogue, its customers and their orders, but cannot administer accounts'),
    ('READER',           'Read-only access to the catalogue, its customers and their orders');

insert into role_permissions (role_id, permission_id)
    select r.id, p.id from roles r cross join permissions p where r.name = 'ADMIN';

insert into role_permissions (role_id, permission_id)
    select r.id, p.id from roles r join permissions p
        on p.name in ('category:read', 'category:write', 'product:read', 'product:write',
                      'customer:read', 'customer:write', 'order:read', 'order:write')
    where r.name = 'CATALOGUE_EDITOR';

insert into role_permissions (role_id, permission_id)
    select r.id, p.id from roles r join permissions p
        on p.name in ('category:read', 'product:read', 'customer:read', 'order:read')
    where r.name = 'READER';

-- Groups bundle roles. READER appears in all three and ADMIN in one, so the seed data exercises
-- both directions of the many-to-many: a group holding several roles, and a role in several groups.
insert into groups (name, description) values
    ('CATALOGUE_TEAM', 'Everyone who works on the catalogue'),
    ('AUDITORS',       'Read-only reviewers'),
    ('SUPERVISORS',    'Senior staff with administrative access');

insert into group_roles (group_id, role_id)
    select g.id, r.id from groups g join roles r
        on r.name in ('CATALOGUE_EDITOR', 'READER')
    where g.name = 'CATALOGUE_TEAM';

insert into group_roles (group_id, role_id)
    select g.id, r.id from groups g join roles r on r.name = 'READER'
    where g.name = 'AUDITORS';

insert into group_roles (group_id, role_id)
    select g.id, r.id from groups g join roles r
        on r.name in ('ADMIN', 'READER')
    where g.name = 'SUPERVISORS';

-- password_hash holds BCrypt output. The plaintext for these development accounts is
-- admin/admin-password, editor/editor-password and viewer/viewer-password. Rotate or delete them
-- before this configuration reaches anywhere that matters.
--
-- ui-service is not a person: it is the account the Vaadin UI authenticates with when it calls this
-- application's own REST API (see app.api.* in application.yml). Its password,
-- ui-service-password, is committed just like the others and needs rotating just as much.
insert into users (username, password_hash, enabled, created_at, updated_at) values
    ('admin',      '$2a$10$oBiBDkaC4Sh26Sw8GHuhgejeltQah5sE0dSF5MK2.xQfcHBPwMYxS', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('editor',     '$2a$10$40lQGdkAkXpI2iHswIALE.OD56VhIBQCV6RpBybOB16I13xoirKB2', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('viewer',     '$2a$10$yzGkK3OzpUaCduamxU8wVeeiaXTdLktcdWtcVP7UsEV64g8vR1oAq', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('ui-service', '$2a$10$cIla20293iBDEaReOX1wV.Z..8gHSQQSKqImk7t8Zjy6IgmegHzpm', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

insert into user_roles (user_id, role_id)
    select u.id, r.id from users u join roles r on r.name = 'ADMIN' where u.username in ('admin', 'ui-service');

insert into user_roles (user_id, role_id)
    select u.id, r.id from users u join roles r on r.name = 'CATALOGUE_EDITOR' where u.username = 'editor';

insert into user_roles (user_id, role_id)
    select u.id, r.id from users u join roles r on r.name = 'READER' where u.username = 'viewer';

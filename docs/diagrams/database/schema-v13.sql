-- Structure of an empty Cella shop, database version 13. Documentation only: Java migrations create the real one.

CREATE TABLE audit_log (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    device_id TEXT NOT NULL,
    performed_by TEXT NOT NULL CHECK(length(trim(performed_by)) > 0),
    action TEXT NOT NULL CHECK(length(trim(action)) > 0),
    target_table TEXT NOT NULL CHECK(length(trim(target_table)) > 0),
    target_id TEXT NOT NULL CHECK(length(trim(target_id)) > 0),
    event_id TEXT NOT NULL UNIQUE,
    reason TEXT NOT NULL CHECK(length(trim(reason)) > 0),
    old_value TEXT NOT NULL CHECK(length(trim(old_value)) > 0),
    new_value TEXT NOT NULL CHECK(length(trim(new_value)) > 0),
    created_at TEXT NOT NULL,
    FOREIGN KEY (shop_id, target_id, event_id) REFERENCES sale_events(shop_id, sale_id, id) ON DELETE RESTRICT
);

CREATE TABLE customers (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    name TEXT NOT NULL CHECK(length(trim(name)) > 0),
    phone TEXT CHECK(phone IS NULL OR length(trim(phone)) > 0),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    version INTEGER NOT NULL CHECK(version >= 1),
    UNIQUE(shop_id, id)
);

CREATE TABLE debt_payments (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    customer_id TEXT NOT NULL,
    amount INTEGER NOT NULL CHECK(typeof(amount) = 'integer' AND amount > 0),
    method TEXT NOT NULL CHECK(method IN ('cash', 'momo')),
    momo_reference TEXT CHECK(momo_reference IS NULL OR length(trim(momo_reference)) > 0),
    device_id TEXT NOT NULL,
    performed_by TEXT NOT NULL,
    created_at TEXT NOT NULL,
    CHECK((method = 'cash' AND momo_reference IS NULL)
       OR (method = 'momo' AND momo_reference IS NOT NULL)),
    FOREIGN KEY(shop_id, customer_id) REFERENCES customers(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE product_families (
    id TEXT PRIMARY KEY NOT NULL, shop_id TEXT NOT NULL,
    name TEXT NOT NULL CHECK(length(trim(name)) > 0), category TEXT,
    created_at TEXT NOT NULL, UNIQUE(shop_id, id)
);

CREATE TABLE product_import_operations (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    content_hash TEXT NOT NULL CHECK(length(content_hash) > 0),
    total_selected INTEGER NOT NULL CHECK(total_selected >= 0),
    created_at TEXT NOT NULL
);

CREATE TABLE product_import_rows (
    operation_id TEXT NOT NULL,
    row_number INTEGER NOT NULL CHECK(row_number >= 1),
    shop_id TEXT NOT NULL,
    product_id TEXT NOT NULL,
    row_hash TEXT NOT NULL CHECK(length(row_hash) > 0),
    created_at TEXT NOT NULL,
    PRIMARY KEY(operation_id, row_number),
    FOREIGN KEY(operation_id) REFERENCES product_import_operations(id) ON DELETE CASCADE,
    FOREIGN KEY(shop_id, product_id) REFERENCES products(shop_id, id) ON DELETE CASCADE
);

CREATE TABLE product_photos (
    shop_id TEXT NOT NULL,
    product_id TEXT NOT NULL PRIMARY KEY,
    relative_path TEXT NOT NULL CHECK(length(trim(relative_path)) > 0),
    thumbnail_path TEXT NOT NULL CHECK(length(trim(thumbnail_path)) > 0),
    content_type TEXT NOT NULL CHECK(content_type IN ('image/jpeg', 'image/png')),
    file_size INTEGER NOT NULL CHECK(file_size > 0),
    width INTEGER NOT NULL CHECK(width > 0),
    height INTEGER NOT NULL CHECK(height > 0),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    FOREIGN KEY(shop_id, product_id) REFERENCES products(shop_id, id) ON DELETE CASCADE
);

CREATE TABLE product_reference_sequences (
    shop_id TEXT PRIMARY KEY NOT NULL,
    last_value INTEGER NOT NULL CHECK(typeof(last_value)='integer' AND last_value>=0)
);

CREATE TABLE product_specifications (
    product_id TEXT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    name TEXT NOT NULL CHECK(length(trim(name)) > 0),
    value TEXT NOT NULL CHECK(length(trim(value)) > 0),
    PRIMARY KEY (product_id, name)
);

CREATE TABLE "products" (
    id TEXT PRIMARY KEY NOT NULL, shop_id TEXT NOT NULL,
    name TEXT NOT NULL CHECK(length(trim(name)) > 0),
    unit_price INTEGER NOT NULL CHECK(typeof(unit_price)='integer' AND unit_price>=0),
    created_at TEXT NOT NULL, updated_at TEXT NOT NULL,
    version INTEGER NOT NULL CHECK(version>=1), model_reference TEXT,
    cost_price INTEGER CHECK(cost_price IS NULL OR (typeof(cost_price)='integer' AND cost_price>=0)),
    category TEXT, unit TEXT NOT NULL DEFAULT 'piece' CHECK(unit IN ('piece','kg','litre','bag')),
    current_stock_milli INTEGER NOT NULL DEFAULT 0 CHECK(typeof(current_stock_milli)='integer'),
    min_stock_milli INTEGER NOT NULL DEFAULT 0 CHECK(typeof(min_stock_milli)='integer' AND min_stock_milli>=0),
    family_id TEXT, reference TEXT NOT NULL CHECK(length(reference)>0), archived_at TEXT CHECK(archived_at IS NULL OR current_stock_milli = 0),
    UNIQUE(shop_id, reference),
    FOREIGN KEY(shop_id, family_id) REFERENCES product_families(shop_id,id) ON DELETE RESTRICT
);

CREATE TABLE purchase_items (
    purchase_id TEXT NOT NULL,
    line INTEGER NOT NULL CHECK(line >= 1),
    shop_id TEXT NOT NULL,
    product_id TEXT NOT NULL,
    product_reference TEXT,
    product_name TEXT NOT NULL,
    unit TEXT NOT NULL,
    quantity_milli INTEGER NOT NULL CHECK(typeof(quantity_milli) = 'integer' AND quantity_milli > 0),
    unit_cost INTEGER NOT NULL CHECK(typeof(unit_cost) = 'integer' AND unit_cost >= 0),
    subtotal INTEGER NOT NULL CHECK(typeof(subtotal) = 'integer' AND subtotal >= 0),
    movement_id TEXT NOT NULL UNIQUE REFERENCES stock_movements(id) ON DELETE RESTRICT,
    PRIMARY KEY(purchase_id, line),
    FOREIGN KEY(shop_id, purchase_id) REFERENCES purchases(shop_id, id) ON DELETE RESTRICT,
    FOREIGN KEY(shop_id, product_id) REFERENCES products(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE purchases (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    supplier_id TEXT NOT NULL,
    reference TEXT CHECK(reference IS NULL OR length(trim(reference)) > 0),
    total_amount INTEGER NOT NULL CHECK(typeof(total_amount) = 'integer' AND total_amount >= 0),
    device_id TEXT NOT NULL,
    performed_by TEXT,
    created_at TEXT NOT NULL,
    UNIQUE(shop_id, id),
    FOREIGN KEY(shop_id, supplier_id) REFERENCES suppliers(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE sale_events (
    id TEXT PRIMARY KEY NOT NULL,
    sale_id TEXT NOT NULL,
    shop_id TEXT NOT NULL,
    device_id TEXT NOT NULL,
    type TEXT NOT NULL CHECK(type IN ('created', 'voided')),
    performed_by TEXT CHECK(performed_by IS NULL OR length(trim(performed_by)) > 0),
    reason TEXT NOT NULL CHECK(length(trim(reason)) > 0),
    created_at TEXT NOT NULL,
    CHECK(type != 'voided' OR performed_by IS NOT NULL),
    UNIQUE(sale_id, type),
    UNIQUE(shop_id, sale_id, id),
    FOREIGN KEY (shop_id, sale_id) REFERENCES sales(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE "sale_items" (
    id TEXT PRIMARY KEY NOT NULL,
    sale_id TEXT NOT NULL REFERENCES sales(id) ON DELETE RESTRICT,
    product_id TEXT NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    product_reference TEXT NOT NULL CHECK(length(trim(product_reference)) > 0),
    product_name TEXT NOT NULL,
    unit TEXT NOT NULL,
    quantity_milli INTEGER NOT NULL CHECK(quantity_milli > 0),
    unit_price INTEGER NOT NULL CHECK(unit_price >= 0),
    subtotal INTEGER NOT NULL CHECK(subtotal >= 0)
);

CREATE TABLE sale_payments (
    sale_id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    customer_id TEXT,
    momo_reference TEXT CHECK(momo_reference IS NULL OR length(trim(momo_reference)) > 0),
    legacy_details_missing INTEGER NOT NULL DEFAULT 0 CHECK(legacy_details_missing IN (0, 1)),
    CHECK(customer_id IS NULL OR momo_reference IS NULL),
    CHECK(legacy_details_missing = 0 OR (customer_id IS NULL AND momo_reference IS NULL)),
    FOREIGN KEY(shop_id, sale_id) REFERENCES sales(shop_id, id) ON DELETE RESTRICT,
    FOREIGN KEY(shop_id, customer_id) REFERENCES customers(shop_id, id) ON DELETE RESTRICT
);

CREATE TABLE sale_void_items (
    sale_item_id TEXT PRIMARY KEY NOT NULL,
    void_event_id TEXT NOT NULL,
    shop_id TEXT NOT NULL,
    sale_id TEXT NOT NULL,
    product_id TEXT NOT NULL,
    stock_movement_id TEXT NOT NULL UNIQUE,
    quantity_milli INTEGER NOT NULL CHECK(typeof(quantity_milli) = 'integer' AND quantity_milli > 0),
    FOREIGN KEY (shop_id, sale_id, void_event_id) REFERENCES sale_events(shop_id, sale_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (sale_id, sale_item_id, product_id) REFERENCES sale_items(sale_id, id, product_id) ON DELETE RESTRICT,
    FOREIGN KEY (shop_id, product_id, stock_movement_id) REFERENCES stock_movements(shop_id, product_id, id) ON DELETE RESTRICT
);

CREATE TABLE sales (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    receipt_number TEXT NOT NULL CHECK(length(trim(receipt_number)) > 0),
    device_id TEXT NOT NULL,
    payment_method TEXT NOT NULL CHECK(payment_method IN ('cash', 'momo', 'credit')),
    total_amount INTEGER NOT NULL CHECK(total_amount >= 0),
    created_at TEXT NOT NULL
);

CREATE TABLE staff (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    name TEXT NOT NULL CHECK(length(trim(name)) > 0),
    role TEXT NOT NULL CHECK(role IN ('owner', 'cashier')),
    pin_hash TEXT NOT NULL,
    recovery_hash TEXT,
    active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0, 1)),
    failed_attempts INTEGER NOT NULL DEFAULT 0 CHECK(failed_attempts >= 0),
    locked_until TEXT,
    created_at TEXT NOT NULL,
    CHECK((role = 'owner') = (recovery_hash IS NOT NULL)),
    CHECK(role != 'owner' OR active = 1)
);

CREATE TABLE "stock_movements" (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    product_id TEXT NOT NULL REFERENCES products(id),
    device_id TEXT NOT NULL,
    type TEXT NOT NULL CHECK(type IN ('delivery', 'adjustment', 'sale', 'void')),
    quantity_milli INTEGER NOT NULL CHECK(typeof(quantity_milli) = 'integer' AND quantity_milli != 0),
    reason TEXT NOT NULL CHECK(length(trim(reason)) > 0),
    created_at TEXT NOT NULL, performed_by TEXT,
    CHECK((type != 'delivery' AND type != 'void') OR quantity_milli > 0),
    CHECK(type != 'sale' OR quantity_milli < 0)
);

CREATE TABLE suppliers (
    id TEXT PRIMARY KEY NOT NULL,
    shop_id TEXT NOT NULL,
    name TEXT NOT NULL CHECK(length(trim(name)) > 0),
    phone TEXT CHECK(phone IS NULL OR length(trim(phone)) > 0),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    version INTEGER NOT NULL CHECK(version >= 1),
    UNIQUE(shop_id, id)
);

CREATE INDEX audit_log_shop_target ON audit_log(shop_id, target_table, target_id, created_at, id);

CREATE INDEX customers_shop_name ON customers(shop_id, name, id);

CREATE INDEX customers_shop_phone ON customers(shop_id, phone);

CREATE INDEX debt_payments_customer_created ON debt_payments(shop_id, customer_id, created_at, id);

CREATE INDEX families_shop ON product_families(shop_id, name);

CREATE INDEX product_import_operations_shop ON product_import_operations(shop_id, created_at);

CREATE INDEX product_import_rows_hash ON product_import_rows(shop_id, row_hash);

CREATE INDEX product_import_rows_product ON product_import_rows(shop_id, product_id);

CREATE INDEX product_photos_shop ON product_photos(shop_id);

CREATE INDEX products_family ON products(shop_id,family_id);

CREATE INDEX products_shop_id ON products(shop_id);

CREATE UNIQUE INDEX products_shop_id_id ON products(shop_id, id);

CREATE INDEX purchases_supplier_created ON purchases(shop_id, supplier_id, created_at, id);

CREATE INDEX sale_events_shop_sale_created ON sale_events(shop_id, sale_id, created_at, id);

CREATE INDEX sale_items_sale ON sale_items(sale_id);

CREATE UNIQUE INDEX sale_items_sale_product_id ON sale_items(sale_id, id, product_id);

CREATE INDEX sale_payments_customer ON sale_payments(shop_id, customer_id);

CREATE INDEX sale_void_items_sale ON sale_void_items(shop_id, sale_id);

CREATE INDEX sales_shop_created ON sales(shop_id, created_at, id);

CREATE UNIQUE INDEX sales_shop_id_id ON sales(shop_id, id);

CREATE UNIQUE INDEX staff_one_owner ON staff(shop_id) WHERE role = 'owner';

CREATE INDEX staff_shop ON staff(shop_id);

CREATE INDEX stock_movements_product ON stock_movements(shop_id, product_id, created_at, id);

CREATE UNIQUE INDEX stock_movements_shop_product_id ON stock_movements(shop_id, product_id, id);

CREATE TRIGGER audit_log_no_delete BEFORE DELETE ON audit_log BEGIN SELECT RAISE(ABORT, 'Audit log is append-only'); END;

CREATE TRIGGER audit_log_no_update BEFORE UPDATE ON audit_log BEGIN SELECT RAISE(ABORT, 'Audit log is append-only'); END;

CREATE TRIGGER debt_payments_no_delete BEFORE DELETE ON debt_payments BEGIN SELECT RAISE(ABORT, 'Debt payments are append-only'); END;

CREATE TRIGGER debt_payments_no_update BEFORE UPDATE ON debt_payments BEGIN SELECT RAISE(ABORT, 'Debt payments are append-only'); END;

CREATE TRIGGER purchase_items_no_delete BEFORE DELETE ON purchase_items BEGIN SELECT RAISE(ABORT, 'Purchases are append-only'); END;

CREATE TRIGGER purchase_items_no_update BEFORE UPDATE ON purchase_items BEGIN SELECT RAISE(ABORT, 'Purchases are append-only'); END;

CREATE TRIGGER purchases_no_delete BEFORE DELETE ON purchases BEGIN SELECT RAISE(ABORT, 'Purchases are append-only'); END;

CREATE TRIGGER purchases_no_update BEFORE UPDATE ON purchases BEGIN SELECT RAISE(ABORT, 'Purchases are append-only'); END;

CREATE TRIGGER sale_events_no_delete BEFORE DELETE ON sale_events BEGIN SELECT RAISE(ABORT, 'Sale events are append-only'); END;

CREATE TRIGGER sale_events_no_update BEFORE UPDATE ON sale_events BEGIN SELECT RAISE(ABORT, 'Sale events are append-only'); END;

CREATE TRIGGER sale_items_no_delete BEFORE DELETE ON sale_items BEGIN SELECT RAISE(ABORT, 'Sale items are append-only'); END;

CREATE TRIGGER sale_items_no_update BEFORE UPDATE ON sale_items BEGIN SELECT RAISE(ABORT, 'Sale items are append-only'); END;

CREATE TRIGGER sale_payments_no_delete BEFORE DELETE ON sale_payments BEGIN SELECT RAISE(ABORT, 'Sale payments are append-only'); END;

CREATE TRIGGER sale_payments_no_update BEFORE UPDATE ON sale_payments BEGIN SELECT RAISE(ABORT, 'Sale payments are append-only'); END;

CREATE TRIGGER sale_payments_validate_method BEFORE INSERT ON sale_payments
WHEN NEW.legacy_details_missing != 0 OR NOT EXISTS (
    SELECT 1 FROM sales s
    WHERE s.shop_id = NEW.shop_id AND s.id = NEW.sale_id
      AND ((s.payment_method = 'cash' AND NEW.customer_id IS NULL AND NEW.momo_reference IS NULL)
        OR (s.payment_method = 'momo' AND NEW.customer_id IS NULL AND NEW.momo_reference IS NOT NULL)
        OR (s.payment_method = 'credit' AND NEW.customer_id IS NOT NULL AND NEW.momo_reference IS NULL))
)
BEGIN SELECT RAISE(ABORT, 'Sale payment details do not match payment method'); END;

CREATE TRIGGER sale_void_items_no_delete BEFORE DELETE ON sale_void_items BEGIN SELECT RAISE(ABORT, 'Sale void items are append-only'); END;

CREATE TRIGGER sale_void_items_no_update BEFORE UPDATE ON sale_void_items BEGIN SELECT RAISE(ABORT, 'Sale void items are append-only'); END;

CREATE TRIGGER sales_no_delete BEFORE DELETE ON sales BEGIN SELECT RAISE(ABORT, 'Sales are append-only'); END;

CREATE TRIGGER sales_no_update BEFORE UPDATE ON sales BEGIN SELECT RAISE(ABORT, 'Sales are append-only'); END;

CREATE TRIGGER staff_no_delete BEFORE DELETE ON staff BEGIN SELECT RAISE(ABORT, 'Staff are deactivated, never deleted'); END;

CREATE TRIGGER stock_movements_no_delete BEFORE DELETE ON stock_movements BEGIN SELECT RAISE(ABORT, 'Stock movements are append-only'); END;

CREATE TRIGGER stock_movements_no_update BEFORE UPDATE ON stock_movements BEGIN SELECT RAISE(ABORT, 'Stock movements are append-only'); END;

-- Cella in MySQL 8.0.16 or later. Money is a whole number of FCFA; quantities are thousandths (1.5 kg = 1500).
-- Dates are stored in UTC. Parents come before children, because of the foreign keys.

CREATE TABLE IF NOT EXISTS customers (
    id         CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id    CHAR(36)     NOT NULL,
    name       VARCHAR(255) NOT NULL,
    phone      VARCHAR(100),
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    version    INT          NOT NULL CHECK (version >= 1),
    UNIQUE KEY customers_shop_id_id (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS product_families (
    id         CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id    CHAR(36)     NOT NULL,
    name       VARCHAR(255) NOT NULL,
    category   VARCHAR(255),
    created_at DATETIME(6)  NOT NULL,
    UNIQUE KEY families_shop_id_id (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS products (
    id                  CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id             CHAR(36)     NOT NULL,
    family_id           CHAR(36),
    reference           VARCHAR(100) NOT NULL,
    name                VARCHAR(255) NOT NULL,
    model_reference     VARCHAR(255),
    category            VARCHAR(255),
    unit                VARCHAR(10)  NOT NULL CHECK (unit IN ('piece', 'kg', 'litre', 'bag')),
    unit_price          BIGINT       NOT NULL CHECK (unit_price >= 0),
    cost_price          BIGINT       CHECK (cost_price >= 0),
    current_stock_milli BIGINT       NOT NULL,
    min_stock_milli     BIGINT       NOT NULL CHECK (min_stock_milli >= 0),
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    archived_at         DATETIME(6),
    version             INT          NOT NULL CHECK (version >= 1),
    UNIQUE KEY products_shop_reference (shop_id, reference),
    UNIQUE KEY products_shop_id_id (shop_id, id),
    CONSTRAINT products_family FOREIGN KEY (shop_id, family_id) REFERENCES product_families (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS product_specifications (
    product_id CHAR(36)     NOT NULL,
    name       VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    value      TEXT         NOT NULL,
    PRIMARY KEY (product_id, name),
    CONSTRAINT specifications_product FOREIGN KEY (product_id) REFERENCES products (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- The PIN codes and the recovery code stay on the shop's computer: they are never copied.
CREATE TABLE IF NOT EXISTS staff (
    id         CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id    CHAR(36)     NOT NULL,
    name       VARCHAR(255) NOT NULL,
    role       VARCHAR(10)  NOT NULL CHECK (role IN ('owner', 'cashier')),
    active     TINYINT      NOT NULL CHECK (active IN (0, 1)),
    created_at DATETIME(6)  NOT NULL,
    KEY staff_shop (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sales (
    id             CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id        CHAR(36)     NOT NULL,
    receipt_number VARCHAR(100) NOT NULL,
    device_id      CHAR(36)     NOT NULL,
    payment_method VARCHAR(10)  NOT NULL CHECK (payment_method IN ('cash', 'momo', 'credit')),
    total_amount   BIGINT       NOT NULL CHECK (total_amount >= 0),
    created_at     DATETIME(6)  NOT NULL,
    UNIQUE KEY sales_shop_id_id (shop_id, id),
    KEY sales_shop_created (shop_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sale_items (
    id                CHAR(36)     NOT NULL PRIMARY KEY,
    sale_id           CHAR(36)     NOT NULL,
    product_id        CHAR(36)     NOT NULL,
    product_reference VARCHAR(100) NOT NULL,
    product_name      VARCHAR(255) NOT NULL,
    unit              VARCHAR(10)  NOT NULL,
    quantity_milli    BIGINT       NOT NULL CHECK (quantity_milli > 0),
    unit_price        BIGINT       NOT NULL CHECK (unit_price >= 0),
    subtotal          BIGINT       NOT NULL CHECK (subtotal >= 0),
    UNIQUE KEY sale_items_sale_product (sale_id, id, product_id),
    CONSTRAINT sale_items_sale FOREIGN KEY (sale_id) REFERENCES sales (id),
    CONSTRAINT sale_items_product FOREIGN KEY (product_id) REFERENCES products (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sale_payments (
    sale_id                CHAR(36) NOT NULL PRIMARY KEY,
    shop_id                CHAR(36) NOT NULL,
    customer_id            CHAR(36),
    momo_reference         VARCHAR(255),
    legacy_details_missing TINYINT  NOT NULL CHECK (legacy_details_missing IN (0, 1)),
    CONSTRAINT payment_has_one_kind CHECK (customer_id IS NULL OR momo_reference IS NULL),
    CONSTRAINT payments_sale FOREIGN KEY (shop_id, sale_id) REFERENCES sales (shop_id, id),
    CONSTRAINT payments_customer FOREIGN KEY (shop_id, customer_id) REFERENCES customers (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sale_events (
    id           CHAR(36)    NOT NULL PRIMARY KEY,
    sale_id      CHAR(36)    NOT NULL,
    shop_id      CHAR(36)    NOT NULL,
    device_id    CHAR(36)    NOT NULL,
    type         VARCHAR(10) NOT NULL CHECK (type IN ('created', 'voided')),
    performed_by VARCHAR(255),
    reason       TEXT        NOT NULL,
    created_at   DATETIME(6) NOT NULL,
    UNIQUE KEY sale_events_once (sale_id, type),
    UNIQUE KEY sale_events_shop_sale (shop_id, sale_id, id),
    CONSTRAINT events_sale FOREIGN KEY (shop_id, sale_id) REFERENCES sales (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS stock_movements (
    id             CHAR(36)    NOT NULL PRIMARY KEY,
    shop_id        CHAR(36)    NOT NULL,
    product_id     CHAR(36)    NOT NULL,
    device_id      CHAR(36)    NOT NULL,
    type           VARCHAR(12) NOT NULL CHECK (type IN ('delivery', 'adjustment', 'sale', 'void')),
    quantity_milli BIGINT      NOT NULL CHECK (quantity_milli <> 0),
    reason         TEXT        NOT NULL,
    performed_by   VARCHAR(255),
    created_at     DATETIME(6) NOT NULL,
    UNIQUE KEY movements_shop_product (shop_id, product_id, id),
    CONSTRAINT movements_product FOREIGN KEY (product_id) REFERENCES products (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sale_void_items (
    sale_item_id      CHAR(36) NOT NULL PRIMARY KEY,
    void_event_id     CHAR(36) NOT NULL,
    shop_id           CHAR(36) NOT NULL,
    sale_id           CHAR(36) NOT NULL,
    product_id        CHAR(36) NOT NULL,
    stock_movement_id CHAR(36) NOT NULL UNIQUE,
    quantity_milli    BIGINT   NOT NULL CHECK (quantity_milli > 0),
    CONSTRAINT void_items_event FOREIGN KEY (shop_id, sale_id, void_event_id)
        REFERENCES sale_events (shop_id, sale_id, id),
    CONSTRAINT void_items_line FOREIGN KEY (sale_id, sale_item_id, product_id)
        REFERENCES sale_items (sale_id, id, product_id),
    CONSTRAINT void_items_movement FOREIGN KEY (shop_id, product_id, stock_movement_id)
        REFERENCES stock_movements (shop_id, product_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS debt_payments (
    id             CHAR(36)    NOT NULL PRIMARY KEY,
    shop_id        CHAR(36)    NOT NULL,
    customer_id    CHAR(36)    NOT NULL,
    amount         BIGINT      NOT NULL CHECK (amount > 0),
    method         VARCHAR(10) NOT NULL CHECK (method IN ('cash', 'momo')),
    momo_reference VARCHAR(255),
    device_id      CHAR(36)    NOT NULL,
    performed_by   VARCHAR(255) NOT NULL,
    created_at     DATETIME(6) NOT NULL,
    CONSTRAINT debt_payment_reference CHECK ((method = 'cash') = (momo_reference IS NULL)),
    CONSTRAINT debt_payments_customer FOREIGN KEY (shop_id, customer_id) REFERENCES customers (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS suppliers (
    id         CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id    CHAR(36)     NOT NULL,
    name       VARCHAR(255) NOT NULL,
    phone      VARCHAR(100),
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    version    INT          NOT NULL CHECK (version >= 1),
    UNIQUE KEY suppliers_shop_id_id (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS purchases (
    id           CHAR(36)    NOT NULL PRIMARY KEY,
    shop_id      CHAR(36)    NOT NULL,
    supplier_id  CHAR(36)    NOT NULL,
    reference    VARCHAR(255),
    total_amount BIGINT      NOT NULL CHECK (total_amount >= 0),
    device_id    CHAR(36)    NOT NULL,
    performed_by VARCHAR(255),
    created_at   DATETIME(6) NOT NULL,
    UNIQUE KEY purchases_shop_id_id (shop_id, id),
    CONSTRAINT purchases_supplier FOREIGN KEY (shop_id, supplier_id) REFERENCES suppliers (shop_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS purchase_items (
    purchase_id       CHAR(36)     NOT NULL,
    line              INT          NOT NULL CHECK (line >= 1),
    shop_id           CHAR(36)     NOT NULL,
    product_id        CHAR(36)     NOT NULL,
    product_reference VARCHAR(100),
    product_name      VARCHAR(255) NOT NULL,
    unit              VARCHAR(10)  NOT NULL,
    quantity_milli    BIGINT       NOT NULL CHECK (quantity_milli > 0),
    unit_cost         BIGINT       NOT NULL CHECK (unit_cost >= 0),
    subtotal          BIGINT       NOT NULL CHECK (subtotal >= 0),
    movement_id       CHAR(36)     NOT NULL UNIQUE,
    PRIMARY KEY (purchase_id, line),
    CONSTRAINT purchase_items_purchase FOREIGN KEY (shop_id, purchase_id) REFERENCES purchases (shop_id, id),
    CONSTRAINT purchase_items_product FOREIGN KEY (shop_id, product_id) REFERENCES products (shop_id, id),
    CONSTRAINT purchase_items_movement FOREIGN KEY (movement_id) REFERENCES stock_movements (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS audit_log (
    id           CHAR(36)     NOT NULL PRIMARY KEY,
    shop_id      CHAR(36)     NOT NULL,
    device_id    CHAR(36)     NOT NULL,
    performed_by VARCHAR(255) NOT NULL,
    action       VARCHAR(100) NOT NULL,
    target_table VARCHAR(100) NOT NULL,
    target_id    CHAR(36)     NOT NULL,
    event_id     CHAR(36)     NOT NULL UNIQUE,
    reason       TEXT         NOT NULL,
    old_value    LONGTEXT     NOT NULL,
    new_value    LONGTEXT     NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    CONSTRAINT audit_event FOREIGN KEY (shop_id, target_id, event_id) REFERENCES sale_events (shop_id, sale_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

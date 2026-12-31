# Database ER diagram: SQLite version 13

**Scope:** All 20 tables of a shop, read from a real database. Snapshot: `main`, 31 December 2026, database version 13.

```mermaid
erDiagram
    customers |o--o{ sale_payments : "customer_id"
    customers ||--o{ debt_payments : "customer_id"
    product_families |o--o{ products : "family_id"
    product_import_operations ||--o{ product_import_rows : "operation_id"
    products ||--o{ product_import_rows : "product_id"
    products ||--o{ product_specifications : "product_id"
    products ||--o{ purchase_items : "product_id"
    products ||--o{ sale_items : "product_id"
    products ||--o{ stock_movements : "product_id"
    products ||--o| product_photos : "product_id"
    purchases ||--o{ purchase_items : "purchase_id"
    sale_events ||--o{ sale_void_items : "void_event_id"
    sale_events ||--o| audit_log : "target_id"
    sale_items ||--o| sale_void_items : "sale_item_id"
    sales ||--o{ sale_events : "sale_id"
    sales ||--o{ sale_items : "sale_id"
    sales ||--o| sale_payments : "sale_id"
    stock_movements ||--o| purchase_items : "movement_id"
    stock_movements ||--o| sale_void_items : "stock_movement_id"
    suppliers ||--o{ purchases : "supplier_id"
    audit_log {
        TEXT id PK
        TEXT shop_id
        TEXT device_id
        TEXT performed_by
        TEXT action
        TEXT target_table
        TEXT target_id FK
        TEXT event_id FK
        TEXT reason
        TEXT old_value
        TEXT new_value
        TEXT created_at
    }
    customers {
        TEXT id PK
        TEXT shop_id
        TEXT name
        TEXT phone "may be empty"
        TEXT created_at
        TEXT updated_at
        INTEGER version
    }
    debt_payments {
        TEXT id PK
        TEXT shop_id
        TEXT customer_id FK
        INTEGER amount
        TEXT method
        TEXT momo_reference "may be empty"
        TEXT device_id
        TEXT performed_by
        TEXT created_at
    }
    product_families {
        TEXT id PK
        TEXT shop_id
        TEXT name
        TEXT category "may be empty"
        TEXT created_at
    }
    product_import_operations {
        TEXT id PK
        TEXT shop_id
        TEXT content_hash
        INTEGER total_selected
        TEXT created_at
    }
    product_import_rows {
        TEXT operation_id PK,FK
        INTEGER row_number PK
        TEXT shop_id
        TEXT product_id FK
        TEXT row_hash
        TEXT created_at
    }
    product_photos {
        TEXT shop_id
        TEXT product_id PK,FK
        TEXT relative_path
        TEXT thumbnail_path
        TEXT content_type
        INTEGER file_size
        INTEGER width
        INTEGER height
        TEXT created_at
        TEXT updated_at
    }
    product_reference_sequences {
        TEXT shop_id PK
        INTEGER last_value
    }
    product_specifications {
        TEXT product_id PK,FK
        TEXT name PK
        TEXT value
    }
    products {
        TEXT id PK
        TEXT shop_id
        TEXT name
        INTEGER unit_price
        TEXT created_at
        TEXT updated_at
        INTEGER version
        TEXT model_reference "may be empty"
        INTEGER cost_price "may be empty"
        TEXT category "may be empty"
        TEXT unit
        INTEGER current_stock_milli
        INTEGER min_stock_milli
        TEXT family_id FK "may be empty"
        TEXT reference
        TEXT archived_at "may be empty"
    }
    purchase_items {
        TEXT purchase_id PK,FK
        INTEGER line PK
        TEXT shop_id
        TEXT product_id FK
        TEXT product_reference "may be empty"
        TEXT product_name
        TEXT unit
        INTEGER quantity_milli
        INTEGER unit_cost
        INTEGER subtotal
        TEXT movement_id FK
    }
    purchases {
        TEXT id PK
        TEXT shop_id
        TEXT supplier_id FK
        TEXT reference "may be empty"
        INTEGER total_amount
        TEXT device_id
        TEXT performed_by "may be empty"
        TEXT created_at
    }
    sale_events {
        TEXT id PK
        TEXT sale_id FK
        TEXT shop_id
        TEXT device_id
        TEXT type
        TEXT performed_by "may be empty"
        TEXT reason
        TEXT created_at
    }
    sale_items {
        TEXT id PK
        TEXT sale_id FK
        TEXT product_id FK
        TEXT product_reference
        TEXT product_name
        TEXT unit
        INTEGER quantity_milli
        INTEGER unit_price
        INTEGER subtotal
    }
    sale_payments {
        TEXT sale_id PK,FK
        TEXT shop_id
        TEXT customer_id FK "may be empty"
        TEXT momo_reference "may be empty"
        INTEGER legacy_details_missing
    }
    sale_void_items {
        TEXT sale_item_id PK,FK
        TEXT void_event_id FK
        TEXT shop_id
        TEXT sale_id FK
        TEXT product_id FK
        TEXT stock_movement_id FK
        INTEGER quantity_milli
    }
    sales {
        TEXT id PK
        TEXT shop_id
        TEXT receipt_number
        TEXT device_id
        TEXT payment_method
        INTEGER total_amount
        TEXT created_at
    }
    staff {
        TEXT id PK
        TEXT shop_id
        TEXT name
        TEXT role
        TEXT pin_hash
        TEXT recovery_hash "may be empty"
        INTEGER active
        INTEGER failed_attempts
        TEXT locked_until "may be empty"
        TEXT created_at
    }
    stock_movements {
        TEXT id PK
        TEXT shop_id
        TEXT product_id FK
        TEXT device_id
        TEXT type
        INTEGER quantity_milli
        TEXT reason
        TEXT created_at
        TEXT performed_by "may be empty"
    }
    suppliers {
        TEXT id PK
        TEXT shop_id
        TEXT name
        TEXT phone "may be empty"
        TEXT created_at
        TEXT updated_at
        INTEGER version
    }
```

**How to read it:** the crow's foot means "many", and a circle means "maybe none". `shop_id` is in most tables, so several
shops can live in one MySQL copy; the main links use it too.

- A debt is **not stored**. It is the credit sales that are not cancelled, minus the repayments.
- Sales, stock movements, purchases, repayments and events cannot be edited or deleted: triggers refuse it.
- `current_stock_milli` is the sum of the product's movements, kept ready for a fast display.
- `staff` stores a slow fingerprint of each PIN, never the PIN.
- The [MySQL copy](../backend/MYSQL.md) has 16 of these tables. Photos, import history, reference counters and PIN
  fingerprints stay in the shop.

[Exact SQL](database/schema-v13.sql), for reading only: the Java migrations create and update real shops.

[SVG image](images/07-database-current.svg) · [Editable Mermaid source](sources/07-database-current.mmd) · [Diagram index](README.md)

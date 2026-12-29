package cm.sji.innova.core.persistence;

import java.sql.Connection;
import java.sql.SQLException;

/** Schema 13: suppliers, and purchases that are never edited. Each purchased line points to its stock movement. */
final class SupplierMigration {
    private SupplierMigration() { }

    static void apply(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE suppliers (
                        id TEXT PRIMARY KEY NOT NULL,
                        shop_id TEXT NOT NULL,
                        name TEXT NOT NULL CHECK(length(trim(name)) > 0),
                        phone TEXT CHECK(phone IS NULL OR length(trim(phone)) > 0),
                        created_at TEXT NOT NULL,
                        updated_at TEXT NOT NULL,
                        version INTEGER NOT NULL CHECK(version >= 1),
                        UNIQUE(shop_id, id)
                    )
                    """);
            statement.execute("""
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
                    )
                    """);
            statement.execute("CREATE INDEX purchases_supplier_created ON purchases(shop_id, supplier_id, created_at, id)");
            statement.execute("""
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
                    )
                    """);
            for (String table : new String[] {"purchases", "purchase_items"}) {
                for (String change : new String[] {"UPDATE", "DELETE"}) {
                    statement.execute("CREATE TRIGGER " + table + "_no_" + change.toLowerCase(java.util.Locale.ROOT) + " BEFORE "
                            + change + " ON " + table + " BEGIN SELECT RAISE(ABORT, 'Purchases are append-only'); END");
                }
            }
        }
    }
}

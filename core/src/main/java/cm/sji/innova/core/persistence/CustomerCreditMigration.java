package cm.sji.innova.core.persistence;

import java.sql.Connection;
import java.sql.SQLException;

/** Schema 12: customers, sale payment details, and append-only debt repayments. */
final class CustomerCreditMigration {
    private CustomerCreditMigration() { }

    static void apply(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE customers (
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
            statement.execute("CREATE INDEX customers_shop_name ON customers(shop_id, name, id)");
            statement.execute("CREATE INDEX customers_shop_phone ON customers(shop_id, phone)");

            statement.execute("""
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
                    )
                    """);
            statement.execute("CREATE INDEX sale_payments_customer ON sale_payments(shop_id, customer_id)");
            statement.execute("CREATE TRIGGER sale_payments_no_update BEFORE UPDATE ON sale_payments BEGIN SELECT RAISE(ABORT, 'Sale payments are append-only'); END");
            statement.execute("CREATE TRIGGER sale_payments_no_delete BEFORE DELETE ON sale_payments BEGIN SELECT RAISE(ABORT, 'Sale payments are append-only'); END");

            // Older schemas retained the payment method, but did not retain a Mobile Money reference or
            // customer ID. Mark those rows as unresolved instead of making up payment details.
            statement.execute("""
                    INSERT INTO sale_payments (sale_id, shop_id, customer_id, momo_reference, legacy_details_missing)
                    SELECT id, shop_id, NULL, NULL,
                           CASE WHEN payment_method = 'cash' THEN 0 ELSE 1 END
                    FROM sales
                    """);
            // New writes must have complete details. Historical unresolved rows were inserted above before
            // this trigger existed and remain append-only like every other sale payment.
            statement.execute("""
                    CREATE TRIGGER sale_payments_validate_method BEFORE INSERT ON sale_payments
                    WHEN NEW.legacy_details_missing != 0 OR NOT EXISTS (
                        SELECT 1 FROM sales s
                        WHERE s.shop_id = NEW.shop_id AND s.id = NEW.sale_id
                          AND ((s.payment_method = 'cash' AND NEW.customer_id IS NULL AND NEW.momo_reference IS NULL)
                            OR (s.payment_method = 'momo' AND NEW.customer_id IS NULL AND NEW.momo_reference IS NOT NULL)
                            OR (s.payment_method = 'credit' AND NEW.customer_id IS NOT NULL AND NEW.momo_reference IS NULL))
                    )
                    BEGIN SELECT RAISE(ABORT, 'Sale payment details do not match payment method'); END
                    """);

            statement.execute("""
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
                    )
                    """);
            statement.execute("CREATE INDEX debt_payments_customer_created ON debt_payments(shop_id, customer_id, created_at, id)");
            statement.execute("CREATE TRIGGER debt_payments_no_update BEFORE UPDATE ON debt_payments BEGIN SELECT RAISE(ABORT, 'Debt payments are append-only'); END");
            statement.execute("CREATE TRIGGER debt_payments_no_delete BEFORE DELETE ON debt_payments BEGIN SELECT RAISE(ABORT, 'Debt payments are append-only'); END");
        }
    }
}

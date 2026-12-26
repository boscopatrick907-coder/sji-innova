package cm.sji.innova.core.persistence;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Schema 11: the people who sign in, and who recorded each stock movement. Movements saved before logins
 * existed keep an empty {@code performed_by}: nobody is invented for them.
 */
final class StaffMigration {
    private StaffMigration() { }

    static void apply(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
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
                    )
                    """);
            statement.execute("CREATE UNIQUE INDEX staff_one_owner ON staff(shop_id) WHERE role = 'owner'");
            statement.execute("CREATE INDEX staff_shop ON staff(shop_id)");
            statement.execute("CREATE TRIGGER staff_no_delete BEFORE DELETE ON staff BEGIN SELECT RAISE(ABORT, 'Staff are deactivated, never deleted'); END");
            statement.execute("ALTER TABLE stock_movements ADD COLUMN performed_by TEXT");
        }
    }
}

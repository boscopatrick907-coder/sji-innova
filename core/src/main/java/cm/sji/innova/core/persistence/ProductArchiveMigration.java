package cm.sji.innova.core.persistence;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Schema 10: a product the shop no longer sells can be archived. {@code archived_at} is empty for every
 * product on sale, so existing products are unchanged. The database itself refuses an archived product with
 * stock, whichever screen or future sync writes it.
 */
final class ProductArchiveMigration {
    private ProductArchiveMigration() { }

    static void apply(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE products ADD COLUMN archived_at TEXT "
                    + "CHECK(archived_at IS NULL OR current_stock_milli = 0)");
        }
    }
}

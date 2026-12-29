package cm.sji.innova.mysql;

import cm.sji.innova.core.persistence.SqliteDatabase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.sqlite.SQLiteConfig;

/**
 * Copies one shop from Cella's SQLite file to MySQL. SQLite stays the database of the program: the file is
 * opened read-only and never changed. In MySQL the shop's previous copy is replaced in ONE transaction, so
 * after a failure the previous copy is still complete. Other shops in the same MySQL database are not touched.
 */
public final class MySqlCopy {
    private static final int BATCH = 500;
    private static final String BY_SHOP = "shop_id = ?";

    /** The columns to copy, and which rows belong to the shop. The same condition works in both databases. */
    private record Table(String name, String ofShop, List<String> columns) {
        Table(String name, String ofShop, String columns) { this(name, ofShop, List.of(columns.split(", "))); }
        String columnList() { return String.join(", ", columns); }
    }

    /** Parents before children. Deleting goes the other way. */
    private static final List<Table> TABLES = List.of(
            new Table("customers", BY_SHOP, "id, shop_id, name, phone, created_at, updated_at, version"),
            new Table("product_families", BY_SHOP, "id, shop_id, name, category, created_at"),
            new Table("products", BY_SHOP, "id, shop_id, family_id, reference, name, model_reference, category, unit, "
                    + "unit_price, cost_price, current_stock_milli, min_stock_milli, created_at, updated_at, "
                    + "archived_at, version"),
            new Table("product_specifications", "product_id IN (SELECT id FROM products WHERE shop_id = ?)",
                    "product_id, name, value"),
            new Table("staff", BY_SHOP, "id, shop_id, name, role, active, created_at"),
            new Table("sales", BY_SHOP, "id, shop_id, receipt_number, device_id, payment_method, total_amount, created_at"),
            new Table("sale_items", "sale_id IN (SELECT id FROM sales WHERE shop_id = ?)",
                    "id, sale_id, product_id, product_reference, product_name, unit, quantity_milli, unit_price, subtotal"),
            new Table("sale_payments", BY_SHOP, "sale_id, shop_id, customer_id, momo_reference, legacy_details_missing"),
            new Table("sale_events", BY_SHOP, "id, sale_id, shop_id, device_id, type, performed_by, reason, created_at"),
            new Table("stock_movements", BY_SHOP,
                    "id, shop_id, product_id, device_id, type, quantity_milli, reason, performed_by, created_at"),
            new Table("sale_void_items", BY_SHOP,
                    "sale_item_id, void_event_id, shop_id, sale_id, product_id, stock_movement_id, quantity_milli"),
            new Table("debt_payments", BY_SHOP,
                    "id, shop_id, customer_id, amount, method, momo_reference, device_id, performed_by, created_at"),
            new Table("suppliers", BY_SHOP, "id, shop_id, name, phone, created_at, updated_at, version"),
            new Table("purchases", BY_SHOP,
                    "id, shop_id, supplier_id, reference, total_amount, device_id, performed_by, created_at"),
            new Table("purchase_items", BY_SHOP, "purchase_id, line, shop_id, product_id, product_reference, product_name, "
                    + "unit, quantity_milli, unit_cost, subtotal, movement_id"),
            new Table("audit_log", BY_SHOP, "id, shop_id, device_id, performed_by, action, target_table, target_id, "
                    + "event_id, reason, old_value, new_value, created_at"));

    private MySqlCopy() { }

    /** Opens the shop's file so that it cannot be changed, and checks that this version of Cella made it. */
    public static Connection openShop(Path sqliteFile) throws SQLException {
        if (!Files.isRegularFile(sqliteFile)) throw new IllegalArgumentException("No Cella database here: " + sqliteFile);
        SQLiteConfig config = new SQLiteConfig();
        config.setReadOnly(true);
        config.setBusyTimeout(5_000);
        Connection shop = config.createConnection("jdbc:sqlite:" + sqliteFile.toAbsolutePath());
        try (var statement = shop.createStatement(); var row = statement.executeQuery("PRAGMA user_version")) {
            row.next();
            if (row.getInt(1) != SqliteDatabase.SCHEMA_VERSION) {
                throw new IllegalArgumentException("This shop has database version " + row.getInt(1) + ", but "
                        + SqliteDatabase.SCHEMA_VERSION + " is needed. Open it once with the current Cella, then try again.");
            }
            return shop;
        } catch (SQLException | RuntimeException refused) {
            shop.close();
            throw refused;
        }
    }

    /** Returns the number of rows copied for each table. */
    public static Map<String, Integer> copy(Connection shop, Connection mysql, UUID shopId)
            throws SQLException, IOException {
        createTables(mysql);    // MySQL saves CREATE TABLE at once, so it comes before the transaction
        shop.setAutoCommit(false);    // one read transaction: a sale made meanwhile is wholly in or wholly out
        mysql.setAutoCommit(false);
        try {
            for (Table table : TABLES.reversed()) {
                try (PreparedStatement delete = mysql.prepareStatement(
                        "DELETE FROM " + table.name() + " WHERE " + table.ofShop())) {
                    delete.setString(1, shopId.toString());
                    delete.executeUpdate();
                }
            }
            Map<String, Integer> copied = new LinkedHashMap<>();
            for (Table table : TABLES) copied.put(table.name(), copyRows(table, shop, mysql, shopId));
            check(shop, mysql, shopId, copied);
            mysql.commit();
            return copied;
        } catch (SQLException | RuntimeException failure) {
            try { mysql.rollback(); } catch (SQLException also) { failure.addSuppressed(also); }
            throw failure;
        } finally {
            shop.rollback();
        }
    }

    private static int copyRows(Table table, Connection shop, Connection mysql, UUID shopId) throws SQLException {
        String marks = table.columns().stream().map(column -> "?").collect(Collectors.joining(", "));
        int rows = 0;
        try (PreparedStatement read = shop.prepareStatement(
                     "SELECT " + table.columnList() + " FROM " + table.name() + " WHERE " + table.ofShop());
             PreparedStatement write = mysql.prepareStatement(
                     "INSERT INTO " + table.name() + " (" + table.columnList() + ") VALUES (" + marks + ")")) {
            read.setString(1, shopId.toString());
            try (ResultSet row = read.executeQuery()) {
                while (row.next()) {
                    for (int i = 0; i < table.columns().size(); i++) {
                        put(write, i + 1, table.columns().get(i), row.getObject(i + 1));
                    }
                    write.addBatch();
                    if (++rows % BATCH == 0) write.executeBatch();
                }
            }
            write.executeBatch();
        }
        return rows;
    }

    private static void put(PreparedStatement write, int index, String column, Object value) throws SQLException {
        if (value == null) write.setNull(index, Types.NULL);
        else if (column.endsWith("_at")) {
            write.setObject(index, LocalDateTime.ofInstant(Instant.parse(value.toString()), ZoneOffset.UTC));
        } else write.setObject(index, value);
    }

    /** Before saving: the same number of rows, the same money and the same stock on both sides. */
    private static void check(Connection shop, Connection mysql, UUID shopId, Map<String, Integer> copied)
            throws SQLException {
        for (Table table : TABLES) {
            same(table.name(), copied.get(table.name()),
                    number(mysql, "SELECT COUNT(*) FROM " + table.name() + " WHERE " + table.ofShop(), shopId));
        }
        for (String total : List.of("SELECT COALESCE(SUM(total_amount), 0) FROM sales WHERE shop_id = ?",
                "SELECT COALESCE(SUM(current_stock_milli), 0) FROM products WHERE shop_id = ?",
                "SELECT COALESCE(SUM(quantity_milli), 0) FROM stock_movements WHERE shop_id = ?",
                "SELECT COALESCE(SUM(amount), 0) FROM debt_payments WHERE shop_id = ?",
                "SELECT COALESCE(SUM(total_amount), 0) FROM purchases WHERE shop_id = ?")) {
            same(total, number(shop, total, shopId), number(mysql, total, shopId));
        }
    }

    private static void same(String what, long expected, long found) {
        if (expected != found) {
            throw new IllegalStateException("The copy is different (" + what + "): " + expected + " and " + found);
        }
    }

    private static long number(Connection connection, String query, UUID shopId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setString(1, shopId.toString());
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getLong(1);
            }
        }
    }

    private static void createTables(Connection mysql) throws SQLException, IOException {
        try (var statement = mysql.createStatement()) {
            for (String create : statements()) statement.execute(create);
        }
    }

    static List<String> statements() throws IOException {
        try (var file = MySqlCopy.class.getResourceAsStream("schema.sql")) {
            String text = new String(file.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^\\s*--.*$", "");
            List<String> found = new ArrayList<>();
            for (String part : text.split(";")) if (!part.isBlank()) found.add(part.strip());
            return found;
        }
    }
}

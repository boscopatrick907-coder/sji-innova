package cm.sji.innova.core.persistence;

import cm.sji.innova.core.supplier.*;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SqliteSupplierRepository implements SupplierRepository {
    private final SqliteDatabase database;
    private final UUID recorder;

    /** @param recorder who is signed in, written on each purchase and its stock movements; {@code null} when nobody is */
    public SqliteSupplierRepository(SqliteDatabase database, UUID recorder) {
        this.database = Objects.requireNonNull(database, "database");
        this.recorder = recorder;
    }

    @Override public Supplier insert(Supplier supplier) throws SQLException {
        try (var connection = database.open(); var insert = connection.prepareStatement("""
                INSERT INTO suppliers (id, shop_id, name, phone, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            insert.setString(1, supplier.id().toString());
            insert.setString(2, supplier.shopId().toString());
            insert.setString(3, supplier.name());
            insert.setString(4, supplier.phone());
            insert.setString(5, supplier.createdAt().toString());
            insert.setString(6, supplier.updatedAt().toString());
            insert.setLong(7, supplier.version());
            insert.executeUpdate();
            return supplier;
        }
    }

    @Override public Supplier update(Supplier original, Supplier edited) throws SQLException {
        if (!original.id().equals(edited.id()) || !original.shopId().equals(edited.shopId())
                || original.version() != edited.version()) {
            throw new IllegalArgumentException("Edited supplier must preserve its identity and original version");
        }
        long next = Math.addExact(original.version(), 1);
        try (var connection = database.open(); var update = connection.prepareStatement("""
                UPDATE suppliers SET name = ?, phone = ?, updated_at = ?, version = ?
                WHERE shop_id = ? AND id = ? AND version = ?
                """)) {
            update.setString(1, edited.name());
            update.setString(2, edited.phone());
            update.setString(3, edited.updatedAt().toString());
            update.setLong(4, next);
            update.setString(5, original.shopId().toString());
            update.setString(6, original.id().toString());
            update.setLong(7, original.version());
            if (update.executeUpdate() != 1) {
                throw new IllegalStateException("Supplier changed or was not found; reload it before editing");
            }
        }
        return new Supplier(edited.id(), edited.shopId(), edited.name(), edited.phone(), edited.createdAt(),
                edited.updatedAt(), next);
    }

    @Override public List<SupplierSummary> list(UUID shopId) throws SQLException {
        List<SupplierSummary> suppliers = new ArrayList<>();
        try (var connection = database.open(); var query = connection.prepareStatement("""
                SELECT s.*, COALESCE(SUM(p.total_amount), 0) AS bought, MAX(p.created_at) AS last_purchase
                FROM suppliers s
                LEFT JOIN purchases p ON p.shop_id = s.shop_id AND p.supplier_id = s.id
                WHERE s.shop_id = ?
                GROUP BY s.id ORDER BY s.name COLLATE NOCASE, s.id
                """)) {
            query.setString(1, shopId.toString());
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    String last = rows.getString("last_purchase");
                    suppliers.add(new SupplierSummary(new Supplier(UUID.fromString(rows.getString("id")),
                            UUID.fromString(rows.getString("shop_id")), rows.getString("name"), rows.getString("phone"),
                            Instant.parse(rows.getString("created_at")), Instant.parse(rows.getString("updated_at")),
                            rows.getLong("version")), rows.getLong("bought"), last == null ? null : Instant.parse(last)));
                }
            }
        }
        return List.copyOf(suppliers);
    }

    @Override public Purchase record(PurchaseRequest request) throws SQLException {
        Objects.requireNonNull(request, "request");
        long total = request.total();       // refuses an impossible amount before anything is written
        try (var connection = database.open(); var transaction = connection.createStatement()) {
            // The write lock comes before any reading, so two purchases cannot both start from the same stock.
            transaction.execute("BEGIN IMMEDIATE");
            try {
                Purchase saved = save(connection, request, total);
                transaction.execute("COMMIT");
                return saved;
            } catch (SQLException | RuntimeException failure) {
                try { transaction.execute("ROLLBACK"); }
                catch (SQLException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                throw failure;
            }
        }
    }

    private Purchase save(Connection connection, PurchaseRequest request, long total) throws SQLException {
        String supplier = supplierName(connection, request.shopId(), request.supplierId());
        Optional<Purchase> earlier = find(connection, request.id());
        if (earlier.isPresent()) return earlier.get().requireSame(request);

        try (var insert = connection.prepareStatement("""
                INSERT INTO purchases (id, shop_id, supplier_id, reference, total_amount, device_id, performed_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            insert.setString(1, request.id().toString());
            insert.setString(2, request.shopId().toString());
            insert.setString(3, request.supplierId().toString());
            insert.setString(4, request.reference());
            insert.setLong(5, total);
            insert.setString(6, request.deviceId().toString());
            insert.setString(7, recorder == null ? null : recorder.toString());
            insert.setString(8, request.createdAt().toString());
            insert.executeUpdate();
        }
        String reason = request.reference() == null ? supplier : supplier + " - " + request.reference();
        int line = 0;
        for (PurchaseLine bought : request.lines()) saveLine(connection, request, bought, ++line, reason);
        return find(connection, request.id()).orElseThrow(() -> new SQLException("Purchase disappeared while it was saved"));
    }

    private void saveLine(Connection connection, PurchaseRequest request, PurchaseLine bought, int line, String reason)
            throws SQLException {
        String name;
        String unit;
        String productReference;
        long stock;
        try (var query = connection.prepareStatement("""
                SELECT name, unit, reference, current_stock_milli FROM products
                WHERE shop_id = ? AND id = ? AND archived_at IS NULL
                """)) {
            query.setString(1, request.shopId().toString());
            query.setString(2, bought.productId().toString());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalArgumentException("Product is archived or not in this shop");
                name = rows.getString("name");
                unit = rows.getString("unit");
                productReference = rows.getString("reference");
                stock = rows.getLong("current_stock_milli");
            }
        }
        if (("piece".equals(unit) || "bag".equals(unit)) && bought.quantityMilli() % 1000 != 0) {
            throw new IllegalArgumentException("Piece and bag quantities must be whole items (multiples of 1000)");
        }
        long after;
        try {
            after = Math.addExact(stock, bought.quantityMilli());
        } catch (ArithmeticException tooLarge) {
            throw new IllegalArgumentException("Stock would be too large", tooLarge);
        }
        UUID movement = UUID.randomUUID();
        try (var insert = connection.prepareStatement("""
                INSERT INTO stock_movements (id, shop_id, product_id, device_id, type, quantity_milli, reason, created_at, performed_by)
                VALUES (?, ?, ?, ?, 'delivery', ?, ?, ?, ?)
                """)) {
            insert.setString(1, movement.toString());
            insert.setString(2, request.shopId().toString());
            insert.setString(3, bought.productId().toString());
            insert.setString(4, request.deviceId().toString());
            insert.setLong(5, bought.quantityMilli());
            insert.setString(6, reason);
            insert.setString(7, request.createdAt().toString());
            insert.setString(8, recorder == null ? null : recorder.toString());
            insert.executeUpdate();
        }
        try (var update = connection.prepareStatement(
                "UPDATE products SET current_stock_milli = ? WHERE shop_id = ? AND id = ?")) {
            update.setLong(1, after);
            update.setString(2, request.shopId().toString());
            update.setString(3, bought.productId().toString());
            if (update.executeUpdate() != 1) throw new SQLException("Product disappeared while the purchase was saved");
        }
        try (var insert = connection.prepareStatement("""
                INSERT INTO purchase_items (purchase_id, line, shop_id, product_id, product_reference, product_name, unit,
                                            quantity_milli, unit_cost, subtotal, movement_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            insert.setString(1, request.id().toString());
            insert.setInt(2, line);
            insert.setString(3, request.shopId().toString());
            insert.setString(4, bought.productId().toString());
            insert.setString(5, productReference);
            insert.setString(6, name);
            insert.setString(7, unit);
            insert.setLong(8, bought.quantityMilli());
            insert.setLong(9, bought.unitCost());
            insert.setLong(10, bought.subtotal());
            insert.setString(11, movement.toString());
            insert.executeUpdate();
        }
    }

    @Override public List<Purchase> purchases(UUID shopId, UUID supplierId) throws SQLException {
        try (var connection = database.open()) {
            supplierName(connection, shopId, supplierId);
            List<Purchase> purchases = new ArrayList<>();
            try (var query = connection.prepareStatement("""
                    SELECT * FROM purchases WHERE shop_id = ? AND supplier_id = ? ORDER BY created_at DESC, id DESC
                    """)) {
                query.setString(1, shopId.toString());
                query.setString(2, supplierId.toString());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) purchases.add(purchase(connection, rows));
                }
            }
            return List.copyOf(purchases);
        }
    }

    private static String supplierName(Connection connection, UUID shopId, UUID supplierId) throws SQLException {
        try (var query = connection.prepareStatement("SELECT name FROM suppliers WHERE shop_id = ? AND id = ?")) {
            query.setString(1, shopId.toString());
            query.setString(2, supplierId.toString());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalArgumentException("Supplier not found in this shop");
                return rows.getString(1);
            }
        }
    }

    private static Optional<Purchase> find(Connection connection, UUID id) throws SQLException {
        try (var query = connection.prepareStatement("SELECT * FROM purchases WHERE id = ?")) {
            query.setString(1, id.toString());
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(purchase(connection, rows)) : Optional.empty();
            }
        }
    }

    private static Purchase purchase(Connection connection, ResultSet row) throws SQLException {
        List<Purchase.Item> items = new ArrayList<>();
        try (var query = connection.prepareStatement("SELECT * FROM purchase_items WHERE purchase_id = ? ORDER BY line")) {
            query.setString(1, row.getString("id"));
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    items.add(new Purchase.Item(UUID.fromString(rows.getString("product_id")), rows.getString("product_reference"),
                            rows.getString("product_name"), rows.getString("unit"), rows.getLong("quantity_milli"),
                            rows.getLong("unit_cost"), rows.getLong("subtotal")));
                }
            }
        }
        return new Purchase(UUID.fromString(row.getString("id")), UUID.fromString(row.getString("shop_id")),
                UUID.fromString(row.getString("supplier_id")), UUID.fromString(row.getString("device_id")),
                row.getString("reference"), row.getLong("total_amount"), Instant.parse(row.getString("created_at")), items);
    }
}

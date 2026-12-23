package cm.sji.innova.core.persistence;

import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductChangedException;
import cm.sji.innova.core.product.ProductHasStockException;
import cm.sji.innova.core.product.ProductRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class SqliteProductRepository implements ProductRepository {
    private final SqliteDatabase database;

    public SqliteProductRepository(SqliteDatabase database) {
        this.database = database;
    }

    @Override
    public void insert(Product product) throws SQLException {
        insertAndReturn(product);
    }

    @Override
    public Product insertAndReturn(Product product) throws SQLException {
        try (var connection = database.open()) {
            // Save the product and every specification together, or none of them.
            connection.setAutoCommit(false);
            try {
                long next;
                try (var sequence = connection.prepareStatement("""
                        INSERT INTO product_reference_sequences(shop_id,last_value) VALUES (?,1)
                        ON CONFLICT(shop_id) DO UPDATE SET last_value=last_value+1
                        RETURNING last_value
                        """)) {
                    sequence.setString(1, product.shopId().toString());
                    try (var rows = sequence.executeQuery()) { rows.next(); next = rows.getLong(1); }
                }
                try (var statement = connection.prepareStatement("""
                        INSERT INTO products (id, shop_id, name, unit_price, created_at, updated_at,
                                              version, model_reference, cost_price, category, unit, family_id, reference)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    statement.setString(1, product.id().toString());
                    statement.setString(2, product.shopId().toString());
                    statement.setString(3, product.name());
                    statement.setLong(4, product.unitPrice());
                    statement.setString(5, product.createdAt().toString());
                    statement.setString(6, product.updatedAt().toString());
                    statement.setLong(7, product.version());
                    statement.setString(8, product.modelReference());
                    if (product.costPrice() == null) statement.setNull(9, Types.BIGINT);
                    else statement.setLong(9, product.costPrice());
                    statement.setString(10, product.category());
                    statement.setString(11, product.unit());
                    statement.setString(12, product.familyId() == null ? null : product.familyId().toString());
                    statement.setString(13, "P-" + String.format(java.util.Locale.ROOT, "%04d", next));
                    statement.executeUpdate();
                }
                insertSpecifications(connection, product);
                Product saved = new Product(product.id(), product.shopId(), product.name(), product.unitPrice(),
                        product.createdAt(), product.updatedAt(), product.version(), product.modelReference(),
                        product.costPrice(), product.category(), product.unit(), product.specifications(),
                        product.familyId(), "P-" + String.format(java.util.Locale.ROOT, "%04d", next));
                connection.commit();
                return saved;
            } catch (SQLException failure) {
                try { connection.rollback(); }
                catch (SQLException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                throw failure;
            }
        }
    }

    @Override
    public Product update(Product edited) throws SQLException {
        try (var connection = database.open(); var transaction = connection.createStatement()) {
            // Take the write lock before reading, so two windows cannot both edit the same version.
            transaction.execute("BEGIN IMMEDIATE");
            try {
                Product stored = find(connection, edited.shopId(), edited.id(), null).stream().findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Product not found in this shop"));
                // Archived in another window since it was opened here.
                if (find(connection, edited.shopId(), edited.id(), false).isEmpty()) throw new ProductChangedException();
                if (!stored.unit().equals(edited.unit())) {
                    throw new IllegalArgumentException("The unit of a saved product cannot change");
                }
                Product result = stored;
                // Same details already stored: nothing to do, including when a lost answer is sent again.
                if (!sameDetails(stored, edited)) {
                    if (stored.version() != edited.version()) throw new ProductChangedException();
                    write(connection, edited, Math.addExact(stored.version(), 1));
                    result = find(connection, edited.shopId(), edited.id(), false).getFirst();
                }
                transaction.execute("COMMIT");
                return result;
            } catch (SQLException | RuntimeException failure) {
                try { transaction.execute("ROLLBACK"); }
                catch (SQLException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                throw failure;
            }
        }
    }

    private static boolean sameDetails(Product a, Product b) {
        return a.name().equals(b.name()) && a.unitPrice() == b.unitPrice()
                && Objects.equals(a.modelReference(), b.modelReference())
                && Objects.equals(a.costPrice(), b.costPrice())
                && Objects.equals(a.category(), b.category())
                && Objects.equals(a.familyId(), b.familyId())
                && a.specifications().equals(b.specifications());
    }

    private static void write(Connection connection, Product edited, long version) throws SQLException {
        try (var statement = connection.prepareStatement("""
                UPDATE products SET name = ?, unit_price = ?, model_reference = ?, cost_price = ?, category = ?,
                                    family_id = ?, version = ?, updated_at = ?
                WHERE shop_id = ? AND id = ?
                """)) {
            statement.setString(1, edited.name());
            statement.setLong(2, edited.unitPrice());
            statement.setString(3, edited.modelReference());
            if (edited.costPrice() == null) statement.setNull(4, Types.BIGINT);
            else statement.setLong(4, edited.costPrice());
            statement.setString(5, edited.category());
            statement.setString(6, edited.familyId() == null ? null : edited.familyId().toString());
            statement.setLong(7, version);
            statement.setString(8, edited.updatedAt().toString());
            statement.setString(9, edited.shopId().toString());
            statement.setString(10, edited.id().toString());
            if (statement.executeUpdate() != 1) throw new SQLException("Product disappeared during edit");
        }
        try (var statement = connection.prepareStatement("DELETE FROM product_specifications WHERE product_id = ?")) {
            statement.setString(1, edited.id().toString());
            statement.executeUpdate();
        }
        insertSpecifications(connection, edited);
    }

    private static void insertSpecifications(Connection connection, Product product) throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO product_specifications (product_id, name, value) VALUES (?, ?, ?)")) {
            for (var entry : product.specifications().entrySet()) {
                statement.setString(1, product.id().toString());
                statement.setString(2, entry.getKey());
                statement.setString(3, entry.getValue());
                statement.executeUpdate();
            }
        }
    }

    @Override
    public List<Product> findByShop(UUID shopId) throws SQLException {
        try (var connection = database.open()) { return find(connection, shopId, null, false); }
    }

    @Override
    public List<Product> findArchived(UUID shopId) throws SQLException {
        try (var connection = database.open()) { return find(connection, shopId, null, true); }
    }

    @Override
    public void setArchived(UUID shopId, UUID productId, boolean archived) throws SQLException {
        try (var connection = database.open(); var transaction = connection.createStatement()) {
            // Take the write lock before reading the stock, so a delivery cannot arrive in between.
            transaction.execute("BEGIN IMMEDIATE");
            try {
                long stock;
                boolean already;
                try (var statement = connection.prepareStatement(
                        "SELECT current_stock_milli, archived_at IS NOT NULL FROM products WHERE shop_id = ? AND id = ?")) {
                    statement.setString(1, shopId.toString());
                    statement.setString(2, productId.toString());
                    try (var row = statement.executeQuery()) {
                        if (!row.next()) throw new IllegalArgumentException("Product not found in this shop");
                        stock = row.getLong(1);
                        already = row.getBoolean(2);
                    }
                }
                if (already != archived) {
                    if (archived && stock != 0) throw new ProductHasStockException(stock);
                    String now = Instant.now().toString();
                    try (var statement = connection.prepareStatement("""
                            UPDATE products SET archived_at = ?, version = version + 1, updated_at = ?
                            WHERE shop_id = ? AND id = ?
                            """)) {
                        statement.setString(1, archived ? now : null);
                        statement.setString(2, now);
                        statement.setString(3, shopId.toString());
                        statement.setString(4, productId.toString());
                        statement.executeUpdate();
                    }
                }
                transaction.execute("COMMIT");
            } catch (SQLException | RuntimeException failure) {
                try { transaction.execute("ROLLBACK"); }
                catch (SQLException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                throw failure;
            }
        }
    }

    /** The shop's products, or only {@code productId}; {@code archived} picks one kind, and null takes both. */
    private static List<Product> find(Connection connection, UUID shopId, UUID productId, Boolean archived)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT p.*, s.name AS specification_name, s.value AS specification_value
                FROM products p LEFT JOIN product_specifications s ON s.product_id = p.id
                WHERE p.shop_id = ?1 AND (?2 IS NULL OR p.id = ?2)
                  AND (?3 IS NULL OR (p.archived_at IS NOT NULL) = ?3)
                ORDER BY p.name, p.id, s.name
                """)) {
            statement.setString(1, shopId.toString());
            statement.setString(2, productId == null ? null : productId.toString());
            if (archived == null) statement.setNull(3, Types.INTEGER);
            else statement.setInt(3, archived ? 1 : 0);
            try (var result = statement.executeQuery()) {
                List<Product> products = new ArrayList<>();
                Map<UUID, Map<String, String>> specifications = new HashMap<>();
                while (result.next()) {
                    UUID id = UUID.fromString(result.getString("id"));
                    if (!specifications.containsKey(id)) {
                        specifications.put(id, new java.util.TreeMap<>());
                        long cost = result.getLong("cost_price");
                        Long buyingPrice = result.wasNull() ? null : cost;
                        products.add(new Product(id, UUID.fromString(result.getString("shop_id")),
                                result.getString("name"), result.getLong("unit_price"),
                                Instant.parse(result.getString("created_at")),
                                Instant.parse(result.getString("updated_at")), result.getLong("version"),
                                result.getString("model_reference"), buyingPrice,
                                result.getString("category"), result.getString("unit"), Map.of(),
                                result.getString("family_id") == null ? null : UUID.fromString(result.getString("family_id")),
                                result.getString("reference")));
                    }
                    String key = result.getString("specification_name");
                    if (key != null) specifications.get(id).put(key, result.getString("specification_value"));
                }
                return products.stream().map(product -> new Product(product.id(), product.shopId(),
                        product.name(), product.unitPrice(), product.createdAt(), product.updatedAt(),
                        product.version(), product.modelReference(), product.costPrice(),
                        product.category(), product.unit(), specifications.get(product.id()), product.familyId(), product.reference())).toList();
            }
        }
    }
}

package cm.sji.innova.core.persistence;

import cm.sji.innova.core.customer.*;
import cm.sji.innova.core.sale.PaymentMethod;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class SqliteCustomerRepository implements CustomerRepository {
    private final SqliteDatabase database;

    public SqliteCustomerRepository(SqliteDatabase database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    @Override public Customer insert(Customer customer) throws SQLException {
        Objects.requireNonNull(customer, "customer");
        try (var connection = database.open(); var insert = connection.prepareStatement("""
                INSERT INTO customers (id, shop_id, name, phone, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            bindCustomer(insert, customer);
            insert.executeUpdate();
            return customer;
        }
    }

    @Override public Customer update(Customer original, Customer edited) throws SQLException {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(edited, "edited");
        if (!original.id().equals(edited.id()) || !original.shopId().equals(edited.shopId())
                || !original.createdAt().equals(edited.createdAt()) || edited.version() != original.version()) {
            throw new IllegalArgumentException("Edited customer must preserve its identity and original version");
        }
        long nextVersion = Math.addExact(original.version(), 1);
        try (var connection = database.open(); var update = connection.prepareStatement("""
                UPDATE customers SET name = ?, phone = ?, updated_at = ?, version = ?
                WHERE shop_id = ? AND id = ? AND version = ?
                """)) {
            update.setString(1, edited.name());
            update.setString(2, edited.phone());
            update.setString(3, edited.updatedAt().toString());
            update.setLong(4, nextVersion);
            update.setString(5, original.shopId().toString());
            update.setString(6, original.id().toString());
            update.setLong(7, original.version());
            if (update.executeUpdate() != 1) {
                throw new IllegalStateException("Customer changed or was not found; reload it before editing");
            }
        }
        return new Customer(edited.id(), edited.shopId(), edited.name(), edited.phone(), edited.createdAt(),
                edited.updatedAt(), nextVersion);
    }

    @Override public List<Customer> list(UUID shopId) throws SQLException {
        Objects.requireNonNull(shopId, "shopId");
        List<Customer> customers = new ArrayList<>();
        try (var connection = database.open(); var query = connection.prepareStatement(
                "SELECT id, shop_id, name, phone, created_at, updated_at, version FROM customers WHERE shop_id = ? ORDER BY name COLLATE NOCASE, id")) {
            query.setString(1, shopId.toString());
            try (var rows = query.executeQuery()) {
                while (rows.next()) customers.add(readCustomer(rows));
            }
        }
        return List.copyOf(customers);
    }

    @Override public Optional<Customer> find(UUID shopId, UUID customerId) throws SQLException {
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(customerId, "customerId");
        try (var connection = database.open(); var query = connection.prepareStatement(
                "SELECT id, shop_id, name, phone, created_at, updated_at, version FROM customers WHERE shop_id = ? AND id = ?")) {
            query.setString(1, shopId.toString());
            query.setString(2, customerId.toString());
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(readCustomer(rows)) : Optional.empty();
            }
        }
    }

    @Override public long balance(UUID shopId, UUID customerId) throws SQLException {
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(customerId, "customerId");
        try (var connection = database.open()) {
            requireCustomer(connection, shopId, customerId);
            return balanceInConnection(connection, shopId, customerId);
        }
    }

    @Override public List<CustomerHistoryEntry> history(UUID shopId, UUID customerId) throws SQLException {
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(customerId, "customerId");
        List<CustomerHistoryEntry> entries = new ArrayList<>();
        try (var connection = database.open()) {
            requireCustomer(connection, shopId, customerId);
            try (var query = connection.prepareStatement("""
                    SELECT id, kind, created_at, amount, method, reference, receipt_number, cancelled
                    FROM (
                        SELECT s.id AS id, 'credit_sale' AS kind, s.created_at AS created_at,
                               s.total_amount AS amount, 'credit' AS method, NULL AS reference,
                               s.receipt_number AS receipt_number,
                               CASE WHEN EXISTS (SELECT 1 FROM sale_events e
                                                 WHERE e.shop_id = s.shop_id AND e.sale_id = s.id AND e.type = 'voided')
                                    THEN 1 ELSE 0 END AS cancelled
                        FROM sales s
                        JOIN sale_payments p ON p.shop_id = s.shop_id AND p.sale_id = s.id
                        WHERE s.shop_id = ? AND p.customer_id = ?
                          AND s.payment_method = 'credit'
                        UNION ALL
                        SELECT d.id AS id, 'repayment' AS kind, d.created_at AS created_at,
                               d.amount AS amount, d.method AS method, d.momo_reference AS reference,
                               NULL AS receipt_number, 0 AS cancelled
                        FROM debt_payments d WHERE d.shop_id = ? AND d.customer_id = ?
                    ) ORDER BY created_at DESC, id DESC
                    """)) {
                query.setString(1, shopId.toString());
                query.setString(2, customerId.toString());
                query.setString(3, shopId.toString());
                query.setString(4, customerId.toString());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        entries.add(new CustomerHistoryEntry(UUID.fromString(rows.getString("id")),
                                "credit_sale".equals(rows.getString("kind"))
                                        ? CustomerHistoryEntry.Kind.CREDIT_SALE : CustomerHistoryEntry.Kind.REPAYMENT,
                                Instant.parse(rows.getString("created_at")), rows.getLong("amount"),
                                PaymentMethod.fromCode(rows.getString("method")), rows.getString("reference"),
                                rows.getString("receipt_number"), rows.getInt("cancelled") != 0));
                    }
                }
            }
        }
        return List.copyOf(entries);
    }
@Override
public List<DebtPayment> listRepayments(UUID shopId) throws SQLException {
    Objects.requireNonNull(shopId, "shopId");

    List<DebtPayment> payments = new ArrayList<>();

    try (var connection = database.open();
         var query = connection.prepareStatement("""
                 SELECT id, shop_id, customer_id, amount, method,
                        momo_reference, device_id, performed_by, created_at
                 FROM debt_payments
                 WHERE shop_id = ?
                 ORDER BY created_at DESC, id DESC
                 """)) {

        query.setString(1, shopId.toString());

        try (var rows = query.executeQuery()) {
            while (rows.next()) {
                payments.add(new DebtPayment(
                        UUID.fromString(rows.getString("id")),
                        UUID.fromString(rows.getString("shop_id")),
                        UUID.fromString(rows.getString("customer_id")),
                        rows.getLong("amount"),
                        PaymentMethod.fromCode(rows.getString("method")),
                        rows.getString("momo_reference"),
                        UUID.fromString(rows.getString("device_id")),
                        UUID.fromString(rows.getString("performed_by")),
                        Instant.parse(rows.getString("created_at"))
                ));
            }
        }
    }

    return List.copyOf(payments);
}
    @Override public RepaymentResult recordRepayment(DebtPayment payment) throws SQLException {
        Objects.requireNonNull(payment, "payment");
        try (Connection connection = database.open(); Statement statement = connection.createStatement()) {
            statement.execute("BEGIN IMMEDIATE");
            try {
                Optional<DebtPayment> existing = findPaymentById(connection, payment.id());
                if (existing.isPresent()) {
                    payment.requireMatches(existing.get());
                    statement.execute("COMMIT");
                    return new RepaymentResult(existing.get(), true);
                }

                requireCustomer(connection, payment.shopId(), payment.customerId());
                long currentDebt = balanceInConnection(connection, payment.shopId(), payment.customerId());
                if (payment.amount() > currentDebt) {
                    throw new IllegalArgumentException("Repayment exceeds the customer's current debt of " + currentDebt + " FCFA");
                }
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO debt_payments
                            (id, shop_id, customer_id, amount, method, momo_reference, device_id, performed_by, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    insert.setString(1, payment.id().toString());
                    insert.setString(2, payment.shopId().toString());
                    insert.setString(3, payment.customerId().toString());
                    insert.setLong(4, payment.amount());
                    insert.setString(5, payment.method().code());
                    insert.setString(6, payment.momoReference());
                    insert.setString(7, payment.deviceId().toString());
                    insert.setString(8, payment.performedBy().toString());
                    insert.setString(9, payment.createdAt().toString());
                    insert.executeUpdate();
                }
                statement.execute("COMMIT");
                return new RepaymentResult(payment, false);
            } catch (SQLException | RuntimeException failure) {
                try { statement.execute("ROLLBACK"); }
                catch (SQLException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                throw failure;
            }
        }
    }

    static long balanceInConnection(Connection connection, UUID shopId, UUID customerId) throws SQLException {
        long creditSales = sum(connection, """
                SELECT COALESCE(SUM(s.total_amount), 0)
                FROM sales s JOIN sale_payments p ON p.shop_id = s.shop_id AND p.sale_id = s.id
                WHERE s.shop_id = ? AND p.customer_id = ? AND s.payment_method = 'credit'
                  AND NOT EXISTS (SELECT 1 FROM sale_events e
                                  WHERE e.shop_id = s.shop_id AND e.sale_id = s.id AND e.type = 'voided')
                """, shopId, customerId);
        long repayments = sum(connection,
                "SELECT COALESCE(SUM(amount), 0) FROM debt_payments WHERE shop_id = ? AND customer_id = ?",
                shopId, customerId);
        long balance = Math.subtractExact(creditSales, repayments);
        if (balance < 0) throw new IllegalStateException("Recorded repayments exceed this customer's credit sales");
        return balance;
    }

    private static long sum(Connection connection, String sql, UUID shopId, UUID customerId) throws SQLException {
        try (var query = connection.prepareStatement(sql)) {
            query.setString(1, shopId.toString());
            query.setString(2, customerId.toString());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SQLException("Balance query returned no row");
                return rows.getLong(1);
            }
        }
    }

    static void requireCustomer(Connection connection, UUID shopId, UUID customerId) throws SQLException {
        try (var query = connection.prepareStatement("SELECT 1 FROM customers WHERE shop_id = ? AND id = ?")) {
            query.setString(1, shopId.toString());
            query.setString(2, customerId.toString());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalArgumentException("Customer not found in this shop: " + customerId);
            }
        }
    }

    private static Optional<DebtPayment> findPaymentById(Connection connection, UUID paymentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id, shop_id, customer_id, amount, method, momo_reference, device_id, performed_by, created_at
                FROM debt_payments WHERE id = ?
                """)) {
            query.setString(1, paymentId.toString());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                return Optional.of(new DebtPayment(UUID.fromString(rows.getString("id")),
                        UUID.fromString(rows.getString("shop_id")), UUID.fromString(rows.getString("customer_id")),
                        rows.getLong("amount"), PaymentMethod.fromCode(rows.getString("method")),
                        rows.getString("momo_reference"), UUID.fromString(rows.getString("device_id")),
                        UUID.fromString(rows.getString("performed_by")), Instant.parse(rows.getString("created_at"))));
            }
        }
    }

    private static Customer readCustomer(ResultSet rows) throws SQLException {
        return new Customer(UUID.fromString(rows.getString("id")), UUID.fromString(rows.getString("shop_id")),
                rows.getString("name"), rows.getString("phone"), Instant.parse(rows.getString("created_at")),
                Instant.parse(rows.getString("updated_at")), rows.getLong("version"));
    }

    private static void bindCustomer(PreparedStatement insert, Customer customer) throws SQLException {
        insert.setString(1, customer.id().toString());
        insert.setString(2, customer.shopId().toString());
        insert.setString(3, customer.name());
        insert.setString(4, customer.phone());
        insert.setString(5, customer.createdAt().toString());
        insert.setString(6, customer.updatedAt().toString());
        insert.setLong(7, customer.version());
    }
}

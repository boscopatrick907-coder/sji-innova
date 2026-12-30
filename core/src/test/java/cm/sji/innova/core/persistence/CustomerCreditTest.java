package cm.sji.innova.core.persistence;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.customer.*;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.stock.StockService;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomerCreditTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private SqliteDatabase database;
    private ProductService products;
    private StockService stock;
    private SaleService sales;
    private CustomerService customers;
    private Product rice;

    @BeforeEach void openShop() throws Exception {
        database = new SqliteDatabase(directory.resolve("shop.db"));
        database.initialize();
        var catalog = new SqliteProductRepository(database);
        products = new ProductService(catalog);
        stock = new StockService(new SqliteStockRepository(database));
        sales = new SaleService(new SqliteSaleRepository(database), catalog);
        customers = new CustomerService(new SqliteCustomerRepository(database));
        rice = products.create(shop, "Riz", 500, null, null, null, "piece", Map.of());
        stock.receive(UUID.randomUUID(), shop, rice.id(), device, 20_000, "Delivery");
    }

    @Test void customersCanBeCreatedListedEditedAndLoadedByShop() throws Exception {
        Customer awa = customers.create(shop, " Awa ", " 690 000 001 ");
        assertEquals("Awa", awa.name());
        assertEquals("690 000 001", awa.phone());
        assertEquals(1, awa.version());
        assertEquals(List.of(awa), customers.list(shop));
        assertTrue(customers.find(UUID.randomUUID(), awa.id()).isEmpty());

        Customer edited = customers.edit(awa, "Awa M.", "");
        assertEquals("Awa M.", edited.name());
        assertNull(edited.phone());
        assertEquals(2, edited.version());
        assertThrows(IllegalStateException.class, () -> customers.edit(awa, "Stale edit", null));
        assertThrows(IllegalArgumentException.class, () -> customers.create(shop, "  ", null));
    }

    @Test void cashCompatibilityAndMomoDetailsAreSavedAndVoidingRestoresStock() throws Exception {
        UUID cashId = UUID.randomUUID();
        Sale cash = sales.makeCashSale(cashId, shop, device, "CASH-1",
                List.of(new SaleItemRequest(rice.id(), 1_000, null))).sale();
        assertEquals(PaymentMethod.CASH, cash.paymentMethod());
        assertInstanceOf(Payment.Cash.class, salesRepository().findPayment(shop, cashId).orElseThrow());
        assertTrue(sales.makeCashSale(cashId, shop, device, "CASH-1",
                List.of(new SaleItemRequest(rice.id(), 1_000, null))).replayed());

        UUID momoId = UUID.randomUUID();
        Sale momo = sales.makeSale(momoId, shop, device, "MOMO-1",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)), new Payment.Momo("  OM-92  ")).sale();
        assertEquals(PaymentMethod.MOMO, momo.paymentMethod());
        assertEquals(new Payment.Momo("OM-92"), salesRepository().findPayment(shop, momoId).orElseThrow());
        assertTrue(sales.makeSale(momoId, shop, device, "MOMO-1",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)), new Payment.Momo("OM-92")).replayed());
        assertThrows(IllegalArgumentException.class, () -> sales.makeSale(momoId, shop, device, "MOMO-1",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)), new Payment.Momo("different")));
        assertThrows(IllegalArgumentException.class, () -> new Payment.Momo("  "));

        sales.voidSale(UUID.randomUUID(), shop, momoId, device, actor, "Duplicate");
        assertEquals(19_000, stock.current(shop, rice.id()).quantityMilli());
        assertEquals(SaleStatus.VOIDED, sales.getSaleState(shop, momoId).orElseThrow().status());
    }

    @Test void creditBalanceRepaymentsAndIdempotentRetryAreCalculatedFromHistory() throws Exception {
        Customer customer = customers.create(shop, "Nadia", null);
        UUID saleId = UUID.randomUUID();
        Sale credit = sales.makeSale(saleId, shop, device, "CREDIT-1",
                List.of(new SaleItemRequest(rice.id(), 2_000, null)), new Payment.Credit(customer.id())).sale();
        assertEquals(1_000, credit.totalAmount());
        assertEquals(1_000, customers.balance(shop, customer.id()));
        assertEquals(new Payment.Credit(customer.id()), salesRepository().findPayment(shop, saleId).orElseThrow());

        UUID operationId = UUID.randomUUID();
        RepaymentResult first = customers.recordRepayment(operationId, shop, customer.id(), 300,
                PaymentMethod.MOMO, " MM-14 ", device, actor);
        assertFalse(first.replayed());
        RepaymentResult retry = customers.recordRepayment(operationId, shop, customer.id(), 300,
                PaymentMethod.MOMO, "MM-14", device, actor);
        assertTrue(retry.replayed());
        assertEquals(first.payment(), retry.payment());
        assertEquals(700, customers.balance(shop, customer.id()), "The same operation ID is counted once");
        assertThrows(IllegalArgumentException.class, () -> customers.recordRepayment(operationId, shop,
                customer.id(), 301, PaymentMethod.MOMO, "MM-14", device, actor));
        assertThrows(IllegalArgumentException.class, () -> customers.recordRepayment(UUID.randomUUID(), shop,
                customer.id(), 701, PaymentMethod.CASH, null, device, actor));
        assertThrows(IllegalArgumentException.class, () -> customers.recordRepayment(UUID.randomUUID(), shop,
                customer.id(), 1, PaymentMethod.MOMO, " ", device, actor));

        var history = customers.history(shop, customer.id());
        assertEquals(2, history.size());
        assertTrue(history.stream().anyMatch(entry -> entry.kind() == CustomerHistoryEntry.Kind.CREDIT_SALE
                && entry.receiptNumber().equals("CREDIT-1")));
        assertTrue(history.stream().anyMatch(entry -> entry.kind() == CustomerHistoryEntry.Kind.REPAYMENT
                && entry.reference().equals("MM-14")));
    }

    @Test void concurrentRetriesWithOneRepaymentOperationIdInsertOnlyOnePayment() throws Exception {
        Customer customer = customers.create(shop, "Concurrent", null);
        sales.makeSale(UUID.randomUUID(), shop, device, "CONCURRENT-CREDIT",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)), new Payment.Credit(customer.id()));
        UUID operationId = UUID.randomUUID();
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> customers.recordRepayment(operationId, shop, customer.id(), 100,
                    PaymentMethod.CASH, null, device, actor));
            var second = workers.submit(() -> customers.recordRepayment(operationId, shop, customer.id(), 100,
                    PaymentMethod.CASH, null, device, actor));
            var results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertEquals(1, results.stream().filter(RepaymentResult::replayed).count());
            assertEquals(400, customers.balance(shop, customer.id()));
            try (var connection = database.open(); var query = connection.prepareStatement(
                    "SELECT COUNT(*) FROM debt_payments WHERE id = ?")) {
                query.setString(1, operationId.toString());
                try (var rows = query.executeQuery()) {
                    assertTrue(rows.next());
                    assertEquals(1, rows.getInt(1));
                }
            }
        }
    }

    @Test void voidingCreditRemovesDebtButRefusesWhenRepaymentsWouldMakeItNegative() throws Exception {
        Customer clear = customers.create(shop, "Clear", null);
        UUID clearSale = UUID.randomUUID();
        sales.makeSale(clearSale, shop, device, "CREDIT-2", List.of(new SaleItemRequest(rice.id(), 1_000, null)),
                new Payment.Credit(clear.id()));
        assertEquals(500, customers.balance(shop, clear.id()));
        sales.voidSale(UUID.randomUUID(), shop, clearSale, device, actor, "Wrong customer");
        assertEquals(0, customers.balance(shop, clear.id()));
        var cancelledHistory = customers.history(shop, clear.id());
        assertEquals(1, cancelledHistory.size());
        assertEquals(CustomerHistoryEntry.Kind.CREDIT_SALE, cancelledHistory.getFirst().kind());
        assertTrue(cancelledHistory.getFirst().cancelled());

        Customer repaid = customers.create(shop, "Repaid", null);
        UUID repaidSale = UUID.randomUUID();
        sales.makeSale(repaidSale, shop, device, "CREDIT-3", List.of(new SaleItemRequest(rice.id(), 1_000, null)),
                new Payment.Credit(repaid.id()));
        customers.recordRepayment(UUID.randomUUID(), shop, repaid.id(), 100, PaymentMethod.CASH, null, device, actor);
        long stockBefore = stock.current(shop, rice.id()).quantityMilli();
        assertThrows(IllegalStateException.class, () -> sales.voidSale(UUID.randomUUID(), shop,
                repaidSale, device, actor, "Already repaid"));
        assertEquals(400, customers.balance(shop, repaid.id()));
        assertEquals(stockBefore, stock.current(shop, rice.id()).quantityMilli());
        assertEquals(SaleStatus.PAID, sales.getSaleState(shop, repaidSale).orElseThrow().status());
        assertFalse(customers.history(shop, repaid.id()).getFirst().cancelled());
    }

    @Test void aFailedCreditCheckoutLeavesNoSalePaymentOrStockChange() throws Exception {
        Customer customer = customers.create(shop, "Invalid target", null);
        long before = stock.current(shop, rice.id()).quantityMilli();
        UUID saleId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> sales.makeSale(saleId, shop, device, "TOO-MUCH",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)), new Payment.Credit(UUID.randomUUID())));
        assertThrows(IllegalStateException.class, () -> sales.makeSale(UUID.randomUUID(), shop, device, "TOO-MUCH",
                List.of(new SaleItemRequest(rice.id(), 50_000, null)), new Payment.Credit(customer.id())));
        assertTrue(sales.getSale(shop, saleId).isEmpty());
        assertEquals(before, stock.current(shop, rice.id()).quantityMilli());
        assertEquals(0, customers.balance(shop, customer.id()));
        assertTrue(salesRepository().findPayment(shop, saleId).isEmpty());
    }

    @Test void migrationTwelveBackfillsCashPaymentsAndProtectsPaymentLedgers() throws Exception {
        UUID legacySale = UUID.randomUUID();
        UUID legacyMomoSale = UUID.randomUUID();
        UUID legacyCreditSale = UUID.randomUUID();
        sales.makeCashSale(legacySale, shop, device, "LEGACY-CASH",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)));

        try (var connection = database.open(); var statement = connection.createStatement()) {
            statement.execute("""
                    INSERT INTO sales (id, shop_id, receipt_number, device_id, payment_method, total_amount, created_at)
                    VALUES ('%s', '%s', 'LEGACY-MOMO', '%s', 'momo', 700, '2026-11-02T10:00:00Z')
                    """.formatted(legacyMomoSale, shop, device));
            statement.execute("""
                    INSERT INTO sale_items (id, sale_id, product_id, product_reference, product_name, unit,
                                            quantity_milli, unit_price, subtotal)
                    VALUES ('%s', '%s', '%s', '%s', 'Riz', 'piece', 1000, 700, 700)
                    """.formatted(UUID.randomUUID(), legacyMomoSale, rice.id(), rice.reference()));
            statement.execute("""
                    INSERT INTO sales (id, shop_id, receipt_number, device_id, payment_method, total_amount, created_at)
                    VALUES ('%s', '%s', 'LEGACY-CREDIT', '%s', 'credit', 900, '2026-11-02T11:00:00Z')
                    """.formatted(legacyCreditSale, shop, device));
            statement.execute("""
                    INSERT INTO sale_items (id, sale_id, product_id, product_reference, product_name, unit,
                                            quantity_milli, unit_price, subtotal)
                    VALUES ('%s', '%s', '%s', '%s', 'Riz', 'piece', 1000, 900, 900)
                    """.formatted(UUID.randomUUID(), legacyCreditSale, rice.id(), rice.reference()));
            statement.execute("DROP TABLE purchase_items");
            statement.execute("DROP TABLE purchases");
            statement.execute("DROP TABLE suppliers");
            statement.execute("DROP TABLE debt_payments");
            statement.execute("DROP TABLE sale_payments");
            statement.execute("DROP TABLE customers");
            statement.execute("PRAGMA user_version = 11");
        }
        database.initialize();
        assertEquals(new Payment.Cash(), salesRepository().findPayment(shop, legacySale).orElseThrow());
        assertEquals(PaymentMethod.MOMO, sales.getSale(shop, legacyMomoSale).orElseThrow().paymentMethod());
        assertEquals(PaymentMethod.CREDIT, sales.getSale(shop, legacyCreditSale).orElseThrow().paymentMethod());
        assertTrue(salesRepository().findPayment(shop, legacyMomoSale).isEmpty());
        assertTrue(salesRepository().findPayment(shop, legacyCreditSale).isEmpty());
        try (var connection = database.open(); var query = connection.prepareStatement("""
                SELECT sale_id, customer_id, momo_reference, legacy_details_missing
                FROM sale_payments WHERE sale_id IN (?, ?)
                """)) {
            query.setString(1, legacyMomoSale.toString());
            query.setString(2, legacyCreditSale.toString());
            try (var rows = query.executeQuery()) {
                int found = 0;
                while (rows.next()) {
                    found++;
                    assertNull(rows.getString("customer_id"));
                    assertNull(rows.getString("momo_reference"));
                    assertEquals(1, rows.getInt("legacy_details_missing"));
                }
                assertEquals(2, found);
            }
        }
        try (var connection = database.open(); var statement = connection.createStatement()) {
            assertThrows(SQLException.class, () -> statement.executeUpdate("UPDATE sale_payments SET momo_reference = 'edit'"));
            assertThrows(SQLException.class, () -> statement.executeUpdate("DELETE FROM sale_payments"));
        }

        Customer customer = customers.create(shop, "Ledger", null);
        sales.makeSale(UUID.randomUUID(), shop, device, "LEDGER-CREDIT",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)), new Payment.Credit(customer.id()));
        customers.recordRepayment(UUID.randomUUID(), shop, customer.id(), 100, PaymentMethod.CASH, null, device, actor);
        try (var connection = database.open(); var statement = connection.createStatement()) {
            assertThrows(SQLException.class, () -> statement.executeUpdate("UPDATE debt_payments SET amount = 1"));
            assertThrows(SQLException.class, () -> statement.executeUpdate("DELETE FROM debt_payments"));
        }
    }

    @Test void failedMigrationTwelveRollsBackAllNewTablesAndCanBeRetried() throws Exception {
        UUID legacySale = UUID.randomUUID();
        sales.makeCashSale(legacySale, shop, device, "MIGRATION-ROLLBACK",
                List.of(new SaleItemRequest(rice.id(), 1_000, null)));
        try (var connection = database.open(); var statement = connection.createStatement()) {
            statement.execute("DROP TABLE purchase_items");
            statement.execute("DROP TABLE purchases");
            statement.execute("DROP TABLE suppliers");
            statement.execute("DROP TABLE debt_payments");
            statement.execute("DROP TABLE sale_payments");
            statement.execute("DROP TABLE customers");
            statement.execute("CREATE TABLE debt_payments (unexpected TEXT)");
            statement.execute("PRAGMA user_version = 11");
        }

        assertThrows(SQLException.class, database::initialize);
        try (var connection = database.open(); var statement = connection.createStatement()) {
            try (var version = statement.executeQuery("PRAGMA user_version")) {
                assertTrue(version.next());
                assertEquals(11, version.getInt(1));
            }
            try (var tables = statement.executeQuery("""
                    SELECT COUNT(*) FROM sqlite_master WHERE type = 'table'
                    AND name IN ('customers', 'sale_payments')
                    """)) {
                assertTrue(tables.next());
                assertEquals(0, tables.getInt(1));
            }
            assertEquals(1, sales.listSales(shop).stream().filter(sale -> sale.id().equals(legacySale)).count());
            statement.execute("DROP TABLE debt_payments");
        }
        database.initialize();
        assertEquals(new Payment.Cash(), salesRepository().findPayment(shop, legacySale).orElseThrow());
    }

    private SqliteSaleRepository salesRepository() { return new SqliteSaleRepository(database); }
}

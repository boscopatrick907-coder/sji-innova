package cm.sji.innova.mysql;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.persistence.*;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.core.supplier.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests with MySQL run only when CELLA_TEST_MYSQL_URL names an EMPTY test database
 * (user CELLA_TEST_MYSQL_USER, password CELLA_TEST_MYSQL_PASSWORD). The Linux build does it each time.
 */
class MySqlCopyTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID(), device = UUID.randomUUID(), person = UUID.randomUUID();
    private Path file;
    private SaleService sales;
    private CustomerService customers;
    private UUID rice, debtor;

    @BeforeEach void makeAShop() throws Exception {
        file = directory.resolve("cella.db");
        var db = new SqliteDatabase(file);
        db.initialize();
        var catalog = new SqliteProductRepository(db);
        rice = new ProductService(catalog)
                .create(shop, "Riz parfumé 5 kg", 4_500, null, 3_800L, "Épicerie", "bag", Map.of("Couleur", "Bleu", "couleur", "Vert")).id();
        new StockService(new SqliteStockRepository(db)).receive(UUID.randomUUID(), shop, rice, device, 10_000, "Livraison");
        sales = new SaleService(new SqliteSaleRepository(db), catalog);
        customers = new CustomerService(new SqliteCustomerRepository(db));
        debtor = customers.create(shop, "Mme Ngono", null).id();
        sell("REC-CASH", new Payment.Cash());
        sell("REC-MOMO", new Payment.Momo("MP-1"));
        sell("REC-CREDIT", new Payment.Credit(debtor));
        customers.recordRepayment(UUID.randomUUID(), shop, debtor, 1_000, PaymentMethod.CASH, null, device, person);
        UUID mistake = sell("REC-VOID", new Payment.Cash());
        SupplierService suppliers = new SupplierService(new SqliteSupplierRepository(db, person));
        suppliers.buy(UUID.randomUUID(), shop, suppliers.create(shop, "Grossiste Mballa", "699124580").id(), device,
                "FACT-0458", List.of(new PurchaseLine(rice, 2_000, 3_900)));
        sales.voidSale(UUID.randomUUID(), shop, mistake, device, person, "Erreur de quantité");
    }

    private UUID sell(String receipt, Payment payment) throws SQLException {
        UUID id = UUID.randomUUID();
        sales.makeSale(id, shop, device, receipt, List.of(new SaleItemRequest(rice, 1_000)), payment);
        return id;
    }

    @Test @EnabledIfEnvironmentVariable(named = "CELLA_TEST_MYSQL_URL", matches = ".+")
    void aShopIsCopiedAndASecondCopyReplacesTheFirst() throws Exception {
        byte[] before = Files.readAllBytes(file);
        try (var mysql = mysql()) {
            Map<String, Integer> copied = copy(mysql);
            assertEquals(4, copied.get("sales"));
            assertEquals(2, copied.get("product_specifications"));
            assertEquals(1, copied.get("sale_void_items"));
            assertEquals(1, copied.get("audit_log"));
            assertEquals("Riz parfumé 5 kg", text(mysql, "SELECT name FROM products WHERE shop_id = '" + shop + "'"));
            assertEquals("9000", text(mysql, "SELECT current_stock_milli FROM products WHERE id = '" + rice + "'"));
            assertEquals(1, copied.get("purchases"));
            assertEquals("Grossiste Mballa 7800 delivery", text(mysql, """
                    SELECT CONCAT(f.name, ' ', p.total_amount, ' ', m.type) FROM purchases p
                    JOIN suppliers f ON f.id = p.supplier_id JOIN purchase_items i ON i.purchase_id = p.id
                    JOIN stock_movements m ON m.id = i.movement_id WHERE p.shop_id = '%s'""".formatted(shop)));
            // The debt, calculated by MySQL with a join, is the debt that Cella shows.
            assertEquals(String.valueOf(customers.balance(shop, debtor)), text(mysql, """
                    SELECT SUM(s.total_amount) - (SELECT SUM(amount) FROM debt_payments WHERE customer_id = p.customer_id)
                    FROM sales s JOIN sale_payments p ON p.sale_id = s.id
                    LEFT JOIN sale_events v ON v.sale_id = s.id AND v.type = 'voided'
                    WHERE p.customer_id = '%s' AND v.id IS NULL GROUP BY p.customer_id""".formatted(debtor)));
        }
        assertArrayEquals(before, Files.readAllBytes(file), "Copying does not change the shop");

        sell("REC-LATER", new Payment.Cash());
        try (var mysql = mysql()) {
            assertEquals(5, copy(mysql).get("sales"));
            assertEquals("5", text(mysql, "SELECT COUNT(*) FROM sales WHERE shop_id = '" + shop + "'"));
        }
    }

    @Test @EnabledIfEnvironmentVariable(named = "CELLA_TEST_MYSQL_URL", matches = ".+")
    void afterAFailureThePreviousCopyIsStillComplete() throws Exception {
        try (var mysql = mysql()) { copy(mysql); }
        sell("REC-LATER", new Payment.Cash());
        UUID other = UUID.randomUUID();
        String taken = "SELECT id FROM sales WHERE receipt_number = 'REC-LATER'";
        String id;
        try (var saved = DriverManager.getConnection("jdbc:sqlite:" + file)) { id = text(saved, taken); }
        try (var mysql = mysql()) {
            // Another shop already uses this ID, so the last sale is refused in the middle of the copy.
            mysql.createStatement().execute("INSERT INTO sales VALUES ('" + id + "', '" + other
                    + "', 'R', '" + device + "', 'cash', 1, NOW(6))");
            assertThrows(SQLException.class, () -> copy(mysql));
        }
        try (var mysql = mysql()) {
            assertEquals("4", text(mysql, "SELECT COUNT(*) FROM sales WHERE shop_id = '" + shop + "'"));
            assertEquals("4", text(mysql, "SELECT COUNT(*) FROM sale_items i JOIN sales s ON s.id = i.sale_id"
                    + " WHERE s.shop_id = '" + shop + "'"));
            assertEquals("1", text(mysql, "SELECT COUNT(*) FROM sales WHERE shop_id = '" + other + "'"),
                    "The other shop is untouched");
        }
    }

    @Test void theShopIsOpenedReadOnly() throws Exception {
        try (var opened = MySqlCopy.openShop(file); var statement = opened.createStatement()) {
            assertThrows(SQLException.class, () -> statement.execute("CREATE TABLE changed (id TEXT)"));
        }
    }

    @Test void aMissingOrOlderShopIsRefusedWithoutCreatingAFile() throws Exception {
        Path missing = directory.resolve("nothing.db");
        assertThrows(IllegalArgumentException.class, () -> MySqlCopy.openShop(missing));
        assertFalse(Files.exists(missing));
        try (var older = DriverManager.getConnection("jdbc:sqlite:" + file); var statement = older.createStatement()) {
            statement.execute("PRAGMA user_version = 4");
        }
        String message = assertThrows(IllegalArgumentException.class, () -> MySqlCopy.openShop(file)).getMessage();
        assertTrue(message.contains("version 4"), message);
    }

    @Test void pinAndRecoveryCodesHaveNoColumnInMySql() throws Exception {
        for (String create : MySqlCopy.statements()) {
            assertFalse(create.contains("pin_hash") || create.contains("recovery_hash"), create);
        }
        assertEquals(16, MySqlCopy.statements().size());
    }

    private Map<String, Integer> copy(Connection mysql) throws Exception {
        try (var opened = MySqlCopy.openShop(file)) { return MySqlCopy.copy(opened, mysql, shop); }
    }

    private static Connection mysql() throws SQLException {
        return DriverManager.getConnection(System.getenv("CELLA_TEST_MYSQL_URL"),
                System.getenv("CELLA_TEST_MYSQL_USER"), System.getenv("CELLA_TEST_MYSQL_PASSWORD"));
    }

    private static String text(Connection connection, String query) throws SQLException {
        try (var statement = connection.createStatement(); var row = statement.executeQuery(query)) {
            assertTrue(row.next(), query);
            return row.getString(1);
        }
    }
}

package cm.sji.innova.core.persistence;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.customer.*;
import cm.sji.innova.core.product.*;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.staff.*;
import cm.sji.innova.core.stock.*;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StaffTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID(), device = UUID.randomUUID();
    private Instant now = Instant.parse("2026-12-26T08:00:00Z");
    private SqliteDatabase database;
    private StaffDirectory staff;
    private StaffDirectory.OwnerAccess access;
    private StaffMember owner, cashier;

    @BeforeEach void aShopWithAnOwnerAndACashier() throws Exception {
        database = new SqliteDatabase(directory.resolve("cella.db"));
        database.initialize();
        staff = directory();
        access = staff.createOwner(shop, " Awa ", "4826");
        owner = access.owner();
        cashier = staff.addCashier(shop, owner.id(), "Jean", "7391");
    }

    private StaffDirectory directory() {
        return new SqliteStaffDirectory(database, new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now; }
        });
    }

    @Test void peopleSignInWithTheirOwnPinAndNoPinIsStored() throws Exception {
        assertEquals("Awa", owner.name());
        assertEquals(new SignInResult.SignedIn(owner), staff.signIn(shop, owner.id(), "4826"));
        assertEquals(new SignInResult.SignedIn(cashier), staff.signIn(shop, cashier.id(), "7391"));
        assertInstanceOf(SignInResult.WrongPin.class, staff.signIn(shop, cashier.id(), "4826"));
        try (var connection = database.open(); var rows = connection.createStatement().executeQuery("SELECT * FROM staff")) {
            while (rows.next()) {
                for (String secret : List.of("4826", "7391", access.recoveryCode(), access.recoveryCode().replace("-", ""))) {
                    assertNotEquals(secret, rows.getString("pin_hash"));
                    assertNotEquals(secret, rows.getString("recovery_hash"));
                }
                assertTrue(rows.getString("pin_hash").startsWith("210000:"));
            }
        }
    }

    @Test void wrongPinsLockForLongerEachTimeAndRestartingDoesNotHelp() throws Exception {
        for (int left = 4; left > 0; left--) {
            assertEquals(new SignInResult.WrongPin(left), staff.signIn(shop, cashier.id(), "0000"));
        }
        assertEquals(new SignInResult.Locked(60), staff.signIn(shop, cashier.id(), "0000"));
        staff = directory();
        now = now.plusSeconds(20);
        assertEquals(new SignInResult.Locked(40), staff.signIn(shop, cashier.id(), "7391"), "Even the right PIN waits");
        assertInstanceOf(SignInResult.SignedIn.class, staff.signIn(shop, owner.id(), "4826"), "Others are not blocked");
        now = now.plusSeconds(41);
        assertEquals(new SignInResult.Locked(120), staff.signIn(shop, cashier.id(), "0000"));
        now = now.minus(Duration.ofDays(900));
        assertInstanceOf(SignInResult.SignedIn.class, staff.signIn(shop, cashier.id(), "7391"), "A corrected clock locks nobody out");
        assertEquals(new SignInResult.WrongPin(4), staff.signIn(shop, cashier.id(), "0000"), "Success resets the count");
    }

    @Test void theRecoveryCodeWorksOnceAndIsReplaced() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> staff.recoverOwner(shop, "WRONG-CODE", "5937"));
        assertInstanceOf(SignInResult.SignedIn.class, staff.signIn(shop, owner.id(), "4826"));
        var renewed = staff.recoverOwner(shop, access.recoveryCode().toLowerCase(Locale.ROOT).replace("-", " "), "5937");
        assertInstanceOf(SignInResult.SignedIn.class, staff.signIn(shop, owner.id(), "5937"));
        assertInstanceOf(SignInResult.WrongPin.class, staff.signIn(shop, owner.id(), "4826"));
        assertThrows(IllegalArgumentException.class, () -> staff.recoverOwner(shop, access.recoveryCode(), "6048"));
        String replaced = staff.newRecoveryCode(shop, owner.id());
        assertThrows(IllegalArgumentException.class, () -> staff.recoverOwner(shop, renewed.recoveryCode(), "6048"));
        assertThrows(PermissionDeniedException.class, () -> staff.newRecoveryCode(shop, cashier.id()));
        staff.recoverOwner(shop, replaced, "6048");
    }

    @Test void onlyTheOwnerManagesPeopleAndNobodyIsDeleted() throws Exception {
        assertThrows(IllegalStateException.class, () -> staff.createOwner(shop, "Paul", "5937"));
        assertThrows(PermissionDeniedException.class, () -> staff.addCashier(shop, cashier.id(), "Paul", "5937"));
        assertThrows(PermissionDeniedException.class, () -> staff.changePin(shop, cashier.id(), owner.id(), "5937"));
        assertThrows(IllegalArgumentException.class, () -> staff.addCashier(shop, owner.id(), "JEAN", "5937"));
        for (String weak : List.of("123", "1111", "1234", "9876", "12a4", "123456789")) {
            assertThrows(IllegalArgumentException.class, () -> staff.addCashier(shop, owner.id(), "Paul", weak), weak);
        }
        assertThrows(IllegalArgumentException.class, () -> staff.setActive(shop, owner.id(), owner.id(), false));
        staff.setActive(shop, owner.id(), cashier.id(), false);
        assertThrows(PermissionDeniedException.class, () -> staff.signIn(shop, cashier.id(), "7391"));
        staff.setActive(shop, owner.id(), cashier.id(), true);
        staff.changePin(shop, owner.id(), cashier.id(), "8462");
        assertInstanceOf(SignInResult.SignedIn.class, staff.signIn(shop, cashier.id(), "8462"));
        try (var connection = database.open(); var statement = connection.createStatement()) {
            assertThrows(SQLException.class, () -> statement.executeUpdate("DELETE FROM staff"));
        }
        assertEquals(List.of(), staff.list(UUID.randomUUID()));
    }

    @Test void aCashierSellsAndReceivesButTheServicesRefuseTheRest() throws Exception {
        var allProducts = new ProductService(new SqliteProductRepository(database));
        var soap = allProducts.create(shop, "Savon", 500, null, 300L, null, "piece", Map.of());
        var products = new ProductService(StaffPermissions.products(new SqliteProductRepository(database), cashier));
        var stock = new StockService(StaffPermissions.stock(new SqliteStockRepository(database, cashier.id()), cashier));
        var sales = new SaleService(StaffPermissions.sales(new SqliteSaleRepository(database, cashier.id()), cashier),
                new SqliteProductRepository(database));

        assertNull(products.list(shop).getFirst().costPrice(), "A cashier never receives the buying price");
        stock.receive(UUID.randomUUID(), shop, soap.id(), device, 10_000, "Delivery");
        UUID sale = UUID.randomUUID();
        sales.makeCashSale(sale, shop, device, "R-1", List.of(new SaleItemRequest(soap.id(), 2_000)));
        assertEquals(cashier.id(), new SqliteSaleRepository(database).listEvents(shop, sale).getFirst().performedBy());
        try (var connection = database.open(); var rows = connection.createStatement().executeQuery(
                "SELECT performed_by FROM stock_movements WHERE type = 'delivery'")) {
            assertTrue(rows.next());
            assertEquals(cashier.id().toString(), rows.getString(1));
        }

        assertThrows(PermissionDeniedException.class, () -> products.create(shop, "Riz", 100));
        assertThrows(PermissionDeniedException.class, () -> products.archive(shop, soap.id()));
        assertThrows(PermissionDeniedException.class, () -> stock.adjust(UUID.randomUUID(), shop, soap.id(), device, -1_000, "Lost"));
        assertThrows(PermissionDeniedException.class, () -> stock.setMinimum(shop, soap.id(), 1_000));
        assertThrows(PermissionDeniedException.class, () -> sales.voidCashSale(UUID.randomUUID(), shop, sale, device, cashier.id(), "Error"));
        assertEquals(8_000, stock.current(shop, soap.id()).quantityMilli());

        var ownerSales = new SaleService(StaffPermissions.sales(new SqliteSaleRepository(database, owner.id()), owner),
                new SqliteProductRepository(database));
        assertThrows(IllegalArgumentException.class, () -> ownerSales.voidCashSale(UUID.randomUUID(), shop, sale, device, cashier.id(), "Error"));
        ownerSales.voidCashSale(UUID.randomUUID(), shop, sale, device, owner.id(), "Error");
        assertEquals(10_000, stock.current(shop, soap.id()).quantityMilli());
    }

    @Test void aCashierCanAddCustomersSellOnCreditAndRecordRepaymentsButCannotEditCustomers() throws Exception {
        Product soap = new ProductService(new SqliteProductRepository(database)).create(shop, "Credit soap", 500);
        var cashiers = new CustomerService(StaffPermissions.customers(new SqliteCustomerRepository(database), cashier));
        var owners = new CustomerService(StaffPermissions.customers(new SqliteCustomerRepository(database), owner));
        Customer customer = cashiers.create(shop, "Nadia", null);
        assertThrows(PermissionDeniedException.class, () -> cashiers.edit(customer, "Edited by cashier", null));
        assertEquals("Nadia", customersAll().find(shop, customer.id()).orElseThrow().name());

        new StockService(new SqliteStockRepository(database, cashier.id()))
                .receive(UUID.randomUUID(), shop, soap.id(), device, 3_000, "Delivery");
        var sales = new SaleService(StaffPermissions.sales(new SqliteSaleRepository(database, cashier.id()), cashier),
                new SqliteProductRepository(database));
        sales.makeSale(UUID.randomUUID(), shop, device, "CREDIT-R-1",
                List.of(new SaleItemRequest(soap.id(), 2_000, null)), new Payment.Credit(customer.id()));
        assertEquals(1_000, cashiers.balance(shop, customer.id()));

        UUID operationId = UUID.randomUUID();
        cashiers.recordRepayment(operationId, shop, customer.id(), 200,
                PaymentMethod.CASH, null, device, cashier.id());
        assertEquals(800, cashiers.balance(shop, customer.id()));
        assertThrows(IllegalArgumentException.class, () -> cashiers.recordRepayment(UUID.randomUUID(), shop,
                customer.id(), 100, PaymentMethod.CASH, null, device, owner.id()));
        assertThrows(IllegalArgumentException.class, () -> cashiers.balance(UUID.randomUUID(), customer.id()));

        Customer edited = owners.edit(customer, "Nadia M.", "670000000");
        assertEquals("Nadia M.", edited.name());
        assertEquals(2, edited.version());
    }

    private CustomerRepository customersAll() { return new SqliteCustomerRepository(database); }

    @Test void aShopFromBeforeLoginsKeepsItsRecords() throws Exception {
        var stock = new StockService(new SqliteStockRepository(database));
        var soap = new ProductService(new SqliteProductRepository(database)).create(shop, "Savon", 500);
        stock.receive(UUID.randomUUID(), shop, soap.id(), device, 3_000, "Delivery");
        try (var connection = database.open(); var statement = connection.createStatement()) {
            statement.execute("DROP TABLE purchase_items");
            statement.execute("DROP TABLE purchases");
            statement.execute("DROP TABLE suppliers");
            statement.execute("DROP TABLE debt_payments");
            statement.execute("DROP TABLE sale_payments");
            statement.execute("DROP TABLE customers");
            statement.execute("DROP TABLE staff");
            statement.execute("ALTER TABLE stock_movements DROP COLUMN performed_by");
            statement.execute("PRAGMA user_version = 10");
        }
        database.initialize();
        assertEquals(List.of(), staff.list(shop));
        assertEquals(3_000, stock.current(shop, soap.id()).quantityMilli());
        assertEquals(1, stock.history(shop, soap.id()).size());
        staff.createOwner(shop, "Awa", "4826");
    }
}

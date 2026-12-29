package cm.sji.innova.core.persistence;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.staff.PermissionDeniedException;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.core.stock.StockMovement;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.core.supplier.*;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SupplierPurchaseTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private SqliteDatabase database;
    private SupplierService suppliers;
    private ProductService products;
    private StockService stock;
    private Supplier kamga;
    private Product soap;
    private Product rice;

    @BeforeEach void openShop() throws Exception {
        database = new SqliteDatabase(directory.resolve("cella.db"));
        database.initialize();
        suppliers = new SupplierService(new SqliteSupplierRepository(database, null));
        products = new ProductService(new SqliteProductRepository(database));
        stock = new StockService(new SqliteStockRepository(database));
        kamga = suppliers.create(shop, " Ets Kamga ", " 677 00 11 22 ");
        soap = products.create(shop, "Savon", 500);
        rice = products.create(shop, "Riz", 700, null, 500L, null, "kg", Map.of());
    }

    @Test void aPurchaseAddsEveryLineToTheStockAndKeepsThePriceOfThatDay() throws Exception {
        assertEquals("Ets Kamga", kamga.name());
        assertEquals("677 00 11 22", kamga.phone());
        stock.receive(UUID.randomUUID(), shop, soap.id(), device, 2_000, "Opening");
        Purchase saved = buy(UUID.randomUUID(), " FACT-12 ", line(soap, 10_000, 350), line(rice, 1_500, 333));

        assertEquals("FACT-12", saved.reference());
        assertEquals(3_500 + 500, saved.total(), "1.5 kg at 333 is 499.5, rounded to 500");
        assertEquals(12_000, stock.current(shop, soap.id()).quantityMilli());
        assertEquals(1_500, stock.current(shop, rice.id()).quantityMilli());
        StockMovement movement = stock.history(shop, rice.id()).getFirst();
        assertEquals(StockMovement.Type.DELIVERY, movement.type());
        assertEquals("Ets Kamga - FACT-12", movement.reason());

        products.update(soap, null, "Savon neuf", 600, null, null, null, Map.of());
        assertEquals(List.of(saved), suppliers.purchases(shop, kamga.id()));
        assertEquals("Savon", saved.items().getFirst().productName());
        SupplierSummary summary = suppliers.list(shop).getFirst();
        assertEquals(4_000, summary.totalBought());
        assertEquals(saved.createdAt(), summary.lastPurchase());
    }

    @Test void tryingAgainSavesOnlyOnceAndAnotherPurchaseCannotReuseTheSameId() throws Exception {
        UUID operation = UUID.randomUUID();
        Purchase first = buy(operation, null, line(soap, 5_000, 350));
        assertEquals(first, buy(operation, "  ", line(soap, 5_000, 350)));
        assertEquals(5_000, stock.current(shop, soap.id()).quantityMilli());
        assertThrows(IllegalArgumentException.class, () -> buy(operation, null, line(soap, 6_000, 350)));
        assertThrows(IllegalArgumentException.class, () -> buy(operation, "F-1", line(soap, 5_000, 350)));
        assertEquals(1, suppliers.purchases(shop, kamga.id()).size());
    }

    @Test void oneRefusedLineCancelsTheWholePurchase() throws Exception {
        Product gone = products.create(shop, "Ancien", 100);
        products.archive(shop, gone.id());
        Product elsewhere = products.create(UUID.randomUUID(), "Autre boutique", 100);
        for (PurchaseLine refused : List.of(line(soap, 1_500, 100), line(gone, 1_000, 100), line(elsewhere, 1_000, 100),
                line(rice, Long.MAX_VALUE, 0))) {
            assertThrows(IllegalArgumentException.class, () -> buy(UUID.randomUUID(), null, line(rice, 1_000, 500), refused));
        }
        assertThrows(IllegalArgumentException.class, () -> buy(UUID.randomUUID(), null, line(rice, Long.MAX_VALUE, 5_000)));
        assertThrows(IllegalArgumentException.class, () -> buy(UUID.randomUUID(), null));
        assertThrows(IllegalArgumentException.class, () -> line(rice, 0, 500));
        assertThrows(IllegalArgumentException.class, () -> line(rice, 1_000, -1));
        assertEquals(0, stock.current(shop, rice.id()).quantityMilli());
        assertTrue(stock.history(shop, rice.id()).isEmpty());
        assertTrue(suppliers.purchases(shop, kamga.id()).isEmpty());
    }

    @Test void twoPurchasesAtTheSameTimeAreBothCounted() throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            Callable<Purchase> work = () -> buy(UUID.randomUUID(), null, line(soap, 1_000, 10), line(soap, 1_000, 20));
            for (var done : workers.invokeAll(List.of(work, work, work, work))) done.get();
        }
        assertEquals(8_000, stock.current(shop, soap.id()).quantityMilli());
        assertEquals(120, suppliers.list(shop).getFirst().totalBought());
    }

    @Test void savedPurchasesCannotBeChangedOrDeleted() throws Exception {
        buy(UUID.randomUUID(), null, line(soap, 1_000, 10));
        try (var connection = database.open(); var statement = connection.createStatement()) {
            for (String change : List.of("UPDATE purchases SET total_amount = 1", "DELETE FROM purchases",
                    "UPDATE purchase_items SET unit_cost = 1", "DELETE FROM purchase_items", "DELETE FROM suppliers")) {
                assertThrows(SQLException.class, () -> statement.executeUpdate(change), change);
            }
        }
    }

    @Test void editingUsesTheNewestVersionAndAnotherShopSeesNothing() throws Exception {
        Supplier edited = suppliers.edit(kamga, "Kamga et fils", "");
        assertNull(edited.phone());
        assertThrows(IllegalStateException.class, () -> suppliers.edit(kamga, "Ancien nom", null));
        assertThrows(IllegalArgumentException.class, () -> suppliers.create(shop, "  ", null));
        UUID other = UUID.randomUUID();
        assertTrue(suppliers.list(other).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> suppliers.purchases(other, kamga.id()));
        assertThrows(IllegalArgumentException.class, () -> suppliers.buy(UUID.randomUUID(), other, kamga.id(), device, null,
                List.of(line(soap, 1_000, 10))));
    }

    @Test void onlyTheOwnerSeesSuppliersAndTheirNameIsOnThePurchase() throws Exception {
        SqliteStaffDirectory staff = new SqliteStaffDirectory(database);
        StaffMember owner = staff.createOwner(shop, "Awa", "4826").owner();
        StaffMember cashier = staff.addCashier(shop, owner.id(), "Jean", "7391");
        SupplierService forCashier = as(cashier);
        assertThrows(PermissionDeniedException.class, () -> forCashier.list(shop));
        assertThrows(PermissionDeniedException.class, () -> forCashier.create(shop, "X", null));
        assertThrows(PermissionDeniedException.class, () -> forCashier.edit(kamga, "X", null));
        assertThrows(PermissionDeniedException.class, () -> forCashier.purchases(shop, kamga.id()));
        assertThrows(PermissionDeniedException.class, () -> forCashier.buy(UUID.randomUUID(), shop, kamga.id(), device, null,
                List.of(line(soap, 1_000, 10))));
        as(owner).buy(UUID.randomUUID(), shop, kamga.id(), device, null, List.of(line(soap, 1_000, 10)));
        try (var connection = database.open(); var statement = connection.createStatement(); var rows = statement.executeQuery(
                "SELECT p.performed_by, m.performed_by FROM purchases p JOIN purchase_items i ON i.purchase_id = p.id "
                        + "JOIN stock_movements m ON m.id = i.movement_id")) {
            assertTrue(rows.next());
            assertEquals(owner.id().toString(), rows.getString(1));
            assertEquals(owner.id().toString(), rows.getString(2));
        }
    }

    @Test void aShopFromVersionTwelveKeepsItsStockAndGetsSuppliers() throws Exception {
        stock.receive(UUID.randomUUID(), shop, soap.id(), device, 4_000, "Avant");
        try (var connection = database.open(); var statement = connection.createStatement()) {
            for (String table : List.of("purchase_items", "purchases", "suppliers")) statement.execute("DROP TABLE " + table);
            statement.execute("PRAGMA user_version = 12");
        }
        database.initialize();
        assertTrue(suppliers.list(shop).isEmpty());
        kamga = suppliers.create(shop, "Ets Kamga", null);
        buy(UUID.randomUUID(), null, line(soap, 1_000, 10));
        assertEquals(5_000, stock.current(shop, soap.id()).quantityMilli());
    }

    private SupplierService as(StaffMember member) {
        return new SupplierService(StaffPermissions.suppliers(new SqliteSupplierRepository(database, member.id()), member));
    }

    private Purchase buy(UUID operation, String reference, PurchaseLine... lines) throws SQLException {
        return suppliers.buy(operation, shop, kamga.id(), device, reference, List.of(lines));
    }

    private static PurchaseLine line(Product product, long quantity, long cost) { return new PurchaseLine(product.id(), quantity, cost); }
}

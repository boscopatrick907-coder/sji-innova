package cm.sji.innova.core.persistence;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.product.*;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.stock.StockService;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProductArchiveTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private SqliteDatabase database;
    private ProductService products;
    private StockService stock;
    private SaleService sales;
    private Product rice;

    @BeforeEach void open() throws Exception {
        database = new SqliteDatabase(directory.resolve("shop.db"));
        database.initialize();
        var repository = new SqliteProductRepository(database);
        products = new ProductService(repository);
        stock = new StockService(new SqliteStockRepository(database));
        sales = new SaleService(new SqliteSaleRepository(database), repository);
        rice = products.create(shop, "Riz", 500, null, 300L, "Alimentation", "piece", Map.of("Poids", "1 kg"));
    }

    @Test void archivedProductLeavesEveryListAndComesBackAsItWas() throws Exception {
        products.archive(shop, rice.id());
        products.archive(shop, rice.id());
        assertTrue(products.list(shop).isEmpty());
        assertTrue(stock.list(shop).isEmpty());
        Product off = products.listArchived(shop).getFirst();
        assertEquals(2, off.version(), "archiving twice counts once");
        assertEquals(rice.specifications(), off.specifications());
        products.restore(shop, rice.id());
        products.restore(shop, rice.id());
        assertTrue(products.listArchived(shop).isEmpty());
        Product back = products.list(shop).getFirst();
        assertEquals(new Product(rice.id(), shop, "Riz", 500, rice.createdAt(), back.updatedAt(), 3, null, 300L,
                "Alimentation", "piece", rice.specifications(), null, rice.reference()), back);
    }

    @Test void stockMustBeZeroEvenForAWriteThatSkipsTheService() throws Exception {
        stock.receive(UUID.randomUUID(), shop, rice.id(), device, 2000, "Livraison");
        assertEquals(2000, assertThrows(ProductHasStockException.class, () -> products.archive(shop, rice.id())).quantityMilli());
        assertEquals(1, products.list(shop).size());
        try (var connection = database.open(); var statement = connection.createStatement()) {
            assertThrows(SQLException.class, () -> statement.executeUpdate("UPDATE products SET archived_at = 'x'"));
        }
        stock.adjust(UUID.randomUUID(), shop, rice.id(), device, -2000, "Comptage");
        products.archive(shop, rice.id());
        assertEquals(2, stock.history(shop, rice.id()).size());
    }

    @Test void archivedProductCannotBeReceivedSoldOrEditedButAnOldReceiptCanBeRetried() throws Exception {
        UUID delivery = UUID.randomUUID();
        stock.receive(delivery, shop, rice.id(), device, 1000, "Livraison");
        stock.adjust(UUID.randomUUID(), shop, rice.id(), device, -1000, "Perte");
        Product read = products.list(shop).getFirst();
        products.archive(shop, rice.id());
        assertTrue(stock.receive(delivery, shop, rice.id(), device, 1000, "Livraison").replayed());
        assertThrows(IllegalArgumentException.class, () -> stock.receive(UUID.randomUUID(), shop, rice.id(), device, 1000, "Autre"));
        assertThrows(IllegalArgumentException.class, () -> stock.setMinimum(shop, rice.id(), 1000));
        assertThrows(IllegalArgumentException.class, () -> sales.makeCashSale(UUID.randomUUID(), shop, device, "REC-1",
                List.of(new SaleItemRequest(rice.id(), 1000, null))));
        assertThrows(ProductChangedException.class, () -> products.update(read, null, "Riz", 600, null, null, null, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> products.archive(UUID.randomUUID(), rice.id()));
        assertEquals(0, stock.current(shop, rice.id()).quantityMilli());
    }

    @Test void cancellingAnOldSalePutsTheProductBackOnSaleWithItsGoods() throws Exception {
        stock.receive(UUID.randomUUID(), shop, rice.id(), device, 1000, "Livraison");
        UUID sale = UUID.randomUUID();
        sales.makeCashSale(sale, shop, device, "REC-1", List.of(new SaleItemRequest(rice.id(), 1000, null)));
        products.archive(shop, rice.id());
        sales.voidCashSale(UUID.randomUUID(), shop, sale, device, UUID.randomUUID(), "Erreur");
        assertTrue(products.listArchived(shop).isEmpty());
        assertEquals(3, products.list(shop).getFirst().version());
        assertEquals(1000, stock.current(shop, rice.id()).quantityMilli());
    }

    @Test void versionNineShopUpgradesWithEveryProductStillOnSale() throws Exception {
        try (var connection = database.open(); var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE products DROP COLUMN archived_at");
            statement.execute("DROP TABLE purchase_items");
            statement.execute("DROP TABLE purchases");
            statement.execute("DROP TABLE suppliers");
            statement.execute("DROP TABLE debt_payments");
            statement.execute("DROP TABLE sale_payments");
            statement.execute("DROP TABLE customers");
            statement.execute("DROP TABLE staff");
            statement.execute("ALTER TABLE stock_movements DROP COLUMN performed_by");
            statement.execute("PRAGMA user_version = 9");
        }
        database.initialize();
        assertEquals(List.of(rice), products.list(shop));
        products.archive(shop, rice.id());
        assertEquals(1, products.listArchived(shop).size());
    }
}

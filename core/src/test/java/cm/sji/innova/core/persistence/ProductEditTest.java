package cm.sji.innova.core.persistence;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.product.*;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.stock.StockService;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProductEditTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private SqliteDatabase database;
    private SqliteProductRepository repository;
    private ProductService products;
    private ProductFamilyService families;
    private StockService stock;

    @BeforeEach void open() throws Exception {
        database = new SqliteDatabase(directory.resolve("shop.db"));
        database.initialize();
        repository = new SqliteProductRepository(database);
        products = new ProductService(repository);
        families = new ProductFamilyService(new SqliteProductFamilyRepository(database), products);
        stock = new StockService(new SqliteStockRepository(database));
    }

    private Product stored(UUID id) throws Exception {
        return products.list(shop).stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    private Product reprice(Product product, long price) throws Exception {
        return products.update(product, product.familyId(), product.name(), price, product.modelReference(),
                product.costPrice(), product.category(), product.specifications());
    }

    @Test void correctsEveryDetailAndKeepsIdentityUnitAndStock() throws Exception {
        var rice = families.create(shop, "Riz", null);
        Product original = products.create(shop, "Basmatti", 2800, "OLD", 2000L, "Divers", "bag",
                Map.of("Poids", "25 kg", "Marque", "X"));
        Product other = products.create(shop, "Savon", 500, null, null, null, "piece", Map.of("Odeur", "Citron"));
        stock.receive(UUID.randomUUID(), shop, original.id(), device, 4000, "Livraison");
        Product saved = products.update(original, rice.id(), " Basmati ", 28000, null, null, "Alimentation",
                Map.of("Poids", "50 kg"));
        assertEquals(saved, stored(original.id()));
        assertEquals("Basmati", saved.name());
        assertEquals(28000, saved.unitPrice());
        assertNull(saved.modelReference());
        assertNull(saved.costPrice());
        assertEquals("Alimentation", saved.category());
        assertEquals(rice.id(), saved.familyId());
        assertEquals(Map.of("Poids", "50 kg"), saved.specifications());
        assertEquals(original.reference(), saved.reference());
        assertEquals(original.createdAt(), saved.createdAt());
        assertEquals("bag", saved.unit());
        assertEquals(original.version() + 1, saved.version());
        assertEquals(4000, stock.current(shop, original.id()).quantityMilli());
        assertEquals(other, stored(other.id()));
        assertNull(products.update(saved, null, "Basmati", 28000, null, null, null, Map.of()).familyId());
    }

    @Test void outdatedEditIsRefusedAndTheNewerOneStays() throws Exception {
        Product read = products.create(shop, "Riz", 500);
        reprice(read, 600);
        assertThrows(ProductChangedException.class, () -> reprice(read, 700));
        assertEquals(600, stored(read.id()).unitPrice());
    }

    @Test void repeatingAnEditWhoseAnswerWasLostChangesNothingMore() throws Exception {
        Product read = products.create(shop, "Riz", 500);
        Product first = reprice(read, 600);
        assertEquals(first, reprice(read, 600));
        assertEquals(first, reprice(first, 600));
        assertEquals(2, stored(read.id()).version());
    }

    @Test void refusedEditsLeaveTheProductUntouched() throws Exception {
        Product read = products.create(shop, "Riz", 500, null, null, null, "piece", Map.of("Couleur", "Blanc"));
        var foreignFamily = families.create(UUID.randomUUID(), "Autre boutique", null);
        assertThrows(java.sql.SQLException.class,
                () -> products.update(read, foreignFamily.id(), "Riz", 600, null, null, null, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> reprice(read, -1));
        assertThrows(IllegalArgumentException.class, () -> repository.update(new Product(read.id(), shop, "Riz", 600,
                read.createdAt(), read.updatedAt(), 1, null, null, null, "kg", Map.of(), null, read.reference())));
        assertThrows(IllegalArgumentException.class, () -> repository.update(new Product(read.id(), UUID.randomUUID(),
                "Riz", 600, read.createdAt(), read.updatedAt(), 1, null, null, null, "piece", Map.of(), null, read.reference())));
        assertEquals(read, stored(read.id()));
    }

    @Test void savedSalesKeepTheirNameAndPriceAndNewSalesUseTheNewOnes() throws Exception {
        Product read = products.create(shop, "Riz", 500);
        stock.receive(UUID.randomUUID(), shop, read.id(), device, 5000, "Livraison");
        var sales = new SaleService(new SqliteSaleRepository(database), repository);
        UUID before = UUID.randomUUID();
        var line = List.of(new SaleItemRequest(read.id(), 1000, null));
        sales.makeCashSale(before, shop, device, "REC-1", line);
        products.update(read, null, "Riz parfumé", 650, null, null, null, Map.of());
        SaleItem old = sales.getSale(shop, before).orElseThrow().items().getFirst();
        assertEquals("Riz", old.productName());
        assertEquals(500, old.unitPrice());
        assertTrue(sales.makeCashSale(before, shop, device, "REC-1", line).replayed());
        SaleItem next = sales.makeCashSale(UUID.randomUUID(), shop, device, "REC-2", line).sale().items().getFirst();
        assertEquals("Riz parfumé", next.productName());
        assertEquals(650, next.unitPrice());
    }
}

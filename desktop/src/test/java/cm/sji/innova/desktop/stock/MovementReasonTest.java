package cm.sji.innova.desktop.stock;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cm.sji.innova.core.persistence.*;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.stock.*;
import cm.sji.innova.desktop.shell.Messages;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MovementReasonTest {
    @TempDir Path directory;
    private final UUID shop = UUID.randomUUID(), device = UUID.randomUUID();

    private static String shown(StockMovement movement, Locale language) {
        return MovementReason.shown(movement, Messages.load(language).bundle());
    }

    /** Uses what the core really saves, so a change of its words is noticed here. */
    @Test void savedSaleAndCancellationReasonsAreShownInTheLanguageOfTheScreen() throws Exception {
        var db = new SqliteDatabase(directory.resolve("reasons.db"));
        db.initialize();
        var products = new SqliteProductRepository(db);
        var rice = new ProductService(products)
                .create(shop, "Riz", 28_000, null, null, null, "bag", Map.of());
        var stock = new StockService(new SqliteStockRepository(db));
        stock.receive(UUID.randomUUID(), shop, rice.id(), device, 10_000, "Livraison");
        var sales = new SaleService(new SqliteSaleRepository(db), products);
        UUID sale = UUID.randomUUID();
        sales.makeCashSale(sale, shop, device, "REC-1", List.of(new SaleItemRequest(rice.id(), 1_000)));
        sales.voidCashSale(UUID.randomUUID(), shop, sale, device, device, "Erreur : mauvais sac");

        Map<StockMovement.Type, StockMovement> saved = new EnumMap<>(StockMovement.Type.class);
        for (StockMovement movement : stock.history(shop, rice.id())) saved.put(movement.type(), movement);

        assertEquals("Vente REC-1", shown(saved.get(StockMovement.Type.SALE), Locale.FRENCH));
        assertEquals("Sale REC-1", shown(saved.get(StockMovement.Type.SALE), Locale.ENGLISH));
        assertEquals("Annulation REC-1 (Erreur : mauvais sac)",
                shown(saved.get(StockMovement.Type.VOID), Locale.FRENCH));
        assertEquals("Livraison", shown(saved.get(StockMovement.Type.DELIVERY), Locale.FRENCH));
    }

    @Test void aReasonTypedByAPersonIsNeverChanged() {
        var typed = new StockMovement(UUID.randomUUID(), shop, UUID.randomUUID(), device,
                StockMovement.Type.ADJUSTMENT, -1_000, "Sale REC-9 counted twice", Instant.now());
        assertEquals("Sale REC-9 counted twice", shown(typed, Locale.FRENCH));
    }
}

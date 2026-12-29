package cm.sji.innova.desktop.receipt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleEvent;
import cm.sji.innova.core.sale.SaleItem;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.sale.SaleStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReceiptTextTest {
    private static final int WIDTH = 42;

    private SaleState state(String name, long quantity, long price, long subtotal, long total, boolean voided) {
        UUID shop = UUID.randomUUID();
        UUID device = UUID.randomUUID();
        UUID saleId = UUID.randomUUID();
        Instant created = Instant.parse("2026-12-27T14:12:00Z");
        SaleItem item = new SaleItem(UUID.randomUUID(), saleId, UUID.randomUUID(),
                "REF-1", name, "kg", quantity, price, subtotal);
        Sale sale = new Sale(saleId, shop, "REC-20261227-4F1C22A09B7E", device,
                PaymentMethod.CASH, total, created, List.of(item));
        SaleEvent createdEvent = new SaleEvent(SaleEvent.createdEventId(saleId), saleId, shop,
                SaleEvent.Type.CREATED, device, null, "Cash sale", created);
        if (!voided) {
            return new SaleState(sale, SaleStatus.PAID, List.of(createdEvent), Optional.empty());
        }
        SaleEvent voidEvent = new SaleEvent(UUID.randomUUID(), saleId, shop, SaleEvent.Type.VOIDED,
                device, UUID.randomUUID(), "Customer request", created.plusSeconds(60));
        return new SaleState(sale, SaleStatus.VOIDED, List.of(createdEvent, voidEvent), Optional.of(voidEvent));
    }

    @Test
    void normalSaleContainsSavedReceiptDetailsAndCameroonDate() {
        List<String> lines = ReceiptText.lines(state("Riz parfumé 5 kg", 2_000, 4_500, 9_000, 9_000, false),
                "Boutique Awa", WIDTH);
        String receipt = String.join("\n", lines);
        assertTrue(receipt.contains("Boutique Awa"));
        assertTrue(receipt.contains("REC-20261227-4F1C22A09B7E"));
        assertTrue(receipt.contains("27/12/2026 15:12"));
        assertTrue(receipt.contains("Riz parfumé 5 kg"));
        assertTrue(receipt.contains("9 000 FCFA"));
        assertTrue(receipt.contains("Merci"));
        assertWithinWidth(lines);
    }

    @Test
    void aReceiptIsLaidOutLikeTillPaper() {
        assertEquals(List.of(
                "               Boutique Awa",
                "Reçu REC-20261227-4F1C22A09B7E",
                "27/12/2026 15:12",
                "-".repeat(WIDTH),
                "Riz parfumé 5 kg",
                "  2 x 4 500                     9 000 FCFA",
                "-".repeat(WIDTH),
                "TOTAL                           9 000 FCFA",
                "                  Merci"),
                ReceiptText.lines(state("Riz parfumé 5 kg", 2_000, 4_500, 9_000, 9_000, false), "Boutique Awa", WIDTH));
    }

    @Test
    void formatsOneAndAHalfKilosAsDecimalComma() {
        List<String> lines = ReceiptText.lines(state("Riz", 1_500, 2_000, 3_000, 3_000, false),
                "Boutique", WIDTH);
        assertTrue(lines.stream().anyMatch(line -> line.contains("1,5 x 2 000")));
    }

    @Test
    void wrapsVeryLongProductNameWithoutExceedingPaperWidth() {
        List<String> lines = ReceiptText.lines(state(
                "Très long nom de produit pour un magasin avec beaucoup de détails et de références",
                1_000, 500, 500, 500, false), "Boutique", WIDTH);
        assertTrue(lines.size() > 8);
        assertWithinWidth(lines);
    }

    @Test
    void largeTotalIsKeptAndWrappedToPaperWidth() {
        long amount = 9_000_000_000_000_000_000L;
        List<String> lines = ReceiptText.lines(state("Produit", 1_000, amount, amount, amount, false),
                "Boutique", WIDTH);
        assertTrue(String.join("", lines).contains("FCFA"));
        assertWithinWidth(lines);
    }

    @Test
    void cancelledSaleHasCancellationNoticeAtTheTop() {
        List<String> lines = ReceiptText.lines(state("Produit", 1_000, 1_000, 1_000, 1_000, true),
                "Boutique", WIDTH);
        assertTrue(lines.get(0).contains("*** ANNULÉE ***"));
        assertWithinWidth(lines);
    }

    private static void assertWithinWidth(List<String> lines) {
        assertFalse(lines.isEmpty());
        assertTrue(lines.stream().allMatch(line -> line.length() <= WIDTH),
                () -> "A receipt line exceeded " + WIDTH + " characters: " + lines);
    }
}

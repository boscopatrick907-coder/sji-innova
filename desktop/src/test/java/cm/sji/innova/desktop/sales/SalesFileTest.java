package cm.sji.innova.desktop.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

class SalesFileTest {
    private static final UUID SHOP = UUID.randomUUID();
    private static final UUID DEVICE = UUID.randomUUID();

    private SaleState sale(String receipt, String productName, String unit, long quantity,
                           long price, long subtotal, boolean voided) {
        return sale(receipt, productName, unit, quantity, price, subtotal, voided, PaymentMethod.CASH);
    }

    private SaleState sale(String receipt, String productName, String unit, long quantity,
                           long price, long subtotal, boolean voided, PaymentMethod method) {
        UUID saleId = UUID.randomUUID();
        SaleItem item = new SaleItem(UUID.randomUUID(), saleId, UUID.randomUUID(), "REF-1",
                productName, unit, quantity, price, subtotal);
        Sale sale = new Sale(saleId, SHOP, receipt, DEVICE, method, subtotal,
                Instant.parse("2026-12-27T14:12:00Z"), List.of(item));
        SaleEvent created = new SaleEvent(SaleEvent.createdEventId(saleId), saleId, SHOP,
                SaleEvent.Type.CREATED, DEVICE, null, "Sale created", sale.createdAt());
        if (!voided) {
            return new SaleState(sale, SaleStatus.PAID, List.of(created), Optional.empty());
        }
        SaleEvent cancelled = new SaleEvent(UUID.randomUUID(), saleId, SHOP, SaleEvent.Type.VOIDED,
                DEVICE, UUID.randomUUID(), "Mistake", sale.createdAt().plusSeconds(60));
        return new SaleState(sale, SaleStatus.VOIDED, List.of(created, cancelled), Optional.of(cancelled));
    }

    @Test
    void emptyExportStillContainsTheBomAndColumnHeadings() {
        String csv = SalesFile.csv(List.of());

        assertTrue(csv.startsWith("\uFEFF"));
        assertEquals("Date;Reçu;Statut;Produit;Quantité;Unité;Prix;Total",
                csv.substring(1).strip());
    }

    @Test
    void exportsAccentsAndUsesTheSavedShopDate() {
        String csv = SalesFile.csv(List.of(sale("REC-1", "Café", "piece", 1_000, 1_250, 1_250, false)));

        assertTrue(csv.contains("27/12/2026 15:12;REC-1;Payée;Café;1;piece;1250;1250"));
    }

    @Test
    void exportsFractionalQuantityWithFrenchDecimalComma() {
        String csv = SalesFile.csv(List.of(sale("REC-2", "Riz parfumé", "kg", 1_500, 4_500, 6_750, false)));

        assertTrue(csv.contains("Riz parfumé;1,5;kg;4500;6750"));
    }

    @Test
    void quotesSemicolonsAndQuotesAndDoublesInnerQuotes() {
        String csv = SalesFile.csv(List.of(sale("REC-3", "Riz; \"Premium\"", "kg",
                1_000, 2_000, 2_000, false)));

        assertTrue(csv.contains("\"Riz; \"\"Premium\"\"\";1;kg;2000;2000"));
    }

    @Test
    void protectsNamesThatCouldBecomeSpreadsheetFormulas() {
        for (String dangerous : List.of("=1+1", "+SUM(A1:A2)", "-2+3", "@SUM(A1:A2)")) {
            String csv = SalesFile.csv(List.of(sale("REC-4", dangerous, "piece",
                    1_000, 100, 100, false)));
            assertTrue(csv.contains(";" + "'" + dangerous + ";"),
                    "Expected formula-safe product name: " + dangerous);
        }
    }

    @Test
    void keepsCancelledSalesAndMarksThemAsCancelled() {
        String csv = SalesFile.csv(List.of(sale("REC-5", "Huile", "litre",
                1_500, 1_000, 1_500, true)));

        assertTrue(csv.contains("REC-5;Annulée;Huile;1,5;litre;1000;1500"));
    }

    @Test
    void aCreditSaleIsNotMarkedAsPaid() {
        String credit = SalesFile.csv(List.of(sale("REC-7", "Riz", "kg", 1_000, 500, 500, false, PaymentMethod.CREDIT)));
        String cancelled = SalesFile.csv(List.of(sale("REC-8", "Riz", "kg", 1_000, 500, 500, true, PaymentMethod.CREDIT)));

        assertTrue(credit.contains("REC-7;À crédit;Riz"));
        assertTrue(cancelled.contains("REC-8;Annulée;Riz"));
    }

    @Test
    void quotesNamesContainingLineBreaks() {
        String csv = SalesFile.csv(List.of(sale("REC-6", "Produit\nspécial", "piece",
                1_000, 100, 100, false)));

        assertTrue(csv.contains("\"Produit\nspécial\""));
    }
}

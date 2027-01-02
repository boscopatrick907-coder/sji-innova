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
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReceiptPageTest {
    private static final int SCALE = 2;

    private static SaleState sale(PaymentMethod method, int products) {
        UUID id = UUID.randomUUID();
        UUID shop = UUID.randomUUID();
        UUID device = UUID.randomUUID();
        Instant when = Instant.parse("2027-01-02T09:30:00Z");
        List<SaleItem> items = new ArrayList<>();
        for (int i = 0; i < products; i++) {
            items.add(new SaleItem(UUID.randomUUID(), id, UUID.randomUUID(), "P-" + i,
                    "Pâte d'arachide et épices, grand format familial " + i, "piece", 1_000, 1_000_000, 1_000_000));
        }
        Sale sale = new Sale(id, shop, "REC-20270102-4F1C22A09B7E", device, method, 1_000_000L * products, when, items);
        SaleEvent created = new SaleEvent(SaleEvent.createdEventId(id), id, shop, SaleEvent.Type.CREATED, device, null, "Sale", when);
        return new SaleState(sale, SaleStatus.PAID, List.of(created), Optional.empty());
    }

    private static PageFormat paper(double width, double height) {
        Paper paper = new Paper();      // with Java's usual margins of 72 points
        paper.setSize(width, height);
        paper.setImageableArea(72, 72, width - 144, height - 144);
        PageFormat format = new PageFormat();
        format.setPaper(paper);
        return format;
    }

    /** Draws every page and checks that no ink touches the margins. Returns the number of pages. */
    private static int pages(ReceiptPage receipt, PageFormat format) {
        int page = 0;
        while (true) {
            assertTrue(page < 50, "The receipt never ends");
            int width = (int) Math.ceil(format.getWidth()) * SCALE;
            int height = (int) Math.ceil(format.getHeight()) * SCALE;
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.scale(SCALE, SCALE);
            int answer = receipt.print(graphics, format, page);
            graphics.dispose();
            int ink = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if ((image.getRGB(x, y) & 0xFF) > 128) continue;
                    ink++;
                    assertTrue(x >= (format.getImageableX() - 1) * SCALE
                            && x <= (format.getImageableX() + format.getImageableWidth() + 1) * SCALE
                            && y >= (format.getImageableY() - 1) * SCALE
                            && y <= (format.getImageableY() + format.getImageableHeight() + 1) * SCALE,
                            "Ink outside the paper at " + x + "," + y);
                }
            }
            if (answer == Printable.NO_SUCH_PAGE) {
                assertEquals(0, ink);
                return page;
            }
            assertTrue(ink > 0, "An empty page");
            page++;
        }
    }

    @Test
    void aShortReceiptFitsOnOnePageOfTillPaperAndOfA4() {
        ReceiptPage receipt = ReceiptPage.of(sale(PaymentMethod.CASH, 2), "");
        assertEquals(1, pages(receipt, ReceiptPage.fit(paper(227, 400))));
        assertEquals(1, pages(receipt, ReceiptPage.fit(paper(595, 842))));
    }

    @Test
    void aLongReceiptContinuesOnOtherPagesWithoutLosingALine() {
        ReceiptPage receipt = ReceiptPage.of(sale(PaymentMethod.CASH, 30), "");
        assertEquals(2, pages(receipt, ReceiptPage.fit(paper(595, 842))));
        assertTrue(pages(receipt, ReceiptPage.fit(paper(227, 400))) > 2);
    }

    @Test
    void onlyATillRollLosesItsWideMargins() {
        assertEquals(209, ReceiptPage.fit(paper(227, 800)).getImageableWidth(), 0.01);
        assertEquals(451, ReceiptPage.fit(paper(595, 842)).getImageableWidth(), 0.01);
    }

    @Test
    void thePaperSaysHowTheSaleWasPaid() {
        List<String> cash = ReceiptPage.of(sale(PaymentMethod.CASH, 1), "").lines();
        assertTrue(cash.contains("Paiement : Espèces"), cash.toString());
        List<String> momo = ReceiptPage.of(sale(PaymentMethod.MOMO, 1), "Réf. 123456").lines();
        assertTrue(momo.containsAll(List.of("Paiement : Mobile Money", "Réf. 123456")), momo.toString());
        List<String> credit = ReceiptPage.of(sale(PaymentMethod.CREDIT, 1), "Mme Ngono").lines();
        assertTrue(credit.containsAll(List.of("Paiement : À crédit", "Mme Ngono")), credit.toString());
        assertFalse(credit.contains(""), "An empty line for a detail that is not known");
    }
}

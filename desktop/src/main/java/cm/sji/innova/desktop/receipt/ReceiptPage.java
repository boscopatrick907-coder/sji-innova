package cm.sji.innova.desktop.receipt;

import cm.sji.innova.core.sale.SaleState;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.util.List;
import java.util.Objects;

/**
 * Draws a saved receipt on paper: a narrow till roll or a normal A4 page, on as many pages as it needs.
 *
 * <p>Like the receipt on the screen, it uses only the saved sale. The paper is in French, like {@link ReceiptText}.
 */
public final class ReceiptPage implements Printable {
    /** Characters on a line: what an 80 mm till roll holds. */
    static final int COLUMNS = 42;
    private static final float LARGEST_FONT = 10f;
    private static final double TILL_PAPER = 300;       // points: an 80 mm roll is 227, A5 is 420
    private static final double TILL_MARGIN = 9;        // Java's own margin, 72, would leave a third of the roll

    private final List<String> lines;

    ReceiptPage(List<String> lines) { this.lines = List.copyOf(lines); }

    /** {@code detail} is the customer or the Mobile Money reference, or empty when it is not known. */
    public static ReceiptPage of(SaleState state, String detail) {
        Objects.requireNonNull(detail, "detail");
        // A sale on credit must say so: without it, this paper would look like a proof of payment.
        String payment = "Paiement : " + switch (state.sale().paymentMethod()) {
            case CASH -> "Espèces";
            case MOMO -> "Mobile Money";
            case CREDIT -> "À crédit";
        };
        return new ReceiptPage(ReceiptText.lines(state, "REÇU DE VENTE",
                detail.isBlank() ? List.of(payment) : List.of(payment, detail), COLUMNS));
    }

    List<String> lines() { return lines; }

    /** The printer's own paper, with small margins when it is a till roll. */
    static PageFormat fit(PageFormat format) {
        PageFormat fitted = (PageFormat) format.clone();
        Paper paper = fitted.getPaper();
        if (paper.getWidth() <= TILL_PAPER) {
            paper.setImageableArea(TILL_MARGIN, TILL_MARGIN,
                    paper.getWidth() - 2 * TILL_MARGIN, paper.getHeight() - 2 * TILL_MARGIN);
            fitted.setPaper(paper);
        }
        return fitted;
    }

    @Override
    public int print(Graphics graphics, PageFormat format, int page) {
        // Measured without the printer's graphics, so that every page of one receipt is cut in the same way.
        FontRenderContext exact = new FontRenderContext(null, true, true);
        Font font = new Font(Font.MONOSPACED, Font.PLAIN, 1).deriveFont(LARGEST_FONT);
        double width = font.getStringBounds("0".repeat(COLUMNS), exact).getWidth();
        if (width > format.getImageableWidth()) {
            // A little smaller than the exact fit: a printer or a screen can round each letter up.
            font = font.deriveFont((float) (LARGEST_FONT * 0.98 * format.getImageableWidth() / width));
        }
        LineMetrics metrics = font.getLineMetrics("Ég", exact);
        int perPage = Math.max(1, (int) (format.getImageableHeight() / metrics.getHeight()));
        int first = page * perPage;
        if (first >= lines.size()) return NO_SUCH_PAGE;

        Graphics2D ink = (Graphics2D) graphics.create();
        try {
            ink.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            ink.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            ink.setColor(Color.BLACK);
            ink.setFont(font);
            float x = (float) format.getImageableX();
            float y = (float) format.getImageableY() + metrics.getAscent();
            for (String line : lines.subList(first, Math.min(first + perPage, lines.size()))) {
                // Each letter stays where it was measured. Windows rounds the widths of drawString, and 42 rounded
                // letters are wider than a till roll.
                ink.drawGlyphVector(font.createGlyphVector(exact, line), x, y);
                y += metrics.getHeight();
            }
        } finally {
            ink.dispose();
        }
        return PAGE_EXISTS;
    }
}

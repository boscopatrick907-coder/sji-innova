package cm.sji.innova.desktop.receipt;

import cm.sji.innova.core.sale.SaleItem;
import cm.sji.innova.core.sale.SaleState;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Builds the printable, plain-text version of an already-saved sale. */
public final class ReceiptText {
    private static final ZoneId CAMEROON = ZoneId.of("Africa/Douala");
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRANCE).withZone(CAMEROON);

    private ReceiptText() { }

    /**
     * Returns receipt lines no wider than {@code width} characters.
     * All sale details come from the saved Sale snapshot, never from the product catalogue.
     */
    public static List<String> lines(SaleState state, String shopName, int width) {
        return lines(state, shopName, List.of(), width);
    }

    /** The same receipt, with lines under the total that say how the sale was paid. */
    static List<String> lines(SaleState state, String shopName, List<String> payment, int width) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(shopName, "shopName");
        if (width < 1) throw new IllegalArgumentException("Receipt width must be positive");

        List<String> result = new ArrayList<>();
        if (state.voided()) addWrapped(result, "*** ANNULÉE ***", width);
        addCentered(result, shopName.strip(), width);
        addWrapped(result, "Reçu " + state.sale().receiptNumber(), width);
        addWrapped(result, DATE.format(state.sale().createdAt()), width);
        result.add("-".repeat(width));

        for (SaleItem item : state.sale().items()) {
            addWrapped(result, item.productName(), width);
            String quantity = formatQuantity(item.quantityMilli());
            String detail = "  " + quantity + " x " + money(item.unitPrice());
            addBothEnds(result, detail, money(item.subtotal()) + " FCFA", width);
        }

        result.add("-".repeat(width));
        addBothEnds(result, "TOTAL", money(state.sale().totalAmount()) + " FCFA", width);
        for (String line : payment) addWrapped(result, line, width);
        addCentered(result, "Merci", width);
        return List.copyOf(result);
    }

    private static String money(long amount) {
        NumberFormat format = NumberFormat.getIntegerInstance(Locale.FRANCE);
        format.setGroupingUsed(true);
        format.setMaximumFractionDigits(0);
        return format.format(amount).replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    private static String formatQuantity(long milli) {
        BigDecimal value = BigDecimal.valueOf(milli, 3).stripTrailingZeros();
        return value.toPlainString().replace('.', ',');
    }

    private static void addCentered(List<String> lines, String text, int width) {
        if (text.length() >= width) {
            addWrapped(lines, text, width);
            return;
        }
        int left = (width - text.length()) / 2;
        lines.add(" ".repeat(left) + text);
    }

    /** Puts the amount at the right of the same line, or on the next line when both do not fit. */
    private static void addBothEnds(List<String> lines, String left, String right, int width) {
        int gap = width - left.length() - right.length();
        if (gap >= 1) {
            lines.add(left + " ".repeat(gap) + right);
        } else {
            addWrapped(lines, left, width);
            addRightAligned(lines, right, width);
        }
    }

    private static void addRightAligned(List<String> lines, String text, int width) {
        if (text.length() > width) {
            addWrapped(lines, text, width);
        } else {
            lines.add(" ".repeat(width - text.length()) + text);
        }
    }

    /** Wraps on word boundaries, and also splits a single word that is wider than the paper. */
    private static void addWrapped(List<String> lines, String text, int width) {
        String remaining = text == null ? "" : text.strip();
        if (remaining.isEmpty()) {
            lines.add("");
            return;
        }
        while (!remaining.isEmpty()) {
            if (remaining.length() <= width) {
                lines.add(remaining);
                break;
            }
            int split = remaining.lastIndexOf(' ', width);
            if (split <= 0) split = width;
            lines.add(remaining.substring(0, split));
            remaining = remaining.substring(split).stripLeading();
        }
    }
}

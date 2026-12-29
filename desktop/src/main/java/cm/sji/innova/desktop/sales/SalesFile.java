package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.SaleItem;
import cm.sji.innova.core.sale.SaleState;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Builds a French Excel-compatible CSV from saved sales.
 *
 * <p>The UTF-8 byte-order mark helps French Excel recognize accents. Fields are separated with
 * semicolons, and product names are protected against spreadsheet formula execution.
 */
public final class SalesFile {
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm", Locale.FRANCE);

    private SalesFile() { }

    /**
     * Returns one CSV row for every saved article, including articles in cancelled sales.
     *
     * @param sales saved sales to export
     * @return a UTF-8-BOM-prefixed CSV document
     */
    public static String csv(List<SaleState> sales) {
        Objects.requireNonNull(sales, "sales");

        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("Date;Reçu;Statut;Produit;Quantité;Unité;Prix;Total\r\n");

        for (SaleState state : sales) {
            Objects.requireNonNull(state, "sale state");
            var sale = state.sale();
            String date = DATE.format(sale.createdAt().atZone(SaleHistoryFilter.SHOP_ZONE));
            // A credit sale is not paid when it is made; the customer's repayments are on the Customers page.
            String status = state.voided() ? "Annulée"
                    : sale.paymentMethod() == PaymentMethod.CREDIT ? "À crédit" : "Payée";

            for (SaleItem item : sale.items()) {
                appendRow(csv, date, sale.receiptNumber(), status, safeProductName(item.productName()),
                        Quantities.format(item.quantityMilli(), Locale.FRANCE), item.unit(),
                        Long.toString(item.unitPrice()), Long.toString(item.subtotal()));
            }
        }
        return csv.toString();
    }

    private static String safeProductName(String name) {
        if (!name.isEmpty() && "=+-@".indexOf(name.charAt(0)) >= 0) {
            return "'" + name;
        }
        return name;
    }

    private static void appendRow(StringBuilder csv, String... fields) {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) csv.append(';');
            csv.append(escape(fields[i]));
        }
        csv.append("\r\n");
    }

    private static String escape(String value) {
        boolean mustQuote = value.indexOf(';') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        if (!mustQuote) return value;
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}

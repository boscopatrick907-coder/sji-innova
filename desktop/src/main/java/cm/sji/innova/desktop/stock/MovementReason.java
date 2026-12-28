package cm.sji.innova.desktop.stock;

import cm.sji.innova.core.stock.StockMovement;
import java.util.ResourceBundle;

/**
 * The reason of a stock movement in the language of the screen.
 * The core saves "Sale REC-1" and "Void sale REC-1: reason" in English. Those saved words never change:
 * only what is shown is translated. Reasons typed by a person are shown exactly as typed.
 */
public final class MovementReason {
    private static final String SALE = "Sale ";
    private static final String VOID = "Void sale ";

    private MovementReason() { }

    public static String shown(StockMovement movement, ResourceBundle messages) {
        String saved = movement.reason();
        if (movement.type() == StockMovement.Type.SALE && saved.startsWith(SALE)) {
            return messages.getString("stock.type.sale") + " " + saved.substring(SALE.length());
        }
        if (movement.type() == StockMovement.Type.VOID && saved.startsWith(VOID)) {
            String rest = saved.substring(VOID.length());
            int end = rest.indexOf(": ");
            String receipt = end < 0 ? rest : rest.substring(0, end);
            String why = end < 0 ? "" : " (" + rest.substring(end + 2) + ")";
            return messages.getString("stock.type.void") + " " + receipt + why;
        }
        return saved;
    }
}

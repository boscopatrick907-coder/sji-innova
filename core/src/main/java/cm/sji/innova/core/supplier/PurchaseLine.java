package cm.sji.innova.core.supplier;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.UUID;

/** One product to buy: the quantity in thousandths, and the price paid for one unit in whole FCFA. */
public record PurchaseLine(UUID productId, long quantityMilli, long unitCost) {
    public PurchaseLine {
        Objects.requireNonNull(productId, "productId");
        if (quantityMilli <= 0) throw new IllegalArgumentException("Purchased quantity must be positive");
        if (unitCost < 0) throw new IllegalArgumentException("Buying price must not be negative");
    }

    /** Rounded to the nearest franc, like a sale. Refused when the amount is too large to store. */
    public long subtotal() {
        try {
            return BigDecimal.valueOf(quantityMilli).multiply(BigDecimal.valueOf(unitCost))
                    .movePointLeft(3).setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (ArithmeticException tooLarge) {
            throw new IllegalArgumentException("Purchase amount is too large", tooLarge);
        }
    }
}

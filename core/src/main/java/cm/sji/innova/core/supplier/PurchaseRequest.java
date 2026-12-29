package cm.sji.innova.core.supplier;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A delivery bought from a supplier. {@code id} is the operation ID: keep it to try again after a failure, and
 * the purchase is still saved only once. {@code reference} is the supplier's invoice number, when there is one.
 */
public record PurchaseRequest(UUID id, UUID shopId, UUID supplierId, UUID deviceId, String reference,
                              List<PurchaseLine> lines, Instant createdAt) {
    public PurchaseRequest {
        Objects.requireNonNull(id, "operationId");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(supplierId, "supplierId");
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(createdAt, "createdAt");
        if (reference != null) {
            reference = reference.strip();
            if (reference.isEmpty()) reference = null;
        }
        lines = List.copyOf(lines);
        if (lines.isEmpty()) throw new IllegalArgumentException("A purchase needs at least one product");
    }

    public long total() {
        long total = 0;
        try {
            for (PurchaseLine line : lines) total = Math.addExact(total, line.subtotal());
        } catch (ArithmeticException tooLarge) {
            throw new IllegalArgumentException("Purchase amount is too large", tooLarge);
        }
        return total;
    }
}

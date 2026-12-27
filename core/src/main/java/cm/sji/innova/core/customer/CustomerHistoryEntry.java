package cm.sji.innova.core.customer;

import cm.sji.innova.core.sale.PaymentMethod;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** One credit sale or repayment, ordered newest first by the repository. */
public record CustomerHistoryEntry(UUID id, Kind kind, Instant createdAt, long amount,
                                   PaymentMethod method, String reference, String receiptNumber,
                                   boolean cancelled) {
    public enum Kind { CREDIT_SALE, REPAYMENT }

    public CustomerHistoryEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(createdAt, "createdAt");
        if (amount < 0) throw new IllegalArgumentException("History amount cannot be negative");
        Objects.requireNonNull(method, "method");
    }
}

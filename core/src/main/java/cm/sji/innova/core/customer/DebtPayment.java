package cm.sji.innova.core.customer;

import cm.sji.innova.core.sale.PaymentMethod;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** An immutable repayment. Its ID is also the operation ID used for idempotent retries. */
public record DebtPayment(UUID id, UUID shopId, UUID customerId, long amount, PaymentMethod method,
                          String momoReference, UUID deviceId, UUID performedBy, Instant createdAt) {
    public DebtPayment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(customerId, "customerId");
        if (amount <= 0) throw new IllegalArgumentException("Repayment amount must be above zero");
        Objects.requireNonNull(method, "method");
        if (method != PaymentMethod.CASH && method != PaymentMethod.MOMO) {
            throw new IllegalArgumentException("Repayments must use cash or Mobile Money");
        }
        if (method == PaymentMethod.MOMO) {
            momoReference = Objects.requireNonNull(momoReference, "momoReference").strip();
            if (momoReference.isEmpty()) throw new IllegalArgumentException("Mobile Money reference must not be blank");
        } else if (momoReference != null) {
            momoReference = momoReference.strip();
            if (momoReference.isEmpty()) momoReference = null;
            if (momoReference != null) throw new IllegalArgumentException("Cash repayments cannot have a Mobile Money reference");
        }
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(performedBy, "performedBy");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public void requireMatches(DebtPayment stored) {
        Objects.requireNonNull(stored, "stored");
        boolean matches = id.equals(stored.id) && shopId.equals(stored.shopId)
                && customerId.equals(stored.customerId) && amount == stored.amount
                && method == stored.method && Objects.equals(momoReference, stored.momoReference)
                && deviceId.equals(stored.deviceId) && performedBy.equals(stored.performedBy);
        if (!matches) {
            throw new IllegalArgumentException("Repayment operation ID was already used with different details");
        }
    }
}

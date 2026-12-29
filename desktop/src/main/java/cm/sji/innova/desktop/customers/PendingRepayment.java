package cm.sji.innova.desktop.customers;

import cm.sji.innova.core.sale.PaymentMethod;
import java.util.Objects;
import java.util.UUID;

/** The immutable repayment request and the figures shown in its original confirmation. */
public record PendingRepayment(
        UUID operationId,
        UUID shopId,
        UUID customerId,
        long amount,
        PaymentMethod method,
        String momoReference,
        UUID deviceId,
        UUID performedBy,
        long debtBefore
) {
    public PendingRepayment {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(customerId, "customerId");
        if (amount <= 0) throw new IllegalArgumentException("Repayment amount must be a positive whole number of FCFA");
        Objects.requireNonNull(method, "method");
        if (method != PaymentMethod.CASH && method != PaymentMethod.MOMO) {
            throw new IllegalArgumentException("Repayments must use cash or Mobile Money");
        }
        if (method == PaymentMethod.MOMO) {
            momoReference = Objects.requireNonNull(momoReference, "momoReference").strip();
            if (momoReference.isEmpty()) throw new IllegalArgumentException("Mobile Money reference must not be blank");
        } else if (momoReference != null && !momoReference.isBlank()) {
            throw new IllegalArgumentException("Cash repayments cannot have a Mobile Money reference");
        } else {
            momoReference = null;
        }
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(performedBy, "performedBy");
        if (debtBefore < amount) throw new IllegalArgumentException("The confirmed debt must cover the repayment amount");
        Math.subtractExact(debtBefore, amount);
    }

    public long projectedDebtAfter() {
        return Math.subtractExact(debtBefore, amount);
    }
}

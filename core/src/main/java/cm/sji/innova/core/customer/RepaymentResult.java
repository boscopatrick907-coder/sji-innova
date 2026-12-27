package cm.sji.innova.core.customer;

import java.util.Objects;

public record RepaymentResult(DebtPayment payment, boolean replayed) {
    public RepaymentResult { Objects.requireNonNull(payment, "payment"); }
}

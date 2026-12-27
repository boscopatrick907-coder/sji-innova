package cm.sji.innova.core.sale;

import java.util.Objects;
import java.util.UUID;

/** Payment details for a sale. Mobile Money references are recorded locally, not verified with an operator. */
public sealed interface Payment permits Payment.Cash, Payment.Momo, Payment.Credit {
    PaymentMethod method();

    record Cash() implements Payment {
        @Override public PaymentMethod method() { return PaymentMethod.CASH; }
    }

    record Momo(String reference) implements Payment {
        public Momo {
            reference = Objects.requireNonNull(reference, "reference").strip();
            if (reference.isEmpty()) throw new IllegalArgumentException("Mobile Money reference must not be blank");
        }
        @Override public PaymentMethod method() { return PaymentMethod.MOMO; }
    }

    record Credit(UUID customerId) implements Payment {
        public Credit { Objects.requireNonNull(customerId, "customerId"); }
        @Override public PaymentMethod method() { return PaymentMethod.CREDIT; }
    }
}

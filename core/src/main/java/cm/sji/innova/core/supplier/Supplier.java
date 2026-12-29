package cm.sji.innova.core.supplier;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Someone the shop buys from. The phone is optional. */
public record Supplier(UUID id, UUID shopId, String name, String phone,
                       Instant createdAt, Instant updatedAt, long version) {
    public Supplier {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(shopId, "shopId");
        name = Objects.requireNonNull(name, "name").strip();
        if (name.isEmpty()) throw new IllegalArgumentException("Supplier name must not be blank");
        if (phone != null) {
            phone = phone.strip();
            if (phone.isEmpty()) phone = null;
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (version < 1) throw new IllegalArgumentException("Supplier version must be positive");
    }
}

package cm.sji.innova.core.customer;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Customer(UUID id, UUID shopId, String name, String phone,
                       Instant createdAt, Instant updatedAt, long version) {
    public Customer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(shopId, "shopId");
        name = Objects.requireNonNull(name, "name").strip();
        if (name.isEmpty()) throw new IllegalArgumentException("Customer name must not be blank");
        if (phone != null) {
            phone = phone.strip();
            if (phone.isEmpty()) phone = null;
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (version < 1) throw new IllegalArgumentException("Customer version must be positive");
    }
}

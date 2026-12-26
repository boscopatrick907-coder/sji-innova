package cm.sji.innova.core.staff;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Someone who works in the shop. Holds no PIN: the stored fingerprint never leaves the staff directory. */
public record StaffMember(UUID id, UUID shopId, String name, Role role, boolean active, Instant createdAt) {
    public enum Role { OWNER, CASHIER }

    public StaffMember {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(createdAt, "createdAt");
        name = Objects.requireNonNull(name, "name").strip();
        if (name.isEmpty()) throw new IllegalArgumentException("Staff name must not be blank");
    }

    public boolean isOwner() { return role == Role.OWNER; }
}

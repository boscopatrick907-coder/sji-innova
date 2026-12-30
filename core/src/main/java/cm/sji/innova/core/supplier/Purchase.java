package cm.sji.innova.core.supplier;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A saved purchase. It is never edited: names, units and prices stay as they were on that day. */
public record Purchase(UUID id, UUID shopId, UUID supplierId, UUID deviceId, String reference, long total,
                       Instant createdAt, List<Item> items) {
    public record Item(UUID productId, String productReference, String productName, String unit,
                       long quantityMilli, long unitCost, long subtotal) { }

    public Purchase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(createdAt, "createdAt");
        items = List.copyOf(items);
    }

    /** The time of a retry may differ; everything else must match. */
    boolean matches(PurchaseRequest request) {
        return id.equals(request.id()) && shopId.equals(request.shopId()) && supplierId.equals(request.supplierId())
                && deviceId.equals(request.deviceId()) && Objects.equals(reference, request.reference())
                && items.stream().map(item -> new PurchaseLine(item.productId(), item.quantityMilli(), item.unitCost()))
                        .toList().equals(request.lines());
    }

    /** Returns this purchase when the request is a retry of it, and refuses an ID used for something else. */
    public Purchase requireSame(PurchaseRequest request) {
        if (!matches(request)) throw new IllegalArgumentException("Operation ID was already used with different details");
        return this;
    }
}

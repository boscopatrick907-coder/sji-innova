package cm.sji.innova.core.supplier;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Suppliers, and what the shop buys from them. */
public final class SupplierService {
    private final SupplierRepository repository;

    public SupplierService(SupplierRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public Supplier create(UUID shopId, String name, String phone) throws SQLException {
        Instant now = Instant.now();
        return repository.insert(new Supplier(UUID.randomUUID(), shopId, name, phone, now, now, 1));
    }

    public Supplier edit(Supplier original, String name, String phone) throws SQLException {
        Objects.requireNonNull(original, "original");
        return repository.update(original, new Supplier(original.id(), original.shopId(), name, phone,
                original.createdAt(), Instant.now(), original.version()));
    }

    public List<SupplierSummary> list(UUID shopId) throws SQLException {
        return repository.list(Objects.requireNonNull(shopId, "shopId"));
    }

    /** @param operationId keep the same one to try again; the purchase is then saved only once */
    public Purchase buy(UUID operationId, UUID shopId, UUID supplierId, UUID deviceId, String reference,
                        List<PurchaseLine> lines) throws SQLException {
        return repository.record(new PurchaseRequest(operationId, shopId, supplierId, deviceId, reference, lines, Instant.now()));
    }

    public List<Purchase> purchases(UUID shopId, UUID supplierId) throws SQLException {
        return repository.purchases(Objects.requireNonNull(shopId, "shopId"), Objects.requireNonNull(supplierId, "supplierId"));
    }
}

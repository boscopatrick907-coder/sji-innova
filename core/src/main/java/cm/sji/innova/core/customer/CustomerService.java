package cm.sji.innova.core.customer;

import cm.sji.innova.core.sale.PaymentMethod;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Customer and debt rules shared by desktop and other callers. */
public final class CustomerService {
    private final CustomerRepository repository;

    public CustomerService(CustomerRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public Customer create(UUID shopId, String name, String phone) throws SQLException {
        Instant now = Instant.now();
        return repository.insert(new Customer(UUID.randomUUID(), Objects.requireNonNull(shopId, "shopId"),
                name, phone, now, now, 1));
    }

    public Customer edit(Customer original, String name, String phone) throws SQLException {
        Objects.requireNonNull(original, "original");
        Customer edited = new Customer(original.id(), original.shopId(), name, phone,
                original.createdAt(), Instant.now(), original.version());
        return repository.update(original, edited);
    }

    public List<Customer> list(UUID shopId) throws SQLException {
        return repository.list(Objects.requireNonNull(shopId, "shopId"));
    }

    public Optional<Customer> find(UUID shopId, UUID customerId) throws SQLException {
        return repository.find(Objects.requireNonNull(shopId, "shopId"), Objects.requireNonNull(customerId, "customerId"));
    }

    public long balance(UUID shopId, UUID customerId) throws SQLException {
        return repository.balance(Objects.requireNonNull(shopId, "shopId"), Objects.requireNonNull(customerId, "customerId"));
    }

    public List<CustomerHistoryEntry> history(UUID shopId, UUID customerId) throws SQLException {
        return repository.history(Objects.requireNonNull(shopId, "shopId"), Objects.requireNonNull(customerId, "customerId"));
    }

    public RepaymentResult recordRepayment(UUID operationId, UUID shopId, UUID customerId, long amount,
                                           PaymentMethod method, String momoReference, UUID deviceId,
                                           UUID performedBy) throws SQLException {
        DebtPayment payment = new DebtPayment(Objects.requireNonNull(operationId, "operationId"),
                Objects.requireNonNull(shopId, "shopId"), Objects.requireNonNull(customerId, "customerId"),
                amount, method, momoReference, Objects.requireNonNull(deviceId, "deviceId"),
                Objects.requireNonNull(performedBy, "performedBy"), Instant.now());
        return repository.recordRepayment(payment);
    }
    public List<DebtPayment> listRepayments(UUID shopId) throws SQLException {
    return repository.listRepayments(
            Objects.requireNonNull(shopId, "shopId"));
}
}

package cm.sji.innova.core.customer;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository {
    Customer insert(Customer customer) throws SQLException;

    Customer update(Customer original, Customer edited) throws SQLException;

    List<Customer> list(UUID shopId) throws SQLException;

    Optional<Customer> find(UUID shopId, UUID customerId) throws SQLException;

    long balance(UUID shopId, UUID customerId) throws SQLException;

    List<CustomerHistoryEntry> history(UUID shopId, UUID customerId) throws SQLException;

    List<DebtPayment> listRepayments(UUID shopId) throws SQLException;

    RepaymentResult recordRepayment(DebtPayment payment) throws SQLException;
}
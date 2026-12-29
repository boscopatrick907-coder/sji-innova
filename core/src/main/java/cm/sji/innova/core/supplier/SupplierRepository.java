package cm.sji.innova.core.supplier;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public interface SupplierRepository {
    Supplier insert(Supplier supplier) throws SQLException;
    Supplier update(Supplier original, Supplier edited) throws SQLException;
    List<SupplierSummary> list(UUID shopId) throws SQLException;
    /** Saves the purchase and adds every line to the stock, all together or not at all. */
    Purchase record(PurchaseRequest request) throws SQLException;
    /** Newest first. */
    List<Purchase> purchases(UUID shopId, UUID supplierId) throws SQLException;
}

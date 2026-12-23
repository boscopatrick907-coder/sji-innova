package cm.sji.innova.core.product;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public interface ProductRepository {
    void insert(Product product) throws SQLException;
    /** Return persistence-assigned fields without a second, post-commit database read. */
    default Product insertAndReturn(Product product) throws SQLException {
        insert(product);
        return product;
    }
    /**
     * Saves edited details over the version they were read from ({@code edited.version()}) and returns the
     * stored product. The unit, reference, creation time and stock never change here.
     *
     * @throws ProductChangedException if the stored product has moved on since; nothing is saved
     */
    default Product update(Product edited) throws SQLException {
        throw new UnsupportedOperationException("This repository cannot edit products");
    }
    List<Product> findByShop(UUID shopId) throws SQLException;
}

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
    /** The products on sale. Archived ones are only in {@link #findArchived}. */
    List<Product> findByShop(UUID shopId) throws SQLException;
    default List<Product> findArchived(UUID shopId) throws SQLException { return List.of(); }
    /**
     * Takes a product off sale, or puts it back. Repeating it changes nothing more.
     *
     * @throws ProductHasStockException when archiving a product whose stock is not zero
     */
    default void setArchived(UUID shopId, UUID productId, boolean archived) throws SQLException {
        throw new UnsupportedOperationException("This repository cannot archive products");
    }
}

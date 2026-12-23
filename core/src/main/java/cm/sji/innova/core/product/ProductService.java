package cm.sji.innova.core.product;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The desktop and future API can use these rules without writing SQL. */
public final class ProductService {
    private final ProductRepository repository;

    public ProductService(ProductRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public Product create(UUID shopId, String name, long unitPrice) throws SQLException {
        return create(shopId, name, unitPrice, null, null, null, "piece", java.util.Map.of());
    }

    public Product create(UUID shopId, String name, long sellingPrice, String modelReference,
                          Long buyingPrice, String category, String unit,
                          java.util.Map<String, String> specifications) throws SQLException {
        return createVariant(shopId, null, name, sellingPrice, modelReference, buyingPrice, category, unit, specifications);
    }

    public Product createVariant(UUID shopId, UUID familyId, String name, long sellingPrice,
                                 String modelReference, Long buyingPrice, String category, String unit,
                                 java.util.Map<String, String> specifications) throws SQLException {
        Instant now = Instant.now();
        Product product = new Product(UUID.randomUUID(), shopId, name, sellingPrice, now, now, 1,
                modelReference, buyingPrice, category, unit, specifications, familyId, null);
        return repository.insertAndReturn(product);
    }

    /**
     * Corrects a saved product. {@code original} is the product as it was read, so an edit made from an
     * outdated screen is refused instead of overwriting a newer one. The unit is kept: recorded stock and
     * sales are counted in it. Saved sales keep the name and price they were made with.
     *
     * @throws ProductChangedException if the product changed since {@code original} was read
     */
    public Product update(Product original, UUID familyId, String name, long sellingPrice,
                          String modelReference, Long buyingPrice, String category,
                          java.util.Map<String, String> specifications) throws SQLException {
        Objects.requireNonNull(original, "original");
        return repository.update(new Product(original.id(), original.shopId(), name, sellingPrice,
                original.createdAt(), Instant.now(), original.version(), modelReference, buyingPrice,
                category, original.unit(), specifications, familyId, original.reference()));
    }

    public List<Product> list(UUID shopId) throws SQLException {
        return repository.findByShop(Objects.requireNonNull(shopId));
    }
}

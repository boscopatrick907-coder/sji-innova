package cm.sji.innova.core.product;

/** A product with goods still counted cannot be archived. Nothing was changed. */
public final class ProductHasStockException extends IllegalStateException {
    private final long quantityMilli;

    public ProductHasStockException(long quantityMilli) {
        super("The product still has stock: " + quantityMilli);
        this.quantityMilli = quantityMilli;
    }

    public long quantityMilli() { return quantityMilli; }
}

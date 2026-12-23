package cm.sji.innova.core.product;

/** The product was changed after it was read for editing. Nothing was saved: read it again first. */
public final class ProductChangedException extends IllegalStateException {
    public ProductChangedException() {
        super("The product was changed since it was opened for editing");
    }
}

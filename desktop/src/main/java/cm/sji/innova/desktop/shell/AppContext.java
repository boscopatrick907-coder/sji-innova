package cm.sji.innova.desktop.shell;

import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.stock.StockService;
import java.util.Objects;
import java.util.UUID;

/**
 * Everything the screens need, built once at start-up by {@link AppContextLoader}:
 * the data folder, the shop ID, this computer's device ID, and the services.
 * All three services use the SAME database, so a sale and the stock it removes
 * are always saved in the same file.
 *
 * <p>{@code user} is who signed in. The window always asks for a sign-in after opening the shop; it is
 * {@code null} only before that, and for start-up checks and tests, which have no person and no limits.
 */
public record AppContext(LocalAppData location, UUID shopId, UUID deviceId,
                         ProductService products, StockService stock, SaleService sales, StaffMember user) {
    public AppContext(LocalAppData location, UUID shopId, UUID deviceId,
                      ProductService products, StockService stock, SaleService sales) {
        this(location, shopId, deviceId, products, stock, sales, null);
    }

    public AppContext {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(products, "products");
        Objects.requireNonNull(stock, "stock");
        Objects.requireNonNull(sales, "sales");
    }

    /** False for a cashier. It only decides what screens offer; the services themselves refuse the rest. */
    public boolean canManage() { return user == null || user.isOwner(); }
}

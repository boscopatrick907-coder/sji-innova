package cm.sji.innova.desktop.shell;

import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.persistence.SqliteCustomerRepository;
import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteSupplierRepository;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.core.supplier.SupplierService;
import java.util.Objects;
import java.util.UUID;

/**
 * Everything the screens need, built once at start-up by {@link AppContextLoader}:
 * the data folder, the shop ID, this computer's device ID, and the services.
 * The services use the same shop database, so a sale and the stock it removes
 * are always saved in the same file.
 *
 * <p>{@code user} is who signed in. The window always asks for a sign-in after opening the shop; it is
 * {@code null} only before that, and for start-up checks and tests, which have no person and no limits.
 */
public record AppContext(LocalAppData location, UUID shopId, UUID deviceId,
                         ProductService products, StockService stock, SaleService sales,
                         CustomerService customers, StaffMember user) {

    /** Compatibility for existing unsigned contexts. */
    public AppContext(LocalAppData location, UUID shopId, UUID deviceId,
                      ProductService products, StockService stock, SaleService sales) {
        this(location, shopId, deviceId, products, stock, sales, customerService(location, null), null);
    }

    /** Compatibility for existing signed-in contexts, with customer permissions applied as well. */
    public AppContext(LocalAppData location, UUID shopId, UUID deviceId,
                      ProductService products, StockService stock, SaleService sales, StaffMember user) {
        this(location, shopId, deviceId, products, stock, sales, customerService(location, user), user);
    }

    public AppContext {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(deviceId, "deviceId");
        Objects.requireNonNull(products, "products");
        Objects.requireNonNull(stock, "stock");
        Objects.requireNonNull(sales, "sales");
        Objects.requireNonNull(customers, "customers");
    }

    /** False for a cashier. It only decides what screens offer; the services themselves refuse the rest. */
    public boolean canManage() { return user == null || user.isOwner(); }

    /** Suppliers and purchases of this shop, limited to what {@code user} may do. Making it reads nothing. */
    public SupplierService suppliers() {
        var repository = new SqliteSupplierRepository(new SqliteDatabase(location.databaseFile()), user == null ? null : user.id());
        return new SupplierService(user == null ? repository : StaffPermissions.suppliers(repository, user));
    }

    private static CustomerService customerService(LocalAppData location, StaffMember user) {
        var repository = new SqliteCustomerRepository(new SqliteDatabase(location.databaseFile()));
        return new CustomerService(user == null ? repository : StaffPermissions.customers(repository, user));
    }
}

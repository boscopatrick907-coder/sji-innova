package cm.sji.innova.desktop.shell;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteCustomerRepository;
import cm.sji.innova.core.persistence.SqliteProductRepository;
import cm.sji.innova.core.persistence.SqliteSaleRepository;
import cm.sji.innova.core.persistence.SqliteStockRepository;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.core.stock.StockService;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Prepares the data folder, the shop ID, the device ID and the database. This can be slow, so the
 * window calls it from a background thread, never from the Swing event thread.
 *
 * <p>It never deletes or replaces a database or an identity file: on any problem it throws.
 */
public final class AppContextLoader {
    private AppContextLoader() { }

    public static AppContext load(LocalAppData location) throws IOException, SQLException {
        Files.createDirectories(location.directory());
        // An existing database without its ID file: refuse, never invent a new ID.
        if (Files.exists(location.databaseFile()) && !Files.exists(location.shopIdFile())) {
            throw new IOException("The shop database " + location.databaseFile()
                    + " exists, but the shop identity file " + location.shopIdFile() + " is missing."
                    + " Cella did not create a new identity, so your products are not lost."
                    + " Put your copy of shop-id.txt back in this folder, then click Retry.");
        }
        UUID shopId = ShopIdentity.loadOrCreate(location.shopIdFile());
        UUID deviceId = DeviceIdentity.loadOrCreate(location.deviceIdFile());
        SqliteDatabase database = new SqliteDatabase(location.databaseFile());
        database.initialize();
        // One database object for every service: a sale and its stock change go to the same file.
        SqliteProductRepository catalog = new SqliteProductRepository(database);
        return new AppContext(location, shopId, deviceId,
                new ProductService(catalog),
                new StockService(new SqliteStockRepository(database)),
                new SaleService(new SqliteSaleRepository(database), catalog),
                new CustomerService(new SqliteCustomerRepository(database)), null);
    }

    /** The same shop with services limited to what this person may do, which write their name on new records. */
    static AppContext signedIn(AppContext shop, StaffMember user) {
        SqliteDatabase database = new SqliteDatabase(shop.location().databaseFile());
        var catalog = StaffPermissions.products(new SqliteProductRepository(database), user);
        var customers = StaffPermissions.customers(new SqliteCustomerRepository(database), user);
        return new AppContext(shop.location(), shop.shopId(), shop.deviceId(),
                new ProductService(catalog),
                new StockService(StaffPermissions.stock(new SqliteStockRepository(database, user.id()), user)),
                new SaleService(StaffPermissions.sales(new SqliteSaleRepository(database, user.id()), user), catalog),
                new CustomerService(customers),
                user);
    }
}

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductRepository;
import cm.sji.innova.core.persistence.SqliteSaleRepository;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.persistence.SqliteStockRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.sale.CashSaleRequest;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.sale.SaleRepository;
import cm.sji.innova.core.sale.SaleResult;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.stock.StockMovement;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.DataFolderCoordinator;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Makes the invented shop shown at the defense: the products of demo-products.csv, two people, their stock and the
 * sales of the last seven days, counted back from today. Never a real shop: it only writes into a new or empty folder.
 *
 * <pre>java -cp cella.jar docs/defense/MakeDemoShop.java FOLDER</pre>
 *
 * Everything goes through Cella's own services, so the stock always agrees with the sales. Only the dates of the
 * older sales and of the first delivery are chosen here.
 */
public class MakeDemoShop {
    private static final ZoneId DOUALA = ZoneId.of("Africa/Douala");
    private static final String OWNER_PIN = "4826";
    private static final String CASHIER_PIN = "7391";
    /** Almost sold out at the end, so that the dashboard has something to warn about. */
    private static final Set<String> RUNNING_OUT = Set.of("SUC-V", "LAI-400");

    public static void main(String[] args) throws Exception {
        if (args.length != 1) stop("Usage: MakeDemoShop FOLDER");
        Path folder = Path.of(args[0]).toAbsolutePath();
        if (Files.exists(folder)) {
            try (var inside = Files.list(folder)) {
                if (inside.findAny().isPresent()) stop("Refused: " + folder + " is not empty. Give a new folder.");
            }
        }
        Path csv = Path.of("docs", "defense", "demo-products.csv");
        if (!Files.exists(csv)) stop("Run this from the project folder: " + csv + " was not found.");

        LocalAppData location = new LocalAppData(folder);
        try (DataFolderCoordinator.Membership open = DataFolderCoordinator.forFolder(location).join()) {
            AppContext shop = AppContextLoader.load(location);
            UUID id = shop.shopId();
            UUID here = shop.deviceId();
            SqliteDatabase database = new SqliteDatabase(location.databaseFile());
            var staff = new SqliteStaffDirectory(database);
            var access = staff.createOwner(id, "Awa", OWNER_PIN);
            StaffMember owner = access.owner();
            StaffMember cashier = staff.addCashier(id, owner.id(), "Jean", CASHIER_PIN);

            List<Product> products = new ArrayList<>();
            List<String> lines = Files.readAllLines(csv);
            for (String line : lines.subList(1, lines.size())) {
                String[] cell = line.split(",", -1);
                products.add(shop.products().create(id, cell[0], Long.parseLong(cell[5]), cell[1],
                        Long.parseLong(cell[4]), cell[2], cell[3], java.util.Map.of()));
            }

            LocalDate today = LocalDate.now(DOUALA);
            Instant now = Instant.now();
            var stock = new SqliteStockRepository(database, owner.id());
            for (Product product : products) {
                stock.record(new StockMovement(UUID.randomUUID(), id, product.id(), here, StockMovement.Type.DELIVERY,
                        delivered(product), "Livraison du fournisseur", at(today.minusDays(8), LocalTime.of(8, 15))));
                shop.stock().setMinimum(id, product.id(), 10_000);
            }

            Random random = new Random(2026);
            for (int daysAgo = 6; daysAgo >= 1; daysAgo--) {
                LocalDate day = today.minusDays(daysAgo);
                int count = 6 + random.nextInt(5);
                for (int i = 0; i < count; i++) {
                    LocalTime time = LocalTime.of(8, 0).plusMinutes(660L * i / count + random.nextInt(50));
                    sell(database, shop, random.nextInt(4) == 0 ? owner : cashier, at(day, time), basket(shop, products, random));
                }
            }
            for (int minutesAgo : new int[] {170, 131, 94, 52, 23}) {
                sell(database, shop, cashier, now.minus(Duration.ofMinutes(minutesAgo)), basket(shop, products, random));
            }
            // One mistake, cancelled by the owner: it stays in the history and its articles are back in stock.
            Sale mistake = sell(database, shop, cashier, now.minus(Duration.ofMinutes(11)),
                    List.of(new SaleItemRequest(find(products, "SAV-1").id(), 3_000)));
            new SaleService(new SqliteSaleRepository(database, owner.id()), new SqliteProductRepository(database))
                    .voidCashSale(UUID.randomUUID(), id, mistake.id(), here, owner.id(), "Erreur de quantité");
            // The two products to reorder: what is left is counted, so the demo always shows the same alerts.
            for (Product product : products) {
                if (!RUNNING_OUT.contains(product.modelReference())) continue;
                long left = shop.stock().current(id, product.id()).quantityMilli();
                if (left > 3_000) shop.stock().adjust(UUID.randomUUID(), id, product.id(), here, 3_000 - left, "Comptage du stock");
            }

            System.out.println("Demo shop made in " + folder);
            System.out.println("  Products: " + products.size() + ", sales: " + shop.sales().listSales(id).size() + " (1 cancelled)");
            System.out.println("  Owner:   Awa, PIN " + OWNER_PIN + "  (recovery code " + access.recoveryCode() + ")");
            System.out.println("  Cashier: Jean, PIN " + CASHIER_PIN);
        }
    }

    private static long delivered(Product product) {
        if (RUNNING_OUT.contains(product.modelReference())) return 45_000;
        return product.unitPrice() >= 10_000 ? 30_000 : 90_000;
    }

    /** One to four different products that are still in stock; loose goods are also sold by the half. */
    private static List<SaleItemRequest> basket(AppContext shop, List<Product> products, Random random) throws SQLException {
        List<SaleItemRequest> basket = new ArrayList<>();
        Set<UUID> chosen = new HashSet<>();
        int wanted = 1 + random.nextInt(4);
        while (basket.size() < wanted) {
            Product product = products.get(random.nextInt(products.size()));
            boolean loose = product.unit().equals("kg") || product.unit().equals("litre");
            long quantity = product.unitPrice() >= 10_000 ? 1_000 : loose ? 500L * (1 + random.nextInt(6)) : 1_000L * (1 + random.nextInt(3));
            if (!chosen.add(product.id())) continue;
            if (shop.stock().current(shop.shopId(), product.id()).quantityMilli() < quantity) continue;
            basket.add(new SaleItemRequest(product.id(), quantity));
        }
        return basket;
    }

    private static Sale sell(SqliteDatabase database, AppContext shop, StaffMember seller, Instant when,
                             List<SaleItemRequest> basket) throws SQLException {
        UUID saleId = UUID.randomUUID();
        String receipt = "REC-" + DateTimeFormatter.BASIC_ISO_DATE.format(LocalDate.ofInstant(when, DOUALA)) + "-"
                + saleId.toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        return new SaleService(new Dated(new SqliteSaleRepository(database, seller.id()), when),
                new SqliteProductRepository(database))
                .makeCashSale(saleId, shop.shopId(), shop.deviceId(), receipt, basket).sale();
    }

    /** Saves a sale as usual, but with the date it is meant to have in this invented week. */
    private record Dated(SaleRepository sales, Instant when) implements SaleRepository {
        @Override public SaleResult recordSale(Sale sale) throws SQLException { return sales.recordSale(dated(sale)); }

        @Override public SaleResult recordSale(Sale sale, CashSaleRequest request) throws SQLException {
            return sales.recordSale(dated(sale), request);
        }

        private Sale dated(Sale sale) {
            return new Sale(sale.id(), sale.shopId(), sale.receiptNumber(), sale.deviceId(), sale.paymentMethod(),
                    sale.totalAmount(), when, sale.items());
        }

        @Override public Optional<Sale> findById(UUID shopId, UUID saleId) throws SQLException { return sales.findById(shopId, saleId); }

        @Override public List<Sale> listByShop(UUID shopId) throws SQLException { return sales.listByShop(shopId); }
    }

    private static Product find(List<Product> products, String reference) {
        return products.stream().filter(product -> reference.equals(product.modelReference())).findFirst().orElseThrow();
    }

    private static Instant at(LocalDate day, LocalTime time) { return day.atTime(time).atZone(DOUALA).toInstant(); }

    private static void stop(String why) {
        System.err.println(why);
        System.exit(2);
    }
}

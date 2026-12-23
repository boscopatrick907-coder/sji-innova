package cm.sji.innova.desktop.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductFamilyRepository;
import cm.sji.innova.core.persistence.SqliteProductImportRepository;
import cm.sji.innova.core.persistence.SqliteProductPhotoRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductFamily;
import cm.sji.innova.core.product.ProductFamilyService;
import cm.sji.innova.core.product.photo.ProductPhoto;
import cm.sji.innova.core.product.photo.ProductPhotoService;
import cm.sji.innova.core.sale.SaleAuditRecord;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.sale.SaleStatus;
import cm.sji.innova.core.stock.StockLevel;
import cm.sji.innova.core.stock.StockMovement;
import cm.sji.innova.desktop.evidence.Evidence;
import cm.sji.innova.desktop.evidence.EvidenceDecision;
import cm.sji.innova.desktop.evidence.EvidenceService;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.DataFolderCoordinator;
import cm.sji.innova.desktop.shell.LocalAppData;
import cm.sji.innova.desktop.stock.FilePendingReceiptStore;
import cm.sji.innova.desktop.stock.PendingReceipt;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * OFF-03d: the roadmap's acceptance check for backup and restore, on a real shop. "Back up a shop with photos
 * and transactions, restore into an isolated installation, and match products, sale totals, balances, photos
 * and recovery behaviour. Corrupt/incompatible backups must leave existing data intact."
 *
 * <p>The shop is Patrick's example: a Riz family with Basmati 5 kg and 25 kg bags, each with its own threshold
 * and photo, loose rice by the kilo and oil by the litre; deliveries, a counted correction, two paid receipts
 * and a cancelled one; a set-aside delivery with its decision. Every figure below was worked out by hand. The
 * restore goes through the same steps as Cella: prepare and schedule in Settings, then {@link RestoreInstaller}
 * at the next start, before the shop is opened.
 */
class RestoreAcceptanceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneId.of("Africa/Douala"));

    @TempDir Path directory;

    private final List<AutoCloseable> toClose = new ArrayList<>();
    private LocalAppData location;
    private DataFolderCoordinator coordinator;
    private AppContext shop;
    private Product basmati5;
    private Product basmati25;
    private Product loose;
    private Product oil;
    private String setAside;
    private Path backup;
    private Shop backedUp;

    @BeforeEach
    void aShopWithVariantsPhotosStockSalesACancellationAndADecidedSetAsideFileIsBackedUp() throws Exception {
        location = new LocalAppData(directory.resolve("shop"));
        coordinator = DataFolderCoordinator.forFolder(location);
        toClose.add(coordinator.join());
        shop = AppContextLoader.load(location);
        UUID id = shop.shopId();
        UUID here = shop.deviceId();

        ProductFamilyService families = families(location, shop);
        ProductFamily riz = families.create(id, "Riz", "Céréales");
        basmati5 = families.createVariant(id, riz.id(), "Basmati 5 kg", 4_500, "BAS-5", 3_800L, null, "bag", Map.of("poids", "5 kg"));
        basmati25 = families.createVariant(id, riz.id(), "Basmati 25 kg", 21_000, "BAS-25", 18_500L, null, "bag", Map.of("poids", "25 kg"));
        loose = families.createVariant(id, riz.id(), "Riz local en vrac", 600, "VRAC", 450L, null, "kg", Map.of());
        oil = shop.products().create(id, "Huile 1 L", 1_200, "HUI-1", 950L, "Épicerie", "litre", Map.of());
        photos(location).setPhoto(id, basmati5.id(), picture("basmati-5.png", Color.ORANGE));
        photos(location).setPhoto(id, basmati25.id(), picture("basmati-25.png", Color.RED));

        shop.stock().receive(UUID.randomUUID(), id, basmati5.id(), here, 40_000, "Livraison 1");
        shop.stock().receive(UUID.randomUUID(), id, basmati25.id(), here, 12_000, "Livraison 1");
        shop.stock().receive(UUID.randomUUID(), id, loose.id(), here, 50_000, "Livraison 1");
        shop.stock().receive(UUID.randomUUID(), id, oil.id(), here, 20_000, "Livraison 1");
        shop.stock().adjust(UUID.randomUUID(), id, basmati25.id(), here, -1_000, "Sac déchiré");
        shop.stock().setMinimum(id, basmati5.id(), 10_000);
        shop.stock().setMinimum(id, basmati25.id(), 3_000);
        shop.stock().setMinimum(id, loose.id(), 50_000);

        shop.sales().makeCashSale(UUID.randomUUID(), id, here, "REC-1",
                List.of(new SaleItemRequest(basmati5.id(), 3_000), new SaleItemRequest(loose.id(), 2_500)));
        shop.sales().makeCashSale(UUID.randomUUID(), id, here, "REC-2",
                List.of(new SaleItemRequest(basmati25.id(), 1_000), new SaleItemRequest(oil.id(), 2_000)));
        UUID mistake = UUID.randomUUID();
        shop.sales().makeCashSale(mistake, id, here, "REC-3", List.of(new SaleItemRequest(basmati5.id(), 2_000)));
        shop.sales().voidCashSale(UUID.randomUUID(), id, mistake, here, UUID.randomUUID(), "Erreur de caisse");
        setAside = decidedSetAsideDelivery(location, shop, oil, "Livraison 9");

        backup = backupOf(location, coordinator, shop, directory.resolve("usb"));
        backedUp = Shop.read(location, shop);
    }

    @AfterEach
    void letGoOfEverything() throws Exception {
        for (int i = toClose.size() - 1; i >= 0; i--) toClose.get(i).close();
    }

    @Test
    void restoredOnAnotherComputerTheShopMatchesFieldByFieldAndTheHandWorkedFiguresAndWorkGoesOn() throws Exception {
        // The figures, by hand, in the shop that was backed up.
        assertHandWorkedFigures(backedUp);

        // A new computer: a fresh installation, with its own empty shop and its own device ID.
        LocalAppData newComputer = new LocalAppData(directory.resolve("new-computer"));
        DataFolderCoordinator theirs = DataFolderCoordinator.forFolder(newComputer);
        UUID newDevice;
        UUID emptyShop;
        try (DataFolderCoordinator.Membership open = theirs.join()) {
            AppContext fresh = AppContextLoader.load(newComputer);
            newDevice = fresh.deviceId();
            emptyShop = fresh.shopId();
            RestorePreparation restores = new RestorePreparation(newComputer, fresh.shopId(), CLOCK);
            RestorePreparation.Summary summary = restores.prepare(backup);
            assertEquals(shop.shopId(), summary.shopId());
            assertFalse(summary.sameShop(), "Settings warns that this backup is of another shop");
            assertEquals(List.of(4L, 3L, 12L, 4), List.of(summary.products(), summary.sales(), summary.stockMovements(), summary.photos()),
                    "What Settings shows before the restore: 4 products; 3 receipts; 12 movements (5 deliveries, 1 correction, 5 sale lines, 1 cancelled line); 2 photos and 2 thumbnails");
            restores.schedule(summary);
        }
        assertNotEquals(shop.deviceId(), newDevice);

        // Cella starts again on that computer: the restore runs before the shop is opened.
        try (DataFolderCoordinator.Membership open = theirs.join()) {
            assertEquals(RestoreInstaller.Outcome.RESTORED, new RestoreInstaller(newComputer, theirs, CLOCK).atStart().outcome());
            AppContext restored = AppContextLoader.load(newComputer);

            assertEquals(shop.shopId(), restored.shopId(), "The shop's identity comes from the backup");
            assertEquals(newDevice, restored.deviceId(), "This computer keeps its own device ID");
            assertEquals(Files.readString(location.shopIdFile()).strip(), Files.readString(newComputer.shopIdFile()).strip());
            Shop after = Shop.read(newComputer, restored);
            assertEquals(backedUp.products(), after.products(), "Every product, field by field");
            assertEquals(backedUp.families(), after.families(), "The Riz family");
            assertEquals(backedUp.levels(), after.levels(), "Every balance and threshold");
            assertEquals(backedUp.movements(), after.movements(), "Every stock movement, with the computer that made it");
            assertEquals(backedUp.sales(), after.sales(), "Every receipt with its lines, totals and cancellation");
            assertEquals(backedUp.audits(), after.audits(), "Every sale's audit records");
            assertEquals(backedUp.photos(), after.photos(), "Every photo record");
            assertEquals(backedUp.photoFiles(), after.photoFiles(), "Every photo and thumbnail, byte for byte");
            assertEquals(backedUp, after);
            assertHandWorkedFigures(after);

            // The set-aside delivery comes back inactive, with its decision; nothing waits for a decision.
            assertEquals(sha(location.directory().resolve(setAside)), sha(newComputer.directory().resolve("recovery-evidence").resolve(setAside)));
            assertEquals(decisionFiles(location), decisionFiles(newComputer), "The decision comes with it");
            assertFalse(Files.exists(newComputer.directory().resolve(setAside)), "Not active again");
            EvidenceService evidence = evidence(newComputer, restored);
            assertEquals(List.of(), evidence.inventory());
            for (String saved : BackupService.SAVED_REQUESTS) {
                assertFalse(Files.exists(newComputer.directory().resolve(saved)), "No saved request comes back: " + saved);
            }
            assertFalse(Files.exists(newComputer.directory().resolve(BackupService.LAST_BACKUP)), "The other computer's last backup is not this one's");

            // The empty shop that was there is kept aside, with a pre-restore backup of it.
            Path restoreFolder;
            try (var folders = Files.list(newComputer.directory().resolve(RestorePreparation.RESTORE_FOLDER))) {
                restoreFolder = folders.filter(Files::isDirectory).findFirst().orElseThrow();
            }
            assertEquals(emptyShop.toString(), Files.readString(restoreFolder.resolve(RestoreInstaller.OLD).resolve("shop-id.txt")).strip());
            try (var kept = Files.list(restoreFolder.resolve(RestoreInstaller.PRE_RESTORE))) {
                assertEquals(1, kept.filter(file -> file.getFileName().toString().matches("cella-backup-.*\\.zip")).count(), "One pre-restore backup");
            }

            // Work goes on: a sale and a delivery on this computer, then its own backup.
            restored.sales().makeCashSale(UUID.randomUUID(), restored.shopId(), restored.deviceId(), "REC-4",
                    List.of(new SaleItemRequest(basmati25.id(), 1_000)));
            restored.stock().receive(UUID.randomUUID(), restored.shopId(), oil.id(), restored.deviceId(), 5_000, "Livraison 10");
            assertEquals(9_000, restored.stock().current(restored.shopId(), basmati25.id()).quantityMilli());
            assertEquals(24_000, restored.stock().current(restored.shopId(), oil.id()).quantityMilli());
            assertEquals(restored.deviceId(), restored.sales().listSales(restored.shopId()).stream()
                    .filter(sale -> sale.receiptNumber().equals("REC-4")).findFirst().orElseThrow().deviceId(), "Made on this computer");
            Path theirBackup = backupOf(newComputer, theirs, restored, directory.resolve("usb-2"));
            BackupArchive.Contents contents = BackupArchive.check(theirBackup, Files.createDirectories(directory.resolve("scratch")));
            assertEquals(shop.shopId(), contents.shopId());
            assertEquals(newDevice, contents.sourceDeviceId(), "Its backups say which computer made them");
            assertEquals(4, contents.sales());
        }
    }

    @Test
    void aDamagedTruncatedNewerOrForeignFileLeavesTheOtherInstallationExactlyAsItWas() throws Exception {
        LocalAppData other = new LocalAppData(directory.resolve("other-computer"));
        DataFolderCoordinator theirs = DataFolderCoordinator.forFolder(other);
        try (DataFolderCoordinator.Membership open = theirs.join()) {
            AppContext theirShop = AppContextLoader.load(other);
            Product beans = theirShop.products().create(theirShop.shopId(), "Haricots", 800);
            theirShop.stock().receive(UUID.randomUUID(), theirShop.shopId(), beans.id(), theirShop.deviceId(), 10_000, "Livraison");
            theirShop.sales().makeCashSale(UUID.randomUUID(), theirShop.shopId(), theirShop.deviceId(), "H-1",
                    List.of(new SaleItemRequest(beans.id(), 2_000)));
            Shop before = Shop.read(other, theirShop);
            Map<String, String> filesBefore = everyFileIn(other.directory());

            Path scratch = Files.createDirectories(directory.resolve("edits"));
            byte[] whole = Files.readAllBytes(backup);
            byte[] flipped = whole.clone();
            flipped[whole.length / 2] ^= 0x5A;
            Map<String, Path> bad = new LinkedHashMap<>();
            bad.put("one byte changed", Files.write(directory.resolve("changed.zip"), flipped));
            bad.put("cut in half", Files.write(directory.resolve("cut.zip"), Arrays.copyOf(whole, whole.length / 2)));
            bad.put("from a newer Cella", ArchiveEdits.rewrite(backup, directory.resolve("newer.zip"), entries -> {
                entries.put("cella.db", ArchiveEdits.editDatabase(entries.get("cella.db"), scratch, "PRAGMA user_version = 99"));
                ArchiveEdits.relist(entries, manifest -> manifest.setProperty("schemaVersion", "99"));
            }));
            bad.put("not a backup", Files.writeString(directory.resolve("notes.zip"), "not a backup", StandardCharsets.UTF_8));
            RestorePreparation restores = new RestorePreparation(other, theirShop.shopId(), CLOCK);
            for (var file : bad.entrySet()) {
                assertThrows(java.io.IOException.class, () -> restores.prepare(file.getValue()), file.getKey());
            }

            assertEquals(Optional.empty(), restores.scheduled(), "Nothing is scheduled");
            assertEquals(RestoreInstaller.Outcome.NOTHING_SCHEDULED, new RestoreInstaller(other, theirs, CLOCK).atStart().outcome());
            assertEquals(filesBefore, everyFileIn(other.directory()), "Every file of that installation is unchanged, byte for byte");
            assertEquals(before, Shop.read(other, AppContextLoader.load(other)), "and so is its shop");
        }
    }

    @Test
    void restoredOnTheSameComputerTheShopGoesBackToTheBackupAndLaterSalesStayWithTheOldShop() throws Exception {
        UUID id = shop.shopId();
        shop.sales().makeCashSale(UUID.randomUUID(), id, shop.deviceId(), "REC-9", List.of(new SaleItemRequest(basmati5.id(), 1_000)));
        shop.stock().receive(UUID.randomUUID(), id, loose.id(), shop.deviceId(), 25_000, "Livraison après la sauvegarde");
        assertEquals(36_000, shop.stock().current(id, basmati5.id()).quantityMilli());

        RestorePreparation restores = new RestorePreparation(location, id, CLOCK);
        RestorePreparation.Summary summary = restores.prepare(backup);
        assertTrue(summary.sameShop());
        restores.schedule(summary);
        assertEquals(RestoreInstaller.Outcome.RESTORED, new RestoreInstaller(location, coordinator, CLOCK).atStart().outcome());
        AppContext restored = AppContextLoader.load(location);

        assertEquals(shop.deviceId(), restored.deviceId(), "Same computer, same device ID");
        assertEquals(backedUp, Shop.read(location, restored), "The shop is exactly as it was backed up");
        assertEquals(37_000, restored.stock().current(id, basmati5.id()).quantityMilli(), "The later sale is not in it");
        Path old;
        try (var folders = Files.list(location.directory().resolve(RestorePreparation.RESTORE_FOLDER))) {
            old = folders.filter(Files::isDirectory).findFirst().orElseThrow().resolve(RestoreInstaller.OLD);
        }
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + old.resolve("cella.db").toAbsolutePath());
             var rows = connection.createStatement().executeQuery("SELECT count(*) FROM sales WHERE receipt_number = 'REC-9'")) {
            rows.next();
            assertEquals(1, rows.getInt(1), "The sale made after the backup is kept with the old shop, set aside");
        }
    }

    // ----- What is compared -----

    /** Everything a person sees of a shop, read through Cella's own services, in a fixed order. */
    private record Shop(List<Product> products, List<ProductFamily> families, List<StockLevel> levels,
                        Map<UUID, List<StockMovement>> movements, List<SaleState> sales, Map<UUID, List<SaleAuditRecord>> audits,
                        Map<UUID, Optional<ProductPhoto>> photos, Map<String, String> photoFiles) {
        static Shop read(LocalAppData location, AppContext context) throws Exception {
            UUID id = context.shopId();
            List<Product> products = new ArrayList<>(context.products().list(id));
            products.sort(Comparator.comparing(product -> product.id().toString()));
            List<ProductFamily> families = new ArrayList<>(RestoreAcceptanceTest.families(location, context).list(id));
            families.sort(Comparator.comparing(family -> family.id().toString()));
            List<StockLevel> levels = new ArrayList<>(context.stock().list(id));
            levels.sort(Comparator.comparing(level -> level.productId().toString()));
            Map<UUID, List<StockMovement>> movements = new TreeMap<>();
            Map<UUID, Optional<ProductPhoto>> photos = new TreeMap<>();
            for (Product product : products) {
                movements.put(product.id(), context.stock().history(id, product.id()));
                photos.put(product.id(), RestoreAcceptanceTest.photos(location).getPhotoMetadata(id, product.id()));
            }
            List<SaleState> sales = new ArrayList<>(context.sales().listSaleStates(id));
            sales.sort(Comparator.comparing(state -> state.sale().id().toString()));
            Map<UUID, List<SaleAuditRecord>> audits = new TreeMap<>();
            for (SaleState state : sales) audits.put(state.sale().id(), context.sales().listAuditRecords(id, state.sale().id()));
            return new Shop(List.copyOf(products), List.copyOf(families), List.copyOf(levels), movements, List.copyOf(sales), audits,
                    photos, everyFileIn(location.directory().resolve("photos")));
        }
    }

    /** The figures worked out by hand from the fixture. */
    private void assertHandWorkedFigures(Shop shop) {
        Map<UUID, Long> balance = new TreeMap<>();
        Map<UUID, Boolean> low = new TreeMap<>();
        for (StockLevel level : shop.levels()) {
            balance.put(level.productId(), level.quantityMilli());
            low.put(level.productId(), level.lowStock());
        }
        assertEquals(37_000, balance.get(basmati5.id()), "Basmati 5 kg: 40 in, 3 and 2 sold, the 2 of the cancelled receipt back: 37 bags");
        assertEquals(10_000, balance.get(basmati25.id()), "Basmati 25 kg: 12 in, 1 torn, 1 sold: 10 bags");
        assertEquals(47_500, balance.get(loose.id()), "Loose rice: 50 kg in, 2.5 kg sold: 47.5 kg");
        assertEquals(19_000, balance.get(oil.id()), "Oil: 20 L and 1 L in, 2 L sold: 19 L");
        assertEquals(Map.of(basmati5.id(), false, basmati25.id(), false, loose.id(), true, oil.id(), false), low,
                "Only the loose rice is at or under its threshold (47.5 kg of 50 kg)");
        Map<String, SaleStatus> status = new TreeMap<>();
        Map<String, Long> totals = new TreeMap<>();
        for (SaleState state : shop.sales()) {
            status.put(state.sale().receiptNumber(), state.status());
            totals.put(state.sale().receiptNumber(), state.sale().totalAmount());
        }
        assertEquals(Map.of("REC-1", SaleStatus.PAID, "REC-2", SaleStatus.PAID, "REC-3", SaleStatus.VOIDED), status);
        assertEquals(Map.of("REC-1", 15_000L, "REC-2", 23_400L, "REC-3", 9_000L), totals,
                "REC-1: 3 × 4 500 + 2.5 kg × 600; REC-2: 21 000 + 2 L × 1 200; REC-3: 2 × 4 500");
        assertEquals(38_400, shop.sales().stream().filter(state -> state.status() == SaleStatus.PAID)
                .mapToLong(state -> state.sale().totalAmount()).sum(), "Paid today: 15 000 + 23 400 FCFA");
        assertEquals("Erreur de caisse", shop.sales().stream().filter(state -> state.status() == SaleStatus.VOIDED).findFirst()
                .orElseThrow().voidEvent().orElseThrow().reason());
        assertEquals(2, shop.photoFiles().size() / 2, "Two photos, each with its thumbnail");
    }

    // ----- Helpers -----

    private static ProductFamilyService families(LocalAppData location, AppContext context) {
        return new ProductFamilyService(new SqliteProductFamilyRepository(new SqliteDatabase(location.databaseFile())), context.products());
    }

    private static ProductPhotoService photos(LocalAppData location) {
        return new ProductPhotoService(new SqliteProductPhotoRepository(new SqliteDatabase(location.databaseFile())), location.directory());
    }

    private static EvidenceService evidence(LocalAppData location, AppContext context) {
        return new EvidenceService(location, context.shopId(), context.stock(), context.sales(),
                new SqliteProductImportRepository(new SqliteDatabase(location.databaseFile())), CLOCK);
    }

    private static Path backupOf(LocalAppData location, DataFolderCoordinator coordinator, AppContext context, Path destination)
            throws Exception {
        return new BackupService(location, context.shopId(), context.deviceId(), coordinator, evidence(location, context), CLOCK)
                .create(destination).file();
    }

    /**
     * A delivery another computer saved but could not confirm: it was recorded, its request file was set aside,
     * and the shop decided it is already in the history. Its file name is returned.
     */
    private static String decidedSetAsideDelivery(LocalAppData location, AppContext context, Product product, String reason) throws Exception {
        UUID operation = UUID.randomUUID();
        UUID otherComputer = UUID.randomUUID();
        context.stock().receive(operation, context.shopId(), product.id(), otherComputer, 1_000, reason);
        Path receipts = location.directory().resolve("pending-stock-receipt.properties");
        new FilePendingReceiptStore(receipts).save(new PendingReceipt(operation, context.shopId(), product.id(), otherComputer,
                product.unit(), 1_000, reason));
        String name = new FilePendingReceiptStore(receipts).setAside(operation).getFileName().toString();
        EvidenceService evidence = evidence(location, context);
        Evidence found = evidence.inventory().getFirst();
        evidence.decide(found.fileName(), found.sha256(), "Charles", EvidenceDecision.Outcome.ALREADY_RECORDED, operation,
                reason + " is in the history");
        return name;
    }

    private Path picture(String name, Color color) throws Exception {
        BufferedImage image = new BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 60, 40);
        g.dispose();
        Path file = directory.resolve(name);
        ImageIO.write(image, "png", file.toFile());
        return file;
    }

    private static Map<String, String> decisionFiles(LocalAppData location) throws Exception {
        Map<String, String> decisions = new TreeMap<>();
        for (var file : everyFileIn(location.directory().resolve("recovery-evidence")).entrySet()) {
            if (file.getKey().endsWith(".decision.properties")) decisions.put(file.getKey(), file.getValue());
        }
        return decisions;
    }

    /** Every file under {@code root}, by its path with forward slashes, with its SHA-256; none if it is missing. */
    private static Map<String, String> everyFileIn(Path root) throws Exception {
        Map<String, String> files = new TreeMap<>();
        if (!Files.isDirectory(root)) return files;
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString().replace('\\', '/'), sha(file));
            }
        }
        return files;
    }

    private static String sha(Path file) throws Exception {
        return BackupService.sha256(file);
    }
}

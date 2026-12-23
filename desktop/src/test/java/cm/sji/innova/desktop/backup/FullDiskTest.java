package cm.sji.innova.desktop.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductImportRepository;
import cm.sji.innova.core.persistence.SqliteProductPhotoRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.photo.ProductPhotoService;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.desktop.evidence.EvidenceService;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.DataFolderCoordinator;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.awt.image.BufferedImage;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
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
 * OFF-03d2: a full disk while a backup or a restore writes its files. A fake disk with a few bytes left fails the
 * way Windows says it. Each time, nothing half-written stays, the shop and its last-backup record are not
 * changed, and the failure is the disk's own: never "the backup failed its check" or "not a Cella backup".
 */
class FullDiskTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneId.of("Africa/Douala"));
    private static final String DISK_FULL = "There is not enough space on the disk";

    @TempDir Path directory;

    private final List<AutoCloseable> toClose = new ArrayList<>();
    private LocalAppData location;
    private DataFolderCoordinator coordinator;
    private AppContext shop;
    private Product rice;
    private Path usb;

    @BeforeEach
    void aShopWithAProductAPhotoStockAndASale() throws Exception {
        location = new LocalAppData(directory.resolve("shop"));
        coordinator = DataFolderCoordinator.forFolder(location);
        toClose.add(coordinator.join());
        shop = AppContextLoader.load(location);
        rice = shop.products().create(shop.shopId(), "Rice", 1_000);
        shop.stock().receive(UUID.randomUUID(), shop.shopId(), rice.id(), shop.deviceId(), 10_000, "Delivery");
        shop.sales().makeCashSale(UUID.randomUUID(), shop.shopId(), shop.deviceId(), "REC-1", List.of(new SaleItemRequest(rice.id(), 2_000)));
        Path picture = directory.resolve("rice.png");
        ImageIO.write(new BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB), "png", picture.toFile());
        new ProductPhotoService(new SqliteProductPhotoRepository(new SqliteDatabase(location.databaseFile())), location.directory())
                .setPhoto(shop.shopId(), rice.id(), picture);
        usb = directory.resolve("usb");
    }

    @AfterEach
    void letGoOfEverything() throws Exception {
        for (int i = toClose.size() - 1; i >= 0; i--) toClose.get(i).close();
    }

    // ----- Making a backup -----

    @Test
    void aFullKeyWhileWritingTheBackupLeavesNothingBehindAndKeepsTheLastBackupRecord() throws Exception {
        Path first = service(Writing.FILES).create(usb).file();
        BackupService.LastBackup record = BackupService.lastSuccess(location).orElseThrow();
        String records = records();
        FullDisk disk = new FullDisk(4_096);

        IOException full = assertThrows(IOException.class, () -> service(disk).create(usb));

        assertDiskFull(full);
        assertTrue(disk.failedOn.getFileName().toString().endsWith(".partial"), "It failed while writing the ZIP: " + disk.failedOn);
        assertEquals(List.of(first.getFileName().toString()), namesIn(usb), "No new backup, no part file, no work folder");
        assertEquals(Optional.of(record), BackupService.lastSuccess(location), "The last backup is still the earlier one");
        assertEquals(records, records(), "The shop is not changed");

        shop.sales().makeCashSale(UUID.randomUUID(), shop.shopId(), shop.deviceId(), "REC-2", List.of(new SaleItemRequest(rice.id(), 1_000)));
        assertEquals(2, BackupArchive.check(service(Writing.FILES).create(usb).file(), Files.createDirectories(directory.resolve("scratch")))
                .sales(), "With room again, work and backups go on");
    }

    @Test
    void aFullKeyWhileCheckingTheBackupItWroteIsNotTakenForAFailedCheck() throws Exception {
        long size = Files.size(service(Writing.FILES).create(directory.resolve("measure")).file());
        BackupService.LastBackup record = BackupService.lastSuccess(location).orElseThrow();
        FullDisk disk = new FullDisk(size + 1_024);   // room for the ZIP, not for the copy it checks

        IOException full = assertThrows(IOException.class, () -> service(disk).create(usb));

        assertDiskFull(full);
        assertEquals("cella.db", disk.failedOn.getFileName().toString(), "It failed while checking the ZIP it wrote");
        assertEquals(List.of(), namesIn(usb), "No backup, no part file, no work folder");
        assertEquals(Optional.of(record), BackupService.lastSuccess(location));
    }

    // ----- Preparing a restore -----

    @Test
    void aFullDiskWhileCopyingTheChosenBackupLeavesNothingAndChangesNothing() throws Exception {
        Path backup = service(Writing.FILES).create(usb).file();
        Map<String, String> before = shopFiles();
        FullDisk disk = new FullDisk(1_000);
        RestorePreparation restores = new RestorePreparation(location, shop.shopId(), CLOCK, disk);

        IOException full = assertThrows(IOException.class, () -> restores.prepare(backup));

        assertDiskFull(full);
        assertEquals(RestorePreparation.ARCHIVE, disk.failedOn.getFileName().toString(), "It failed while copying the chosen file");
        assertNothingPrepared(restores, before);
    }

    @Test
    void aFullDiskWhileUnpackingIsNotTakenForADamagedBackupAndLeavesNothing() throws Exception {
        Path backup = service(Writing.FILES).create(usb).file();
        Map<String, String> before = shopFiles();
        FullDisk disk = new FullDisk(Files.size(backup) + 1_024);   // room for the copy, not for what it holds
        RestorePreparation restores = new RestorePreparation(location, shop.shopId(), CLOCK, disk);

        IOException full = assertThrows(IOException.class, () -> restores.prepare(backup));

        assertDiskFull(full);
        assertEquals(RestorePreparation.STAGED, disk.failedOn.getParent().getFileName().toString(), "It failed while unpacking: " + disk.failedOn);
        assertNothingPrepared(restores, before);

        RestorePreparation withRoom = new RestorePreparation(location, shop.shopId(), CLOCK);
        RestorePreparation.Summary summary = withRoom.prepare(backup);
        assertEquals(1, summary.products(), "With room again, the same backup is prepared");
        withRoom.discard(summary.restoreId());
    }

    // ----- Helpers -----

    /** The disk's own failure, as it is: not a refused or damaged backup. */
    private static void assertDiskFull(IOException failure) {
        assertFalse(failure instanceof BackupException, "Not reported as a backup problem: " + failure);
        assertFalse(failure instanceof RestoreException, "Not reported as a restore problem: " + failure);
        assertEquals(DISK_FULL, failure.getMessage());
    }

    private void assertNothingPrepared(RestorePreparation restores, Map<String, String> before) throws Exception {
        assertEquals(Optional.empty(), restores.scheduled(), "Nothing is scheduled");
        Path restore = location.directory().resolve(RestorePreparation.RESTORE_FOLDER);
        assertEquals(Map.of(), everyFileIn(restore), "Nothing half-written is left");
        assertEquals(before, shopFiles(), "The shop's files are not changed, byte for byte");
    }

    private BackupService service(Writing writing) {
        EvidenceService evidence = new EvidenceService(location, shop.shopId(), shop.stock(), shop.sales(),
                new SqliteProductImportRepository(new SqliteDatabase(location.databaseFile())), CLOCK);
        return new BackupService(location, shop.shopId(), shop.deviceId(), coordinator, evidence, CLOCK, BackupService.RENAME, writing);
    }

    /** The shop's products, stock and sales as Cella reads them. */
    private String records() throws Exception {
        return shop.products().list(shop.shopId()) + " " + shop.stock().list(shop.shopId()) + " " + shop.sales().listSaleStates(shop.shopId());
    }

    /** Every file of the shop outside {@code restore/}, with its SHA-256. */
    private Map<String, String> shopFiles() throws Exception {
        Map<String, String> files = everyFileIn(location.directory());
        files.keySet().removeIf(name -> name.startsWith(RestorePreparation.RESTORE_FOLDER + "/"));
        return files;
    }

    private static List<String> namesIn(Path folder) throws Exception {
        if (!Files.isDirectory(folder)) return List.of();
        try (var files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static Map<String, String> everyFileIn(Path root) throws Exception {
        Map<String, String> files = new TreeMap<>();
        if (!Files.isDirectory(root)) return files;
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString().replace('\\', '/'), BackupService.sha256(file));
            }
        }
        return files;
    }

    /**
     * A disk with {@code free} bytes left for every file it opens together. A write that does not fit writes what
     * fits, then fails with the words Windows uses, as a real full disk or USB key does.
     */
    private static final class FullDisk implements Writing {
        private long free;
        Path failedOn;

        FullDisk(long free) {
            this.free = free;
        }

        @Override public OutputStream open(Path file, OpenOption... options) throws IOException {
            return new FilterOutputStream(Files.newOutputStream(file, options)) {
                @Override public void write(int b) throws IOException {
                    write(new byte[] {(byte) b}, 0, 1);
                }

                @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                    if (length > free) {
                        out.write(bytes, offset, (int) free);
                        free = 0;
                        failedOn = file;
                        throw new IOException(DISK_FULL);
                    }
                    free -= length;
                    out.write(bytes, offset, length);
                }
            };
        }
    }
}

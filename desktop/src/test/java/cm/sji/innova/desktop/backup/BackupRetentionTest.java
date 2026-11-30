package cm.sji.innova.desktop.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductImportRepository;
import cm.sji.innova.desktop.evidence.EvidenceService;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.DataFolderCoordinator;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * OFF-03c4c: keeping only the last backups in a backup folder, on real backups of a real shop. Each test puts
 * the files that must stay next to the ones that may go, then checks the exact names left in the folder.
 */
class BackupRetentionTest {
    private static final Instant FIRST = Instant.parse("2026-11-01T08:00:00Z");
    private static final ZoneId DOUALA = ZoneId.of("Africa/Douala");

    @TempDir Path directory;

    private final List<AutoCloseable> toClose = new ArrayList<>();
    private LocalAppData location;
    private DataFolderCoordinator coordinator;
    private AppContext shop;
    private Path usb;

    @BeforeEach
    void aShopWithOneProduct() throws Exception {
        location = new LocalAppData(directory.resolve("data"));
        coordinator = DataFolderCoordinator.forFolder(location);
        toClose.add(coordinator.join());
        shop = AppContextLoader.load(location);
        shop.products().create(shop.shopId(), "Rice", 1_000);
        usb = directory.resolve("usb");
    }

    @AfterEach
    void letGoOfEverything() throws Exception {
        for (int i = toClose.size() - 1; i >= 0; i--) toClose.get(i).close();
    }

    @Test
    void theNewestBackupsOfThisShopFromThisComputerAreKeptAndTheOlderOnesDeletedOldestFirst() throws Exception {
        List<Path> made = new ArrayList<>();
        for (int day = 1; day <= 5; day++) made.add(backup(day));
        Set<String> checksBefore = checkFoldersLeft();
        List<Path> deletedInOrder = new ArrayList<>();

        BackupRetention.Outcome outcome = new BackupRetention(location, shop.shopId(), shop.deviceId(), file -> {
            deletedInOrder.add(file);
            Files.delete(file);
        }).keepLast(usb, 3);

        assertEquals(List.of(made.get(0), made.get(1)), outcome.deleted(), "The two oldest, oldest first");
        assertEquals(List.of(made.get(0), made.get(1)), deletedInOrder);
        assertEquals(List.of(), outcome.notDeleted());
        assertFalse(outcome.restorePending());
        assertEquals(names(made.subList(2, 5)), namesIn(usb), "The three newest are kept");
        assertEquals(checksBefore, checkFoldersLeft(), "Each checked copy is removed from the temporary folder");

        BackupRetention.Outcome again = retention().keepLast(usb, 3);
        assertEquals(List.of(), again.deleted(), "Nothing more to delete");
        assertEquals(names(made.subList(2, 5)), namesIn(usb));
    }

    @Test
    void everyFileThatIsNotSurelyAnOldBackupOfThisShopFromThisComputerIsLeftAlone() throws Exception {
        Path otherComputer = backup(0, UUID.randomUUID());
        Path otherShop = anotherShopsBackup();
        Path oldest = backup(1);
        Path older = backup(2);
        Path newest = backup(10);
        String id = oldest.getFileName().toString().substring(31, 39);

        Files.copy(oldest, usb.resolve("Copy of " + oldest.getFileName()));
        Files.copy(oldest, usb.resolve(oldest.getFileName() + "." + UUID.randomUUID() + ".partial"));
        Files.createDirectories(usb.resolve("old"));
        Files.copy(oldest, usb.resolve("old").resolve(oldest.getFileName()));
        Files.copy(oldest, usb.resolve("cella-backup-2026-10-01-090000-00000000.zip"));   // its name does not hold its ID
        byte[] whole = Files.readAllBytes(oldest);
        Files.write(usb.resolve("cella-backup-2026-10-02-090000-" + id + ".zip"), Arrays.copyOf(whole, whole.length / 2));
        Files.writeString(usb.resolve("cella-backup-2026-10-03-090000-abcdef12.zip"), "not a backup", StandardCharsets.UTF_8);
        Files.createDirectory(usb.resolve("cella-backup-2026-10-04-090000-abcdef12.zip"));
        Set<String> leftAlone = namesIn(usb);
        leftAlone.removeAll(names(List.of(oldest, older)));

        BackupRetention.Outcome outcome = retention().keepLast(usb, 1);

        assertEquals(List.of(oldest, older), outcome.deleted(), "Only this shop's own older backups");
        assertEquals(leftAlone, namesIn(usb), "Everything else is still there");
        assertTrue(Files.exists(otherComputer) && Files.exists(otherShop) && Files.exists(newest));
    }

    @Test
    void theLastRecordedBackupIsKeptEvenWithAnOlderDateAndACopyOfAKeptBackupIsKeptWithItButNotCountedTwice() throws Exception {
        Path day10 = backup(10);
        Path day11 = backup(11);
        Path day12 = backup(12);
        Path copyOfDay12 = Files.copy(day12, usb.resolve("cella-backup-2026-01-01-000000-" + day12.getFileName().toString().substring(31, 39) + ".zip"));
        Path afterTheClockWasSetBack = backup(-30);   // the computer's clock was wrong: the newest backup has the oldest date
        assertEquals(BackupService.lastSuccess(location).orElseThrow().file(), afterTheClockWasSetBack);

        assertEquals(List.of(day10), retention().keepLast(usb, 2).deleted(), "The copy does not count as a second backup");
        assertEquals(names(List.of(day11, day12, copyOfDay12, afterTheClockWasSetBack)), namesIn(usb));

        assertEquals(List.of(day11), retention().keepLast(usb, 1).deleted(), "The copy of the newest is kept with it");
        assertEquals(names(List.of(day12, copyOfDay12, afterTheClockWasSetBack)), namesIn(usb));
    }

    @Test
    void nothingIsDeletedWhileARestoreIsScheduledOrUnderWay() throws Exception {
        List<Path> made = List.of(backup(1), backup(2), backup(3));
        Path note = location.directory().resolve(RestorePreparation.RESTORE_FOLDER).resolve(RestorePreparation.SCHEDULED);
        Path journal = location.directory().resolve(RestoreJournal.FILE);
        for (Path pending : List.of(note, journal)) {
            Files.createDirectories(pending.getParent());
            Files.writeString(pending, "a restore", StandardCharsets.UTF_8);
            BackupRetention.Outcome outcome = retention().keepLast(usb, 1);
            assertTrue(outcome.restorePending(), pending.getFileName().toString());
            assertEquals(List.of(), outcome.deleted());
            assertEquals(names(made), namesIn(usb));
            Files.delete(pending);
        }

        assertEquals(made.subList(0, 2), retention().keepLast(usb, 1).deleted(), "Once the restore is done or cancelled");
    }

    @Test
    void aBackupThatCannotBeDeletedIsReportedAndKeptAndTheOthersAreStillDeleted() throws Exception {
        List<Path> made = List.of(backup(1), backup(2), backup(3));
        BackupRetention.Outcome outcome = new BackupRetention(location, shop.shopId(), shop.deviceId(), file -> {
            if (file.equals(made.get(0))) throw new AccessDeniedException(file.toString());
            Files.delete(file);
        }).keepLast(usb, 1);

        assertEquals(List.of(made.get(1)), outcome.deleted());
        assertEquals(List.of(made.get(0)), outcome.notDeleted());
        assertEquals(names(List.of(made.get(0), made.get(2))), namesIn(usb));
    }

    @Test
    void aFolderThatIsNoLongerThereIsRefusedAndNothingIsDeleted() throws Exception {
        List<Path> made = List.of(backup(1), backup(2));
        Path unplugged = directory.resolve("usb-unplugged");
        Files.move(usb, unplugged);   // the USB key was pulled out after the backup

        assertThrows(java.io.IOException.class, () -> retention().keepLast(usb, 1));
        assertFalse(Files.exists(usb), "The folder is not created again");
        assertEquals(names(made), namesIn(unplugged), "Nothing deleted");
    }

    @Test
    void afterARealRestoreThePreRestoreBackupAndTheOldGenerationInTheDataFolderAreNeverTouched() throws Exception {
        Path first = backup(1);
        backup(2);
        Clock restoreDay = Clock.fixed(FIRST.plus(Duration.ofDays(3)), DOUALA);
        RestorePreparation restores = new RestorePreparation(location, shop.shopId(), restoreDay);
        restores.schedule(restores.prepare(first));
        assertEquals(RestoreInstaller.Outcome.RESTORED, new RestoreInstaller(location, coordinator, restoreDay).atStart().outcome());
        Path restoreFolder = location.directory().resolve(RestorePreparation.RESTORE_FOLDER);
        List<Path> preRestore;
        try (var files = Files.walk(restoreFolder)) {
            preRestore = files.filter(file -> file.getParent().getFileName().toString().equals(RestoreInstaller.PRE_RESTORE)).toList();
        }
        assertEquals(1, preRestore.size(), "The restore kept a pre-restore backup: " + preRestore);
        assertTrue(BackupRetention.NAME.matcher(preRestore.getFirst().getFileName().toString()).matches(),
                "It has a backup's name, and is of this shop from this computer: only its place protects it");
        backup(4);
        Path newest = backup(5);
        Map<String, String> before = everyFileIn(location.directory());
        assertTrue(before.keySet().stream().anyMatch(name -> name.contains("/" + RestoreInstaller.OLD + "/")), "The old generation is kept: " + before.keySet());

        BackupRetention.Outcome outcome = retention().keepLast(usb, 1);

        assertEquals(3, outcome.deleted().size(), "The older backups on the key go");
        assertEquals(Set.of(newest.getFileName().toString()), namesIn(usb));
        assertEquals(before, everyFileIn(location.directory()), "Nothing in the data folder changed, byte for byte");
        assertThrows(BackupException.class, () -> retention().keepLast(preRestore.getFirst().getParent(), 1),
                "Its folder cannot be chosen for the clean-up");
        assertTrue(Files.exists(preRestore.getFirst()));
    }

    @Test
    void neverOnTheSwingThreadNeverInsideTheDataFolderAndAlwaysAtLeastOneKept() throws Exception {
        List<Path> made = List.of(backup(1), backup(2));
        Path inside = Files.createDirectories(location.directory().resolve("old-backups"));
        for (Path one : made) Files.copy(one, inside.resolve(one.getFileName()));

        BackupException refused = assertThrows(BackupException.class, () -> retention().keepLast(inside, 1));
        assertEquals(BackupException.Reason.DESTINATION_REFUSED, refused.reason());
        assertThrows(BackupException.class, () -> retention().keepLast(location.directory(), 1));
        assertThrows(IllegalArgumentException.class, () -> retention().keepLast(usb, 0));
        AtomicReference<Throwable> onTheSwingThread = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try { retention().keepLast(usb, 1); } catch (Throwable thrown) { onTheSwingThread.set(thrown); }
        });
        assertTrue(onTheSwingThread.get() instanceof IllegalStateException, String.valueOf(onTheSwingThread.get()));

        assertEquals(names(made), namesIn(usb), "Nothing deleted");
        assertEquals(names(made), namesIn(inside));
    }

    // ----- Helpers -----

    private BackupRetention retention() {
        return new BackupRetention(location, shop.shopId(), shop.deviceId());
    }

    /** A real backup of this shop, made on this computer {@code day} days after the first of November. */
    private Path backup(int day) throws Exception {
        return backup(day, shop.deviceId());
    }

    /** A real backup of this shop, as the computer {@code device} makes it. */
    private Path backup(int day, UUID device) throws Exception {
        Clock clock = Clock.fixed(FIRST.plus(Duration.ofDays(day)), DOUALA);
        EvidenceService evidence = new EvidenceService(location, shop.shopId(), shop.stock(), shop.sales(),
                new SqliteProductImportRepository(new SqliteDatabase(location.databaseFile())), clock);
        return new BackupService(location, shop.shopId(), device, coordinator, evidence, clock).create(usb).file();
    }

    /**
     * A real backup of another shop, in its own folder, saved on the same key with an older date, and made on
     * this same computer: a computer keeps its device ID when it restores another shop's backup, so only the
     * shop ID tells the two shops' backups apart.
     */
    private Path anotherShopsBackup() throws Exception {
        LocalAppData elsewhere = new LocalAppData(directory.resolve("other"));
        DataFolderCoordinator theirCoordinator = DataFolderCoordinator.forFolder(elsewhere);
        toClose.add(theirCoordinator.join());
        AppContext other = AppContextLoader.load(elsewhere);
        other.products().create(other.shopId(), "Beans", 800);
        Clock clock = Clock.fixed(FIRST, DOUALA);
        EvidenceService evidence = new EvidenceService(elsewhere, other.shopId(), other.stock(), other.sales(),
                new SqliteProductImportRepository(new SqliteDatabase(elsewhere.databaseFile())), clock);
        return new BackupService(elsewhere, other.shopId(), shop.deviceId(), theirCoordinator, evidence, clock).create(usb).file();
    }

    private static Set<String> names(List<Path> files) {
        Set<String> names = new TreeSet<>();
        for (Path file : files) names.add(file.getFileName().toString());
        return names;
    }

    private static Set<String> namesIn(Path folder) throws Exception {
        try (var files = Files.list(folder)) {
            return new TreeSet<>(files.map(file -> file.getFileName().toString()).toList());
        }
    }

    /** Every file under {@code root}, by its path with forward slashes, with its SHA-256. */
    private static Map<String, String> everyFileIn(Path root) throws Exception {
        Map<String, String> files = new TreeMap<>();
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString().replace('\\', '/'), BackupService.sha256(file));
            }
        }
        return files;
    }

    /** The checked copies left in the system's temporary folder. */
    private static Set<String> checkFoldersLeft() throws Exception {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return new TreeSet<>(files.map(file -> file.getFileName().toString()).filter(name -> name.startsWith("cella-check-")).toList());
        }
    }
}

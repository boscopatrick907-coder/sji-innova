package cm.sji.innova.desktop.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductImportRepository;
import cm.sji.innova.core.persistence.SqliteProductPhotoRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.photo.ProductPhotoService;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.desktop.backup.BackupException;
import cm.sji.innova.desktop.backup.BackupRetention;
import cm.sji.innova.desktop.backup.BackupSettings;
import cm.sji.innova.desktop.backup.BackupService;
import cm.sji.innova.desktop.backup.RestoreException;
import cm.sji.innova.desktop.backup.RestorePreparation;
import cm.sji.innova.desktop.evidence.EvidenceService;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.DataFolderCoordinator;
import cm.sji.innova.desktop.shell.FolderMaintenanceException;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.MessageFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * OFF-03c: the Settings screen's backup and restore cards. Most tests give the screen fake actions, which
 * check that every piece of work runs off the Swing event thread; the last one uses the shop's own services.
 * Texts are read through each message's accessible name, the plain words a screen reader gets.
 */
class SettingsPanelTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-12T08:00:00Z"), ZoneId.of("Africa/Douala"));

    private static final String NOTHING_DELETED = "Cella deletes no backup. Choose a number to keep only the last ones.";

    @TempDir Path directory;

    // ----- Opening the screen -----

    @Test
    void buildingTheScreenReadsNothingAndReloadingShowsTheLastBackupAndItsFolder() throws Exception {
        FakeActions actions = new FakeActions();
        actions.last = Optional.of(new BackupService.LastBackup(UUID.randomUUID(), Path.of("E:", "Cella backups", "cella-backup-1.zip"),
                "0".repeat(64), CLOCK.instant().minus(Duration.ofDays(3))));
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);
        assertEquals(0, actions.calls.size(), "Building a hidden screen reads nothing");

        await(edt(panel::reload));

        edt(() -> {
            assertTrue(words(panel, "settingsLastBackup").startsWith("Last backup: "), words(panel, "settingsLastBackup"));
            assertTrue(words(panel, "settingsLastBackup").endsWith("(3 days ago)"), words(panel, "settingsLastBackup"));
            assertEquals(Path.of("E:", "Cella backups").toString(), words(panel, "settingsFolder"), "The last backup's folder is offered again");
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            assertEquals("Replace this shop with a backup.", words(panel, "settingsRestoreSummary"));
            assertTrue(button(panel, "settingsChooseBackup").isVisible());
            assertFalse(button(panel, "settingsCancelScheduled").isVisible());
            return null;
        });
        assertEquals(List.of("lastBackup", "rememberedFolder", "keepLast", "folderIsThere " + Path.of("E:", "Cella backups"), "scheduledRestore"),
                actions.calls);
    }

    @Test
    void withNoBackupYetAFolderMustBeChosenFirst() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("No backup yet.", words(panel, "settingsLastBackup"));
            assertEquals("No folder chosen yet", words(panel, "settingsFolder"));
            assertFalse(button(panel, "settingsCreateBackup").isEnabled(), "No folder, no backup");
            return null;
        });

        chooser.folder = Optional.of(directory.resolve("usb"));
        edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
        await(edt(panel::lastWork));

        edt(() -> {
            assertEquals(directory.resolve("usb").toString(), words(panel, "settingsFolder"));
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            return null;
        });
    }

    // ----- Making a backup -----

    @Test
    void aBackupRunsOffTheSwingThreadWithEveryActionDisabledThenShowsItsResult() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        chooser.folder = Optional.of(directory.resolve("usb"));
        actions.hold = new CountDownLatch(1);
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });

        edt(() -> {
            assertEquals("Making the backup… Sales and stock wait until it is done.", words(panel, "settingsBackupFeedback"));
            assertFalse(button(panel, "settingsCreateBackup").isEnabled());
            assertFalse(button(panel, "settingsChooseFolder").isEnabled());
            assertFalse(button(panel, "settingsChooseBackup").isEnabled());
            assertFalse(keepList(panel).isEnabled());
            return null;
        });
        CompletionStage<Void> reloadMeanwhile = edt(panel::reload);   // reads nothing while the backup runs
        actions.hold.countDown();
        await(reloadMeanwhile);
        await(edt(panel::lastWork));

        edt(() -> {
            assertEquals("Backup saved: cella-backup-2026-11-12-090000-1a2b3c4d.zip", words(panel, "settingsBackupFeedback"));
            assertTrue(words(panel, "settingsLastBackup").endsWith("(today)"), words(panel, "settingsLastBackup"));
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            return null;
        });
        assertEquals(List.of("rememberFolder " + directory.resolve("usb"), "backUp " + directory.resolve("usb")), actions.calls);
    }

    @Test
    void aRefusedBackupSaysWhyInTheShopsWords() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        chooser.folder = Optional.of(directory.resolve("usb"));
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
        await(edt(panel::lastWork));

        Map<Exception, String> refusals = Map.of(
                new FolderMaintenanceException(FolderMaintenanceException.Reason.OTHER_INSTANCE, "x"),
                "Another Cella has this shop open. Close it, then try again.",
                new FolderMaintenanceException(FolderMaintenanceException.Reason.OPERATION_RUNNING, "x"),
                "A delivery, sale or import is in progress. Finish it, then try again.",
                new BackupException(BackupException.Reason.REQUEST_PENDING, List.of("pending-checkout.txt"), "x"),
                "A saved request is waiting: pending-checkout.txt. Finish or retry it first.",
                new BackupException(BackupException.Reason.EVIDENCE_UNRESOLVED, List.of("a.properties", "b.properties"), "x"),
                "Set-aside files are waiting for a decision: a.properties, b.properties.",
                new BackupException(BackupException.Reason.DESTINATION_REFUSED, List.of(), "x"),
                "Choose a folder outside the shop’s data folder, ideally on a USB key or another disk.");
        for (var refusal : refusals.entrySet()) {
            actions.failure = refusal.getKey();
            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));
            edt(() -> {
                assertEquals(refusal.getValue(), words(panel, "settingsBackupFeedback"));
                assertTrue(button(panel, "settingsCreateBackup").isEnabled(), "It can be tried again");
                return null;
            });
        }
    }

    // ----- The backup folder (OFF-03c4) -----

    @Test
    void theRememberedFolderIsOfferedFirstAndAChosenFolderIsRememberedOffTheSwingThread() throws Exception {
        FakeActions actions = new FakeActions();
        actions.last = Optional.of(new BackupService.LastBackup(UUID.randomUUID(), Path.of("E:", "Cella backups", "cella-backup-1.zip"),
                "0".repeat(64), CLOCK.instant()));
        actions.remembered = Optional.of(Path.of("F:", "Cella"));
        FakeChooser chooser = new FakeChooser();
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        await(edt(panel::reload));
        edt(() -> {
            assertEquals(Path.of("F:", "Cella").toString(), words(panel, "settingsFolder"), "The remembered folder, not the last backup's");
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            return null;
        });

        chooser.folder = Optional.of(directory.resolve("usb"));
        edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
        await(edt(panel::lastWork));

        assertEquals(Optional.of(directory.resolve("usb")), actions.remembered);
        assertEquals("rememberFolder " + directory.resolve("usb"), actions.calls.getLast());
        edt(() -> {
            assertEquals(directory.resolve("usb").toString(), words(panel, "settingsFolder"));
            assertEquals("", words(panel, "settingsBackupFeedback"));
            return null;
        });
    }

    @Test
    void aRememberedFolderThatIsNotThereIsReportedAndNoBackupStartsUntilItIsBack() throws Exception {
        FakeActions actions = new FakeActions();
        Path key = Path.of("F:", "Cella");
        actions.last = Optional.of(new BackupService.LastBackup(UUID.randomUUID(), key.resolve("cella-backup-1.zip"), "0".repeat(64),
                CLOCK.instant()));   // recent: no reminder, so only the folder speaks
        actions.remembered = Optional.of(key);
        actions.missing.add(key);
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("The folder " + key + " cannot be found. Plug in the USB key, or choose another folder.",
                    words(panel, "settingsBackupFeedback"));
            assertEquals(key.toString(), words(panel, "settingsFolder"));
            assertFalse(button(panel, "settingsCreateBackup").isEnabled(), "Not into a folder that is not there");
            assertTrue(button(panel, "settingsChooseFolder").isEnabled());
            return null;
        });

        actions.missing.clear();   // the key is plugged in, and the screen is opened again
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("", words(panel, "settingsBackupFeedback"));
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            return null;
        });
    }

    @Test
    void aFolderThatCannotBeRememberedIsStillUsedNow() throws Exception {
        FakeActions actions = new FakeActions();
        actions.rememberFailure = new java.io.IOException("The disk is full");
        FakeChooser chooser = new FakeChooser();
        chooser.folder = Optional.of(directory.resolve("usb"));
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertEquals("Cella uses this folder now, but could not remember it for the next start. The disk is full",
                    words(panel, "settingsBackupFeedback"));
            assertEquals(directory.resolve("usb").toString(), words(panel, "settingsFolder"));
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            return null;
        });
    }

    // ----- The reminder (OFF-03c4b) -----

    @Test
    void theCardRemindsAfterSevenDaysWithoutABackupAndASavedBackupTellsTheWindow() throws Exception {
        FakeActions actions = new FakeActions();
        actions.last = Optional.of(new BackupService.LastBackup(UUID.randomUUID(), directory.resolve("usb").resolve("cella-backup-1.zip"),
                "0".repeat(64), CLOCK.instant().minus(Duration.ofDays(9))));
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);
        List<String> told = new ArrayList<>();
        edt(() -> { panel.whenBackupSaved(() -> told.add("saved on the Swing thread: " + SwingUtilities.isEventDispatchThread())); return null; });
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("The last backup was 9 days ago. Make a new one: it protects the shop if this computer breaks or is lost.",
                    words(panel, "settingsBackupFeedback"));
            button(panel, "settingsCreateBackup").doClick();
            return null;
        });
        await(edt(panel::lastWork));
        edt(() -> { assertTrue(words(panel, "settingsBackupFeedback").startsWith("Backup saved: "), words(panel, "settingsBackupFeedback")); return null; });
        assertEquals(List.of("saved on the Swing thread: true"), told);

        actions.last = Optional.empty();
        actions.failure = new java.io.IOException("x");
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("Make a first backup: it protects the shop if this computer breaks or is lost.", words(panel, "settingsBackupFeedback"));
            button(panel, "settingsCreateBackup").doClick();
            return null;
        });
        await(edt(panel::lastWork));
        assertEquals(1, told.size(), "A refused backup tells nothing");
    }

    // ----- Keeping only the last backups (OFF-03c4c) -----

    @Test
    void theNumberOfBackupsToKeepIsShownThenSavedOffTheSwingThreadAndTheOldChoiceComesBackIfItCannotBeSaved() throws Exception {
        FakeActions actions = new FakeActions();
        actions.keep = OptionalInt.of(10);
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);
        edt(() -> {
            assertEquals("Keep every backup", keepList(panel).getSelectedItem().toString(), "Before reading: every backup is kept");
            assertEquals(NOTHING_DELETED, words(panel, "settingsKeepHint"), "and the hint does not speak of deleting");
            return null;
        });
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("Keep only the last 10", keepList(panel).getSelectedItem().toString());
            assertEquals("Old backups in this folder", keepList(panel).getAccessibleContext().getAccessibleName());
            assertTrue(words(panel, "settingsKeepHint").startsWith("After each new backup, Cella deletes the older ones"), words(panel, "settingsKeepHint"));
            List<String> offered = new ArrayList<>();
            for (int i = 0; i < keepList(panel).getItemCount(); i++) offered.add(keepList(panel).getItemAt(i).toString());
            assertEquals(List.of("Keep every backup", "Keep only the last 5", "Keep only the last 10", "Keep only the last 20",
                    "Keep only the last 30"), offered);
            keepList(panel).setSelectedIndex(3);
            return null;
        });
        await(edt(panel::lastWork));
        assertEquals(OptionalInt.of(20), actions.keep);
        assertEquals("keepLast OptionalInt[20]", actions.calls.getLast());
        edt(() -> {
            assertEquals("Saved. From the next backup, Cella keeps the last 20 backups in this folder.", words(panel, "settingsBackupFeedback"));
            assertTrue(words(panel, "settingsKeepHint").startsWith("After each new backup, Cella deletes the older ones"), words(panel, "settingsKeepHint"));
            keepList(panel).setSelectedIndex(0);
            return null;
        });
        await(edt(panel::lastWork));
        assertEquals(OptionalInt.empty(), actions.keep);
        edt(() -> {
            assertEquals("Saved. Cella keeps every backup.", words(panel, "settingsBackupFeedback"));
            assertEquals(NOTHING_DELETED, words(panel, "settingsKeepHint"), "The hint follows the saved choice");
            return null;
        });

        actions.keepFailure = new java.io.IOException("The disk is full");
        int calls = actions.calls.size();
        edt(() -> { keepList(panel).setSelectedIndex(1); return null; });
        await(edt(panel::lastWork));
        await(edt(panel::lastWork));   // any work started while the old choice was shown again
        edt(() -> {
            assertEquals("This choice could not be saved: The disk is full", words(panel, "settingsBackupFeedback"));
            assertEquals("Keep every backup", keepList(panel).getSelectedItem().toString(), "The saved choice is shown again");
            assertEquals(NOTHING_DELETED, words(panel, "settingsKeepHint"), "A choice that was not saved does not change the hint");
            return null;
        });
        assertEquals(List.of("keepLast OptionalInt[5]"), actions.calls.subList(calls, actions.calls.size()), "Showing it again saves nothing");
        assertEquals(OptionalInt.empty(), actions.keep);
    }

    @Test
    void afterEachBackupTheOlderOnesAreDeletedOnlyWhenTheShopChoseANumberAndTheScreenSaysWhatHappened() throws Exception {
        FakeActions actions = new FakeActions();
        Path usb = directory.resolve("usb");
        actions.remembered = Optional.of(usb);
        actions.keep = OptionalInt.of(5);
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);
        List<String> told = new ArrayList<>();
        edt(() -> { panel.whenBackupSaved(() -> told.add("saved")); return null; });
        await(edt(panel::reload));
        String saved = "Backup saved: cella-backup-2026-11-12-090000-1a2b3c4d.zip";

        Map<BackupRetention.Outcome, String> outcomes = new java.util.LinkedHashMap<>();
        outcomes.put(new BackupRetention.Outcome(List.of(usb.resolve("a.zip"), usb.resolve("b.zip")), List.of(), false),
                saved + "\nOlder backups deleted from this folder: 2.");
        outcomes.put(new BackupRetention.Outcome(List.of(usb.resolve("a.zip")), List.of(usb.resolve("b.zip"), usb.resolve("c.zip")), false),
                saved + "\nOlder backups deleted from this folder: 1.\nThese old backups could not be deleted, so they are kept: b.zip, c.zip");
        outcomes.put(new BackupRetention.Outcome(List.of(), List.of(), true), saved + "\nOld backups are kept while a restore is scheduled.");
        outcomes.put(new BackupRetention.Outcome(List.of(), List.of(), false), saved);
        for (var outcome : outcomes.entrySet()) {
            actions.outcome = outcome.getKey();
            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));
            edt(() -> { assertEquals(outcome.getValue(), words(panel, "settingsBackupFeedback")); return null; });
            assertEquals(List.of("backUp " + usb, "removeOld " + usb + " 5"), actions.calls.subList(actions.calls.size() - 2, actions.calls.size()));
        }

        actions.removeFailure = new java.io.IOException("The USB key was removed");
        edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertEquals(saved + "\nOld backups were not deleted: The USB key was removed", words(panel, "settingsBackupFeedback"));
            assertTrue(words(panel, "settingsLastBackup").endsWith("(today)"), "The backup itself is saved");
            return null;
        });
        assertEquals(5, told.size(), "The window is told after every saved backup, even when old ones were not deleted");

        actions.keep = OptionalInt.empty();
        await(edt(panel::reload));
        edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        assertEquals("backUp " + usb, actions.calls.getLast(), "Keeping every backup deletes nothing");
        edt(() -> { assertEquals(saved, words(panel, "settingsBackupFeedback")); return null; });
    }

    @Test
    void onTheShopsOwnServicesTheChoiceIsRememberedAndTheNextBackupDeletesTheOldestOne() throws Exception {
        LocalAppData location = new LocalAppData(directory.resolve("data"));
        DataFolderCoordinator coordinator = DataFolderCoordinator.forFolder(location);
        try (DataFolderCoordinator.Membership membership = coordinator.join()) {
            AppContext shop = AppContextLoader.load(location);
            shop.products().create(shop.shopId(), "Rice", 1_000);
            Path usb = directory.resolve("usb");
            List<Path> earlier = earlierBackups(location, coordinator, shop, usb);
            FakeChooser chooser = new FakeChooser();
            chooser.folder = Optional.of(usb);
            SettingsPanel panel = panel(new SettingsPanel.ServiceActions(location, shop, CLOCK), chooser, Locale.ENGLISH);
            await(edt(panel::reload));
            edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
            await(edt(panel::lastWork));
            edt(() -> { keepList(panel).setSelectedIndex(1); return null; });
            await(edt(panel::lastWork));
            assertEquals(OptionalInt.of(5), new BackupSettings(location).keepLast(), "Saved in this computer's settings");

            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));

            List<String> left;
            try (var files = Files.list(usb)) { left = files.map(file -> file.getFileName().toString()).sorted().toList(); }
            assertEquals(5, left.size(), left.toString());
            assertFalse(left.contains(earlier.getFirst().getFileName().toString()), "The oldest is deleted");
            for (Path kept : earlier.subList(1, 5)) assertTrue(left.contains(kept.getFileName().toString()), kept.toString());
            Path made = BackupService.lastSuccess(location).orElseThrow().file();
            assertTrue(left.contains(made.getFileName().toString()), "The new one is kept");
            edt(() -> {
                assertEquals("Backup saved: " + made.getFileName() + "\nOlder backups deleted from this folder: 1.", words(panel, "settingsBackupFeedback"));
                return null;
            });

            SettingsPanel afterRestart = panel(new SettingsPanel.ServiceActions(location, shop, CLOCK), new FakeChooser(), Locale.ENGLISH);
            await(edt(afterRestart::reload));
            edt(() -> { assertEquals("Keep only the last 5", keepList(afterRestart).getSelectedItem().toString()); return null; });
        }
    }

    @Test
    void aKeyPulledOutRightAfterTheBackupKeepsTheBackupDeletesNothingAndSaysTheFolderCannotBeFound() throws Exception {
        LocalAppData location = new LocalAppData(directory.resolve("data"));
        DataFolderCoordinator coordinator = DataFolderCoordinator.forFolder(location);
        try (DataFolderCoordinator.Membership membership = coordinator.join()) {
            AppContext shop = AppContextLoader.load(location);
            shop.products().create(shop.shopId(), "Rice", 1_000);
            Path usb = directory.resolve("usb");
            earlierBackups(location, coordinator, shop, usb);
            new BackupSettings(location).rememberFolder(usb);
            new BackupSettings(location).keepLast(OptionalInt.of(5));
            Path unplugged = directory.resolve("usb-unplugged");
            SettingsPanel.Actions real = new SettingsPanel.ServiceActions(location, shop, CLOCK);
            java.util.concurrent.atomic.AtomicBoolean pulledOut = new java.util.concurrent.atomic.AtomicBoolean();
            SettingsPanel.Actions pulledOutAfterTheBackup = (SettingsPanel.Actions) java.lang.reflect.Proxy.newProxyInstance(
                    SettingsPanel.Actions.class.getClassLoader(), new Class<?>[] {SettingsPanel.Actions.class}, (proxy, method, arguments) -> {
                        try {
                            Object result = method.invoke(real, arguments);
                            if (method.getName().equals("backUp") && pulledOut.compareAndSet(false, true)) {
                                Files.move(usb, unplugged);   // once, between the first backup and its clean-up
                            }
                            return result;
                        } catch (java.lang.reflect.InvocationTargetException failed) {
                            throw failed.getCause();
                        }
                    });
            SettingsPanel panel = panel(pulledOutAfterTheBackup, new FakeChooser(), Locale.ENGLISH);
            List<String> told = new ArrayList<>();
            edt(() -> { panel.whenBackupSaved(() -> told.add("saved")); return null; });
            await(edt(panel::reload));
            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));

            Path made = BackupService.lastSuccess(location).orElseThrow().file();
            edt(() -> {
                assertEquals("Backup saved: " + made.getFileName() + "\nThe folder " + usb.toAbsolutePath().normalize()
                        + " can no longer be found, so no old backup was deleted. Plug in the USB key, or choose another folder.",
                        words(panel, "settingsBackupFeedback"));
                assertFalse(button(panel, "settingsCreateBackup").isEnabled(), "No backup into a folder that is not there");
                return null;
            });
            assertEquals(List.of("saved"), told, "The backup itself was saved");
            try (var files = Files.list(unplugged)) { assertEquals(6, files.count(), "Nothing deleted from the key"); }
            assertFalse(Files.exists(usb), "The folder is not created again");

            Files.move(unplugged, usb);   // plugged in again, and Settings opened again
            await(edt(panel::reload));
            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));
            try (var files = Files.list(usb)) { assertEquals(5, files.count(), "Now the two oldest go"); }
        }
    }

    /** Five real backups of {@code shop} in {@code usb}, made 5 to 1 days before {@link #CLOCK}, oldest first. */
    private static List<Path> earlierBackups(LocalAppData location, DataFolderCoordinator coordinator, AppContext shop, Path usb)
            throws Exception {
        List<Path> earlier = new ArrayList<>();
        for (int daysAgo = 5; daysAgo >= 1; daysAgo--) {
            Clock then = Clock.fixed(CLOCK.instant().minus(Duration.ofDays(daysAgo)), CLOCK.getZone());
            EvidenceService evidence = new EvidenceService(location, shop.shopId(), shop.stock(), shop.sales(),
                    new SqliteProductImportRepository(new SqliteDatabase(location.databaseFile())), then);
            earlier.add(new BackupService(location, shop.shopId(), shop.deviceId(), coordinator, evidence, then).create(usb).file());
        }
        return earlier;
    }

    // ----- Restoring -----

    @Test
    void aBackupOfAnotherShopShowsWhatItHoldsAndBothWarningsThenIsScheduledThenCancelled() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        chooser.file = Optional.of(directory.resolve("usb").resolve("cella-backup.zip"));
        actions.summary = summary(false, 2);
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);

        edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
        await(edt(panel::lastWork));

        edt(() -> {
            String summary = words(panel, "settingsRestoreSummary");
            assertTrue(summary.contains("Shop: another shop (" + actions.summary.shopId() + ")"), summary);
            assertTrue(summary.contains("2 products, 1 sales, 3 stock movements, 2 photos"), summary);
            assertTrue(summary.contains("2 set-aside files, kept without being sent again"), summary);
            String warning = words(panel, "settingsRestoreWarning");
            assertTrue(warning.startsWith("This backup is of another shop."), warning);
            assertTrue(warning.contains("Records made after this backup will be replaced."), warning);
            assertTrue(button(panel, "settingsConfirmRestore").isVisible());
            assertTrue(button(panel, "settingsCancelPrepared").isVisible());
            assertFalse(button(panel, "settingsChooseBackup").isVisible());
            return null;
        });

        edt(() -> { button(panel, "settingsConfirmRestore").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertTrue(words(panel, "settingsRestoreWarning").startsWith("A restore is scheduled. Close Cella and open it again"),
                    words(panel, "settingsRestoreWarning"));
            assertTrue(button(panel, "settingsCancelScheduled").isVisible());
            assertFalse(button(panel, "settingsConfirmRestore").isVisible());
            return null;
        });

        edt(() -> { button(panel, "settingsCancelScheduled").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertEquals("The restore was cancelled. Nothing was changed.", words(panel, "settingsRestoreFeedback"));
            assertTrue(button(panel, "settingsChooseBackup").isVisible());
            assertFalse(button(panel, "settingsCancelScheduled").isVisible());
            return null;
        });
        assertEquals(List.of("prepare " + chooser.file.orElseThrow(), "schedule " + actions.summary.restoreId(), "cancelScheduled"), actions.calls);
    }

    @Test
    void aPreparedRestoreCanBeDiscardedAndABackupOfThisShopHasNoShopWarning() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        chooser.file = Optional.of(directory.resolve("cella-backup.zip"));
        actions.summary = summary(true, 0);
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertTrue(words(panel, "settingsRestoreSummary").contains("Shop: this shop"));
            assertFalse(words(panel, "settingsRestoreSummary").contains("set-aside"), "No line for no set-aside file");
            assertTrue(words(panel, "settingsRestoreWarning").startsWith("Records made after this backup will be replaced."));
            return null;
        });

        edt(() -> { button(panel, "settingsCancelPrepared").doClick(); return null; });
        await(edt(panel::lastWork));

        edt(() -> {
            assertEquals("Nothing was changed.", words(panel, "settingsRestoreFeedback"));
            assertEquals("Replace this shop with a backup.", words(panel, "settingsRestoreSummary"));
            assertTrue(button(panel, "settingsChooseBackup").isVisible());
            return null;
        });
        assertEquals("discard " + actions.summary.restoreId(), actions.calls.getLast());
    }

    @Test
    void aFileThatCannotBeRestoredIsRefusedWithItsReasonAndNothingIsScheduled() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        chooser.file = Optional.of(directory.resolve("notes.zip"));
        actions.failure = new BackupException(BackupException.Reason.CHECK_FAILED, List.of("notes.zip"), "The backup cannot be used: Unknown backup format");
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);

        edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
        await(edt(panel::lastWork));

        edt(() -> {
            assertEquals("This file is not a Cella backup that can be used. The backup cannot be used: Unknown backup format",
                    words(panel, "settingsRestoreFeedback"));
            assertTrue(button(panel, "settingsChooseBackup").isVisible() && button(panel, "settingsChooseBackup").isEnabled());
            assertFalse(button(panel, "settingsConfirmRestore").isVisible());
            return null;
        });

        actions.failure = new RestoreException(RestoreException.Reason.ALREADY_SCHEDULED, "x");
        edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> { assertEquals("A restore is already scheduled. Cancel it first.", words(panel, "settingsRestoreFeedback")); return null; });

        actions.failure = null;
        actions.summary = summary(true, 0);
        edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertEquals("", words(panel, "settingsRestoreFeedback"), "An earlier refusal no longer shows");
            assertTrue(button(panel, "settingsConfirmRestore").isVisible());
            return null;
        });
    }

    @Test
    void aScheduledRestoreThatCannotBeReadIsShownWithAWayToCancelIt() throws Exception {
        FakeActions actions = new FakeActions();
        actions.scheduledFailure = new RestoreException(RestoreException.Reason.NOTE_DAMAGED, "x");
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);

        await(edt(panel::reload));

        edt(() -> {
            assertEquals("No backup yet.", words(panel, "settingsLastBackup"));
            assertEquals("The scheduled restore cannot be read. Cancel it, then choose the backup again.", words(panel, "settingsRestoreFeedback"));
            assertTrue(button(panel, "settingsCancelScheduled").isVisible());
            assertFalse(button(panel, "settingsChooseBackup").isVisible());
            button(panel, "settingsCancelScheduled").doClick();
            return null;
        });
        await(edt(panel::lastWork));
        edt(() -> {
            assertTrue(button(panel, "settingsChooseBackup").isVisible());
            assertFalse(button(panel, "settingsCancelScheduled").isVisible());
            return null;
        });
        assertEquals("cancelScheduled", actions.calls.getLast());
    }

    @Test
    void reloadingKeepsAChosenBackupAndStillShowsTheLastBackupWhenTheRestoreStateCannotBeRead() throws Exception {
        FakeActions actions = new FakeActions();
        FakeChooser chooser = new FakeChooser();
        chooser.file = Optional.of(directory.resolve("cella-backup.zip"));
        actions.summary = summary(true, 0);
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
        await(edt(panel::lastWork));

        actions.scheduledFailure = new java.io.IOException("The disk is not ready");
        await(edt(panel::reload));

        edt(() -> {
            assertEquals("No backup yet.", words(panel, "settingsLastBackup"), "The last backup is shown even so");
            assertEquals("Could not finish. The disk is not ready", words(panel, "settingsRestoreFeedback"));
            assertTrue(button(panel, "settingsConfirmRestore").isVisible(), "The chosen backup is still there to confirm");
            return null;
        });
    }

    // ----- Words -----

    @Test
    void everyWordIsInFrenchAndInEnglishWithTheSamePlaceholders() throws Exception {
        ResourceBundle english = ResourceBundle.getBundle(SettingsPanel.BUNDLE, Locale.ENGLISH);
        ResourceBundle french = ResourceBundle.getBundle(SettingsPanel.BUNDLE, Locale.FRENCH);
        assertEquals(english.keySet(), french.keySet());
        for (String key : english.keySet()) {
            assertFalse(english.getString(key).isBlank(), key);
            assertFalse(french.getString(key).isBlank(), key);
            assertEquals(new MessageFormat(english.getString(key)).getFormats().length, new MessageFormat(french.getString(key)).getFormats().length, key);
        }
        SettingsPanel panel = panel(new FakeActions(), new FakeChooser(), Locale.FRENCH);
        await(edt(panel::reload));
        edt(() -> {
            assertEquals("Aucune sauvegarde pour l’instant.", words(panel, "settingsLastBackup"));
            assertEquals("Créer une sauvegarde", button(panel, "settingsCreateBackup").getText());
            assertEquals("Garder toutes les sauvegardes", keepList(panel).getSelectedItem().toString());
            assertEquals("Garder seulement les 10 dernières", keepList(panel).getItemAt(2).toString());
            return null;
        });
    }

    // ----- On the shop's own services -----

    @Test
    void onTheShopsOwnServicesABackupIsMadeThenARestoreIsScheduledAndCancelled() throws Exception {
        LocalAppData location = new LocalAppData(directory.resolve("data"));
        DataFolderCoordinator coordinator = DataFolderCoordinator.forFolder(location);
        try (DataFolderCoordinator.Membership membership = coordinator.join()) {
            AppContext shop = AppContextLoader.load(location);
            Product rice = shop.products().create(shop.shopId(), "Rice", 1_000);
            shop.stock().receive(UUID.randomUUID(), shop.shopId(), rice.id(), shop.deviceId(), 10_000, "Delivery");
            shop.sales().makeCashSale(UUID.randomUUID(), shop.shopId(), shop.deviceId(), "REC-1", List.of(new SaleItemRequest(rice.id(), 1_000)));
            Path picture = directory.resolve("rice.png");
            ImageIO.write(new BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB), "png", picture.toFile());
            new ProductPhotoService(new SqliteProductPhotoRepository(new SqliteDatabase(location.databaseFile())), location.directory())
                    .setPhoto(shop.shopId(), rice.id(), picture);
            FakeChooser chooser = new FakeChooser();
            chooser.folder = Optional.of(directory.resolve("usb"));
            Files.createDirectories(directory.resolve("usb")); // A real directory chooser selects an existing folder.
            SettingsPanel panel = panel(new SettingsPanel.ServiceActions(location, shop, CLOCK), chooser, Locale.ENGLISH);

            await(edt(panel::reload));
            edt(() -> { assertEquals("No backup yet.", words(panel, "settingsLastBackup")); return null; });
            edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
            await(edt(panel::lastWork));
            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));

            List<Path> made;
            try (var files = Files.list(directory.resolve("usb"))) { made = files.toList(); }
            assertEquals(1, made.size(), "One backup on the key");
            edt(() -> {
                assertEquals("Backup saved: " + made.getFirst().getFileName(), words(panel, "settingsBackupFeedback"));
                assertTrue(words(panel, "settingsLastBackup").endsWith("(today)"));
                return null;
            });

            // After a restart, a new screen on the same shop offers the folder it remembered.
            SettingsPanel afterRestart = panel(new SettingsPanel.ServiceActions(location, shop, CLOCK), new FakeChooser(), Locale.ENGLISH);
            await(edt(afterRestart::reload));
            edt(() -> {
                assertEquals(directory.resolve("usb").toAbsolutePath().normalize().toString(), words(afterRestart, "settingsFolder"));
                assertEquals("", words(afterRestart, "settingsBackupFeedback"));
                return null;
            });

            chooser.file = Optional.of(made.getFirst());
            edt(() -> { button(panel, "settingsChooseBackup").doClick(); return null; });
            await(edt(panel::lastWork));
            edt(() -> {
                assertTrue(words(panel, "settingsRestoreSummary").contains("1 products, 1 sales, 2 stock movements, 1 photos"),
                        "One photo is one photo, although it is kept with its thumbnail: " + words(panel, "settingsRestoreSummary"));
                button(panel, "settingsConfirmRestore").doClick();
                return null;
            });
            await(edt(panel::lastWork));
            RestorePreparation restores = new RestorePreparation(location, shop.shopId(), CLOCK);
            assertTrue(restores.scheduled().isPresent(), "The restore is scheduled for the next start");

            edt(() -> { button(panel, "settingsCancelScheduled").doClick(); return null; });
            await(edt(panel::lastWork));
            assertEquals(Optional.empty(), restores.scheduled(), "and cancelled");
        }
    }

    @Test
    void aChosenFolderIsKeptOnReloadEvenWhenRememberingItFailed() throws Exception {
        FakeActions actions = new FakeActions();
        actions.remembered = Optional.of(directory.resolve("old-folder"));
        FakeChooser chooser = new FakeChooser();
        SettingsPanel panel = panel(actions, chooser, Locale.ENGLISH);
        await(edt(panel::reload));
        actions.rememberFailure = new java.io.IOException("The disk is full");
        chooser.folder = Optional.of(directory.resolve("new-folder"));
        edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
        await(edt(panel::lastWork));
        await(edt(panel::reload));
        edt(() -> { assertEquals(directory.resolve("new-folder").toString(), words(panel, "settingsFolder")); return null; });
    }

    @Test
    void aBackupFolderDisconnectedAfterLoadingMustNotBeRecreated() throws Exception {
        LocalAppData location = new LocalAppData(directory.resolve("disconnected-data"));
        DataFolderCoordinator coordinator = DataFolderCoordinator.forFolder(location);
        try (var membership = coordinator.join()) {
            AppContext shop = AppContextLoader.load(location);
            Path usb = Files.createDirectory(directory.resolve("disconnected-usb"));
            FakeChooser chooser = new FakeChooser(); chooser.folder = Optional.of(usb);
            SettingsPanel panel = panel(new SettingsPanel.ServiceActions(location, shop, CLOCK), chooser, Locale.ENGLISH);
            await(edt(panel::reload));
            edt(() -> { button(panel, "settingsChooseFolder").doClick(); return null; });
            await(edt(panel::lastWork));
            Files.delete(usb);
            edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
            await(edt(panel::lastWork));
            assertFalse(Files.exists(usb), "Do not silently recreate an unplugged backup destination");
            assertTrue(new SettingsPanel.ServiceActions(location, shop, CLOCK).lastBackup().isEmpty());
            edt(() -> {
                assertFalse(button(panel, "settingsCreateBackup").isEnabled());
                assertTrue(words(panel, "settingsBackupFeedback").contains("cannot be found"));
                return null;
            });
        }
    }

    @Test
    void aKeyPulledOutWhileTheDatabaseIsCopiedAsksForTheKeyButAnotherDatabaseFailureIsShownAsItIs() throws Exception {
        Path usb = Files.createDirectory(directory.resolve("pulled-usb"));
        FakeActions actions = new FakeActions();
        actions.remembered = Optional.of(usb);
        SettingsPanel panel = panel(actions, new FakeChooser(), Locale.ENGLISH);
        await(edt(panel::reload));

        // The key is there, but full: SQLite's own words, and the shop can try again.
        actions.making = () -> { throw new SQLException("[SQLITE_FULL] database or disk is full"); };
        edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertEquals("Could not finish. [SQLITE_FULL] database or disk is full", words(panel, "settingsBackupFeedback"));
            assertTrue(button(panel, "settingsCreateBackup").isEnabled());
            return null;
        });

        // The key is pulled out while SQLite writes its copy: SQLite fails, not the file system.
        actions.making = () -> {
            Files.delete(usb);
            throw new SQLException("[SQLITE_IOERR_WRITE] disk I/O error");
        };
        edt(() -> { button(panel, "settingsCreateBackup").doClick(); return null; });
        await(edt(panel::lastWork));
        edt(() -> {
            assertEquals("The folder " + usb + " cannot be found. Plug in the USB key, or choose another folder.", words(panel, "settingsBackupFeedback"));
            assertFalse(button(panel, "settingsCreateBackup").isEnabled(), "No backup until the key is back");
            assertEquals("No backup yet.", words(panel, "settingsLastBackup"));
            return null;
        });

        // The key is back.
        Files.createDirectory(usb);
        await(edt(panel::reload));
        edt(() -> { assertTrue(button(panel, "settingsCreateBackup").isEnabled()); return null; });
    }

    // ----- Helpers -----

    /** Answers from its fields, records each call, and fails any call made on the Swing event thread. */
    private static final class FakeActions implements SettingsPanel.Actions {
        final List<String> calls = new ArrayList<>();
        Optional<BackupService.LastBackup> last = Optional.empty();
        Optional<Path> remembered = Optional.empty();
        final List<Path> missing = new ArrayList<>();
        Exception rememberFailure;
        OptionalInt keep = OptionalInt.empty();
        Exception keepFailure;
        BackupRetention.Outcome outcome = new BackupRetention.Outcome(List.of(), List.of(), false);
        Exception removeFailure;
        Exception failure;
        Exception scheduledFailure;
        RestorePreparation.Summary summary;
        CountDownLatch hold;
        Callable<BackupService.Backup> making;   // runs under the real rule for a lost folder

        /** Records a read; fails on the Swing thread. */
        private void read(String call) {
            if (SwingUtilities.isEventDispatchThread()) throw new IllegalStateException("Work on the Swing thread: " + call);
            calls.add(call);
        }

        /** Records an action; fails on the Swing thread, or with {@code failure}. */
        private void called(String call) throws Exception {
            read(call);
            if (failure != null) throw failure;
        }

        @Override public Optional<BackupService.LastBackup> lastBackup() {
            read("lastBackup");
            return last;
        }

        @Override public Optional<Path> rememberedFolder() {
            read("rememberedFolder");
            return remembered;
        }

        @Override public void rememberFolder(Path folder) throws Exception {
            read("rememberFolder " + folder);
            if (rememberFailure != null) throw rememberFailure;
            remembered = Optional.of(folder);
        }

        @Override public boolean folderIsThere(Path folder) {
            read("folderIsThere " + folder);
            return !missing.contains(folder);
        }

        @Override public OptionalInt keepLast() {
            read("keepLast");
            return keep;
        }

        @Override public void keepLast(OptionalInt chosen) throws Exception {
            read("keepLast " + chosen);
            if (keepFailure != null) throw keepFailure;
            keep = chosen;
        }

        @Override public BackupRetention.Outcome removeOld(Path folder, int number) throws Exception {
            read("removeOld " + folder + " " + number);
            if (removeFailure != null) throw removeFailure;
            return outcome;
        }

        @Override public Optional<RestorePreparation.Summary> scheduledRestore() throws Exception {
            read("scheduledRestore");
            if (scheduledFailure != null) throw scheduledFailure;
            return Optional.empty();
        }

        @Override public BackupService.Backup backUp(Path folder) throws Exception {
            called("backUp " + folder);
            if (making != null) return SettingsPanel.inFolder(folder, making);
            if (hold != null && !hold.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("never released");
            return new BackupService.Backup(folder.resolve("cella-backup-2026-11-12-090000-1a2b3c4d.zip"), "0".repeat(64), UUID.randomUUID(),
                    CLOCK.instant(), UUID.randomUUID(), 9, 2, 1, 3, 2, 0);
        }

        @Override public RestorePreparation.Summary prepare(Path backup) throws Exception {
            called("prepare " + backup);
            return summary;
        }

        @Override public void schedule(RestorePreparation.Summary scheduled) throws Exception {
            called("schedule " + scheduled.restoreId());
        }

        @Override public void discard(UUID restoreId) throws Exception {
            called("discard " + restoreId);
        }

        @Override public boolean cancelScheduled() throws Exception {
            called("cancelScheduled");
            return true;
        }
    }

    /** Answers the dialogs without showing any. */
    private static final class FakeChooser implements SettingsPanel.Chooser {
        Optional<Path> folder = Optional.empty();
        Optional<Path> file = Optional.empty();

        @Override public Optional<Path> folder(Component parent, Path current, String title) { return folder; }

        @Override public Optional<Path> backup(Component parent, Path folder, String title, String filter) { return file; }
    }

    private static RestorePreparation.Summary summary(boolean sameShop, int evidence) {
        return new RestorePreparation.Summary(UUID.randomUUID(), "0".repeat(64), UUID.randomUUID(), sameShop, UUID.randomUUID(),
                Instant.parse("2026-11-10T14:30:00Z"), 9, 2, 1, 3, 4, evidence, Map.of("cella.db", "0".repeat(64)));   // 2 photos, 4 files
    }

    private SettingsPanel panel(SettingsPanel.Actions actions, SettingsPanel.Chooser chooser, Locale locale) throws Exception {
        return edt(() -> new SettingsPanel(actions, chooser, locale, CLOCK));
    }

    private static <T> T edt(ThrowingSupplier<T> action) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try { result.set(action.get()); } catch (Throwable thrown) { failure.set(thrown); }
        });
        if (failure.get() instanceof Error error) throw error;
        if (failure.get() instanceof Exception exception) throw exception;
        return result.get();
    }

    private interface ThrowingSupplier<T> { T get() throws Exception; }

    private static void await(CompletionStage<Void> work) throws Exception {
        work.toCompletableFuture().get(30, TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(() -> { });   // the screen has shown the result
    }

    /** The plain words of a message: its accessible name, set with its text. */
    private static String words(Component root, String name) {
        JComponent found = find(root, name);
        if (!(found instanceof JLabel label)) return fail("No label " + name);
        String words = label.getAccessibleContext().getAccessibleName();
        return words == null ? "" : words;
    }

    @SuppressWarnings("unchecked")
    private static JComboBox<Object> keepList(Component root) {
        return find(root, "settingsKeepLast") instanceof JComboBox<?> list ? (JComboBox<Object>) list : fail("No list settingsKeepLast");
    }

    private static AbstractButton button(Component root, String name) {
        return find(root, name) instanceof AbstractButton button ? button : fail("No button " + name);
    }

    private static JComponent find(Component component, String name) {
        if (component instanceof JComponent c && name.equals(c.getName())) return c;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JComponent found = find(child, name);
                if (found != null) return found;
            }
        }
        return null;
    }
}

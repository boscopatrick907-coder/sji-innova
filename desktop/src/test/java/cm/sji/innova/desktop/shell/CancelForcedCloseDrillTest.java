package cm.sji.innova.desktop.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.desktop.ForcedClose;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Component;
import java.awt.Container;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C2: the power cut, for real. A separate Java process shows the owner Cella's window, cancels a sale and is killed
 * when the database has written the whole cancellation but not committed it yet, or just after it committed. The test
 * then opens the same folder again as a person does: the sign-in page, a PIN, and what the screen says. The shop
 * received 10 pieces and sold 2. Disposable data only.
 */
class CancelForcedCloseDrillTest {
    @TempDir Path directory;

    private LocalAppData location;
    private AppContext shop;
    private StaffMember owner;
    private Product soap;
    private UUID sale;

    @BeforeEach
    void aCashierSoldTwoOfTenPieces() throws Exception {
        location = new LocalAppData(directory.resolve("shop"));
        shop = AppContextLoader.load(location);
        soap = shop.products().create(shop.shopId(), "Savon", 500, null, 300L, null, "piece", Map.of());
        shop.stock().receive(UUID.randomUUID(), shop.shopId(), soap.id(), shop.deviceId(), 10_000, "Livraison");
        var staff = new SqliteStaffDirectory(new SqliteDatabase(location.databaseFile()));
        owner = staff.createOwner(shop.shopId(), "Awa", "4826").owner();
        StaffMember cashier = staff.addCashier(shop.shopId(), owner.id(), "Jean", "7391");
        sale = UUID.randomUUID();
        AppContextLoader.signedIn(shop, cashier).sales().makeCashSale(sale, shop.shopId(), shop.deviceId(), "R-1",
                List.of(new SaleItemRequest(soap.id(), 2_000)));
    }

    /** The other process: the owner opens the receipt, gives a reason and confirms. */
    public static class OwnerCancels {
        public static void main(String[] args) throws Exception {
            ForcedClose.watchTheDatabase();
            LocalAppData location = new LocalAppData(Path.of(args[0]));
            AppContext shop = AppContextLoader.load(location);
            StaffMember owner = new SqliteStaffDirectory(new SqliteDatabase(location.databaseFile())).list(shop.shopId()).getFirst();
            ShellPanel shell = window(location);
            edt(() -> { shell.showMain(AppContextLoader.signedIn(shop, owner)); return null; });
            edt(shell::productsReady).toCompletableFuture().get(20, TimeUnit.SECONDS);
            edt(() -> { shell.selectScreen("sales"); return null; });
            waitFor("the till", () -> ((JTable) find(shell, "salesResults")).getRowCount() == 1);
            click(shell, "salesHistory");
            waitFor("the sale", () -> ((JTable) find(shell, "historyTable")).getRowCount() == 1);
            click(shell, "historyOpen");
            click(shell, "receiptCancel");
            edt(() -> { ((JTextField) find(shell, "receiptCancelReason")).setText("Erreur de caisse"); return null; });

            ForcedClose.stopAfter(args[1], 1);
            click(shell, "receiptCancelConfirm");
            Thread.sleep(TimeUnit.SECONDS.toMillis(60));
            ForcedClose.finishedWithoutStopping();
        }
    }

    @Test
    void killedJustBeforeTheDatabaseCommittedTheOwnerSeesItAtTheNextOpeningAndFinishesIt() throws Exception {
        // The cancellation's last statement before the commit: the event and the stock are already written.
        ForcedClose.runAndKill(OwnerCancels.class, location.directory(), "INSERT INTO audit_log", "1");

        Properties left = request();
        assertEquals(sale.toString(), left.getProperty("saleId"));
        assertEquals(owner.id().toString(), left.getProperty("performedBy"));
        assertEquals("Erreur de caisse", left.getProperty("reason"));
        assertFalse(state().voided(), "The database rolled the whole cancellation back");
        assertEquals(8_000, soapLeft());

        // A cashier signs in first: they see nothing about it, and nothing happens to it.
        ShellPanel shell = window(location);
        edt(() -> { shell.start(); return null; });
        signIn(shell, 1, "7391");
        waitFor("the till", () -> ((JTable) find(shell, "salesResults")).getRowCount() == 1);
        assertEquals("", edt(() -> text(shell, "salesCancellationText")));
        assertEquals(left, request());
        click(shell, "signOut");

        // Then the owner: Ventes opens by itself, with the notice.
        signIn(shell, 0, "4826");
        assertEquals("sales", edt(shell::selectedScreenId));
        waitFor("the notice", () -> text(shell, "salesCancellationText").contains("R-1"));
        assertEquals("L’annulation du reçu R-1 n’est pas terminée. Ouvrez le reçu pour réessayer, ou pour garder la vente.",
                edt(() -> text(shell, "salesCancellationText")));
        assertFalse(state().voided(), "Opening sends nothing");
        assertEquals(left, request(), "The request is kept exactly");

        click(shell, "salesCancellationButton");
        assertEquals("Erreur de caisse", edt(() -> ((JTextField) find(shell, "receiptCancelReason")).getText()));
        click(shell, "receiptCancelConfirm");
        waitFor("the cancelled receipt", () -> "Annulée".equals(((JLabel) find(shell, "receiptStatus")).getText()));

        assertEquals(left.getProperty("operationId"), state().voidEvent().orElseThrow().id().toString(), "The original operation");
        assertEquals(owner.id(), state().voidEvent().orElseThrow().performedBy());
        assertEquals(10_000, soapLeft());
        waitFor("the file to go", () -> !Files.exists(location.pendingCancellationFile()));
    }

    @Test
    void killedJustAfterTheDatabaseCommittedTheOwnerIsToldItIsDoneAndTheStockCameBackOnce() throws Exception {
        ForcedClose.runAndKill(OwnerCancels.class, location.directory(), "COMMIT", "1");

        Properties left = request();
        assertTrue(state().voided(), "The database committed it before the kill");
        assertEquals(10_000, soapLeft());

        ShellPanel shell = window(location);
        edt(() -> { shell.start(); return null; });
        signIn(shell, 0, "4826");
        assertEquals("sales", edt(shell::selectedScreenId));
        waitFor("the news", () -> text(shell, "salesCancellationText").startsWith("L’annulation du reçu R-1 est bien enregistrée."));

        assertFalse(Files.exists(location.pendingCancellationFile()), "Opening checked the database and removed the file");
        assertEquals(left.getProperty("operationId"), state().voidEvent().orElseThrow().id().toString());
        assertEquals(10_000, soapLeft(), "Back once");
        assertEquals(1, shop.sales().listAuditRecords(shop.shopId(), sale).size());
    }

    @Test
    void withNothingWaitingTheOwnerStartsOnProductsAsBefore() throws Exception {
        ShellPanel shell = window(location);
        edt(() -> { shell.start(); return null; });
        signIn(shell, 0, "4826");
        assertEquals("products", edt(shell::selectedScreenId));
        edt(shell::productsReady).toCompletableFuture().get(20, TimeUnit.SECONDS);
    }

    // ----- Helpers -----

    /** The window goes on reading in the background: let it finish before its folder is deleted. */
    @AfterEach
    void letTheWindowFinish() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        for (int quiet = 0; quiet < 5; ) {
            assertTrue(System.nanoTime() < end, "The window never finished its background work");
            Thread.sleep(50);
            edt(() -> null);                    // an answer may start another read
            boolean working = Thread.getAllStackTraces().entrySet().stream()
                    .filter(thread -> thread.getKey().getName().startsWith("SwingWorker"))
                    .flatMap(thread -> java.util.Arrays.stream(thread.getValue()))
                    .anyMatch(call -> call.getClassName().startsWith("cm.sji.innova."));
            quiet = working ? 0 : quiet + 1;
        }
    }

    private Properties request() throws Exception {
        assertTrue(Files.exists(location.pendingCancellationFile()), "The request was on the disk before the database was asked");
        Properties saved = new Properties();
        try (Reader reader = Files.newBufferedReader(location.pendingCancellationFile())) { saved.load(reader); }
        return saved;
    }

    private SaleState state() throws Exception { return shop.sales().getSaleState(shop.shopId(), sale).orElseThrow(); }

    private long soapLeft() throws Exception { return shop.stock().current(shop.shopId(), soap.id()).quantityMilli(); }

    private static ShellPanel window(LocalAppData location) throws Exception {
        return edt(() -> {
            FlatLightLaf.setup();
            CatalogStyle.installDefaults();
            return new ShellPanel(Messages.load(Locale.FRENCH), location, () -> AppContextLoader.load(location), () -> { });
        });
    }

    private static void signIn(ShellPanel shell, int person, String pin) throws Exception {
        waitFor("the sign-in page", () -> shell.currentPage() == ShellPanel.Page.SIGN_IN && find(shell, "signInName") != null);
        edt(() -> {
            ((JComboBox<?>) find(shell, "signInName")).setSelectedIndex(person);
            ((JTextField) find(shell, "signInPin")).setText(pin);
            return null;
        });
        click(shell, "signInSubmit");
        waitFor("the main page", () -> shell.currentPage() == ShellPanel.Page.MAIN);
    }

    private static String text(ShellPanel shell, String name) { return ((JTextArea) find(shell, name)).getText(); }

    private static void click(ShellPanel shell, String button) throws Exception {
        waitFor(button + " can be used", () -> find(shell, button) instanceof JButton b && b.isEnabled());
        edt(() -> { ((JButton) find(shell, button)).doClick(); return null; });
    }

    private static <T> T edt(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void waitFor(String what, BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!edt(condition::getAsBoolean)) {
            assertTrue(System.nanoTime() < end, "Never happened: " + what);
            Thread.sleep(20);
        }
    }

    private static Component find(Component root, String name) {
        if (name.equals(root.getName())) return root;
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                Component found = find(child, name);
                if (found != null) return found;
            }
        }
        return null;
    }
}

package cm.sji.innova.desktop.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** C1 through the real window: what the owner and a cashier find on the same receipt. No screen is opened. */
class CancelSaleSignInTest {
    @TempDir Path directory;
    private LocalAppData location;
    private AppContext shop;
    private StaffMember owner;
    private StaffMember cashier;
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
        cashier = staff.addCashier(shop.shopId(), owner.id(), "Jean", "7391");
        sale = UUID.randomUUID();
        AppContextLoader.signedIn(shop, cashier).sales().makeCashSale(sale, shop.shopId(), shop.deviceId(), "R-1",
                List.of(new SaleItemRequest(soap.id(), 2_000)));
    }

    @Test
    void theOwnerCancelsTheCashiersSaleAndTheTillShowsTheStockAgain() throws Exception {
        ShellPanel shell = openReceiptAs(owner);
        assertEquals("8 pièces", tillStock(shell));
        click(shell, "receiptCancel");

        click(shell, "signOut");
        assertEquals(ShellPanel.Page.MAIN, edt(shell::currentPage), "Leaving would lose the question");
        assertTrue(edt(() -> find(shell, "signOutNotice").isVisible()));

        edt(() -> { ((JTextField) find(shell, "receiptCancelReason")).setText("Erreur de caisse"); return null; });
        click(shell, "receiptCancelConfirm");
        waitFor("the cancelled receipt", () -> ((JTextArea) find(shell, "receiptCancelled")).getText().contains("« Erreur de caisse »"));
        waitFor("the till's stock", () -> "10 pièces".equals(tillStockNow(shell)));

        var saved = shop.sales().getSaleState(shop.shopId(), sale).orElseThrow();
        assertEquals(cashier.id(), saved.events().getFirst().performedBy(), "Sold by Jean");
        assertEquals(owner.id(), saved.voidEvent().orElseThrow().performedBy(), "Cancelled by Awa");
        assertEquals(10_000, shop.stock().current(shop.shopId(), soap.id()).quantityMilli());
    }

    @Test
    void aCashierOpensTheSameReceiptWithoutAnyWayToCancelIt() throws Exception {
        ShellPanel shell = openReceiptAs(cashier);
        assertNotNull(edt(() -> find(shell, "receiptTitle")));
        for (String part : List.of("receiptCancel", "receiptCancelConfirm", "receiptCancelReason")) assertNull(edt(() -> find(shell, part)), part);
        assertFalse(shop.sales().getSaleState(shop.shopId(), sale).orElseThrow().voided());
    }

    // ----- Helpers -----

    /** The main window as sign-in shows it to this person, with Ventes, the history and the receipt opened. */
    private ShellPanel openReceiptAs(StaffMember person) throws Exception {
        ShellPanel shell = edt(() -> {
            FlatLightLaf.setup();
            CatalogStyle.installDefaults();
            ShellPanel created = new ShellPanel(Messages.load(Locale.FRENCH), location, () -> shop, () -> { });
            created.showMain(AppContextLoader.signedIn(shop, person));
            return created;
        });
        edt(shell::productsReady).toCompletableFuture().get(20, TimeUnit.SECONDS);
        edt(() -> { shell.selectScreen("sales"); return null; });
        waitFor("the till", () -> ((JTable) find(shell, "salesResults")).getRowCount() == 1);
        click(shell, "salesHistory");
        waitFor("the saved sale", () -> ((JTable) find(shell, "historyTable")).getRowCount() == 1);
        click(shell, "historyOpen");
        return shell;
    }

    private static String tillStock(ShellPanel shell) throws Exception { return edt(() -> tillStockNow(shell)); }

    private static String tillStockNow(ShellPanel shell) {
        JTable results = (JTable) find(shell, "salesResults");
        for (int column = 0; column < results.getColumnCount(); column++) {
            String cell = String.valueOf(results.getValueAt(0, column));
            if (cell.endsWith("pièces")) return cell;
        }
        return "";
    }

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

package cm.sji.innova.desktop.shell;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.persistence.*;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.staff.*;
import cm.sji.innova.desktop.BackgroundWork;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The real window from opening the shop to signing in, on a real database, without a screen. */
class SignInTest {
    @TempDir Path directory;

    @AfterEach void letTheWindowFinish() throws Exception { BackgroundWork.finish(); }
    private LocalAppData location;
    private ShellPanel shell;

    @BeforeEach void openTheWindow() throws Exception {
        location = new LocalAppData(directory.resolve("shop"));
        shell = edt(() -> {
            FlatLightLaf.setup();
            CatalogStyle.installDefaults();
            return new ShellPanel(Messages.load(Locale.FRENCH), location, () -> AppContextLoader.load(location), () -> { });
        });
    }

    private static <T> T edt(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void waitFor(String what, BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!edt(condition::getAsBoolean)) {
            if (System.nanoTime() > end) fail("Never happened: " + what);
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

    private void type(String field, String text) throws Exception {
        edt(() -> { ((JTextField) find(shell, field)).setText(text); return null; });
    }

    private void click(String button) throws Exception {
        waitFor(button + " can be used", () -> find(shell, button) instanceof JButton b && b.isEnabled());
        edt(() -> { ((JButton) find(shell, button)).doClick(); return null; });
    }

    private void waitForPage(ShellPanel.Page page) throws Exception {
        waitFor(page.name(), () -> shell.currentPage() == page);
    }

    private StaffDirectory directory() { return new SqliteStaffDirectory(new SqliteDatabase(location.databaseFile())); }

    private List<String> screens() throws Exception {
        return edt(() -> {
            JList<?> navigation = (JList<?>) findList(shell);
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < navigation.getModel().getSize(); i++) labels.add(navigation.getModel().getElementAt(i).toString());
            return labels;
        });
    }

    private static Component findList(Component root) {
        if (root instanceof JList<?> list && "Navigation principale".equals(list.getAccessibleContext().getAccessibleName())) return root;
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                Component found = findList(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void settle() throws Exception {
        CompletionStage<Void> ready = edt(shell::productsReady);
        ready.toCompletableFuture().get(20, TimeUnit.SECONDS);
        edt(() -> null);
    }

    @Test void firstUseCreatesTheOwnerShowsTheCodeOnceThenOpensEverything() throws Exception {
        edt(() -> { shell.start(); return null; });
        waitForPage(ShellPanel.Page.SIGN_IN);
        type("ownerName", "Awa");
        type("ownerPin", "1234");
        type("ownerPinAgain", "1234");
        click("signInSubmit");
        assertTrue(edt(() -> ((JTextArea) find(shell, "signInFeedback")).getText()).contains("1234"), "Weak PIN refused");
        type("ownerPin", "4826");
        type("ownerPinAgain", "4826");
        click("signInSubmit");
        waitFor("the recovery code", () -> find(shell, "shownRecoveryCode") != null);
        String code = edt(() -> ((JTextField) find(shell, "shownRecoveryCode")).getText());
        assertEquals(ShellPanel.Page.SIGN_IN, edt(shell::currentPage));
        click("signInSubmit");
        waitForPage(ShellPanel.Page.MAIN);
        settle();
        assertEquals(List.of("Accueil", "Produits", "Stock", "Ventes", "Clients", "Fournisseurs", "Équipe", "Paramètres"), screens());
        assertNotNull(edt(() -> find(shell, "addCatalogProduct")));
        assertNull(edt(() -> find(shell, "shownRecoveryCode")));

        click("signOut");
        waitForPage(ShellPanel.Page.SIGN_IN);
        click("forgotPin");
        type("recoveryCode", code);
        type("ownerPin", "5937");
        type("ownerPinAgain", "5937");
        click("signInSubmit");
        waitFor("a new code", () -> find(shell, "shownRecoveryCode") != null);
        UUID shop = AppContextLoader.load(location).shopId();
        var owner = directory().list(shop).getFirst();
        assertInstanceOf(SignInResult.SignedIn.class, directory().signIn(shop, owner.id(), "5937"));
    }

    @Test void aCashierGetsASmallerShopAndCannotLeaveAFilledBasket() throws Exception {
        var app = AppContextLoader.load(location);
        var soap = app.products().create(app.shopId(), "Savon", 500, null, 300L, null, "piece", Map.of());
        app.stock().receive(UUID.randomUUID(), app.shopId(), soap.id(), app.deviceId(), 5_000, "Livraison");
        var owner = directory().createOwner(app.shopId(), "Awa", "4826").owner();
        var jean = directory().addCashier(app.shopId(), owner.id(), "Jean", "7391");

        edt(() -> { shell.start(); return null; });
        waitForPage(ShellPanel.Page.SIGN_IN);
        edt(() -> { ((JComboBox<?>) find(shell, "signInName")).setSelectedIndex(1); return null; });
        type("signInPin", "0000");
        click("signInSubmit");
        waitFor("the wrong PIN message", () -> ((JTextArea) find(shell, "signInFeedback")).getText().contains("4"));
        type("signInPin", "7391");
        click("signInSubmit");
        waitForPage(ShellPanel.Page.MAIN);
        settle();
        assertEquals("sales", edt(shell::selectedScreenId));
        assertEquals(List.of("Accueil", "Produits", "Stock", "Ventes", "Clients"), screens());
        assertEquals("Jean", edt(() -> ((JLabel) find(shell, "signedInName")).getText()));

        edt(() -> { shell.selectScreen("products"); return null; });
        assertNull(edt(() -> find(shell, "addCatalogProduct")));
        assertNull(edt(() -> find(shell, "openCsvImport")));
        edt(() -> { shell.selectScreen("stock"); return null; });
        assertFalse(edt(() -> find(shell, "stockAdjustmentQuantity").getParent().getParent().isVisible()));
        assertNotNull(edt(() -> find(shell, "stockQuantity")));

        edt(() -> { shell.selectScreen("sales"); return null; });
        waitFor("products to sell", () -> ((JTable) find(shell, "salesResults")).getRowCount() == 1);
        edt(() -> { ((JTable) find(shell, "salesResults")).setRowSelectionInterval(0, 0); return null; });
        click("salesAdd");
        click("signOut");
        assertEquals(ShellPanel.Page.MAIN, edt(shell::currentPage));
        assertTrue(edt(() -> find(shell, "signOutNotice").isVisible()));
        edt(() -> { ((JTable) find(shell, "salesBasket")).setRowSelectionInterval(0, 0); return null; });
        click("salesRemove");
        click("signOut");
        waitForPage(ShellPanel.Page.SIGN_IN);
        assertNull(edt(() -> find(shell, "salesBasket")), "The last person's screens are gone");

        var till = AppContextLoader.signedIn(app, jean);
        UUID sale = UUID.randomUUID();
        till.sales().makeCashSale(sale, app.shopId(), app.deviceId(), "R-1", List.of(new SaleItemRequest(soap.id(), 1_000)));
        assertEquals(jean.id(), app.sales().listSaleEvents(app.shopId(), sale).getFirst().performedBy());
    }

    @Test void theOwnerAddsAndDisablesACashier() throws Exception {
        var app = AppContextLoader.load(location);
        var owner = directory().createOwner(app.shopId(), "Awa", "4826").owner();
        var page = edt(() -> new cm.sji.innova.desktop.staff.StaffPanel(directory(), owner, Messages.load(Locale.FRENCH).bundle()));
        edt(() -> { page.reload(); return null; });
        waitFor("the owner", () -> ((JTable) find(page, "staffTable")).getRowCount() == 1);
        edt(() -> {
            ((JTextField) find(page, "cashierName")).setText("Jean");
            ((JTextField) find(page, "cashierPin")).setText("7391");
            ((JTextField) find(page, "cashierPinAgain")).setText("7391");
            ((JButton) find(page, "addCashier")).doClick();
            return null;
        });
        waitFor("the cashier", () -> ((JTable) find(page, "staffTable")).getRowCount() == 2);
        edt(() -> {
            ((JTable) find(page, "staffTable")).setRowSelectionInterval(1, 1);
            ((JButton) find(page, "toggleAccess")).doClick();
            return null;
        });
        waitFor("the change", () -> "Désactivé".equals(((JTable) find(page, "staffTable")).getValueAt(1, 2)));
        assertFalse(directory().list(app.shopId()).get(1).active());
    }
}

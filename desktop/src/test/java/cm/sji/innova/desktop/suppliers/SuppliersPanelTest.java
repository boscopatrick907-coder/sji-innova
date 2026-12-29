package cm.sji.innova.desktop.suppliers;

import static org.junit.jupiter.api.Assertions.*;

import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.supplier.Purchase;
import cm.sji.innova.core.supplier.PurchaseRequest;
import cm.sji.innova.core.supplier.Supplier;
import cm.sji.innova.core.supplier.SupplierRepository;
import cm.sji.innova.core.supplier.SupplierService;
import cm.sji.innova.desktop.BackgroundWork;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.LocalAppData;
import cm.sji.innova.desktop.shell.Messages;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The page is used only through what the owner can see and click. */
class SuppliersPanelTest {
    @TempDir Path directory;
    private AppContext shop;
    private Product oil;
    private Product rice;
    private SuppliersPanel panel;

    @BeforeEach void openShop() throws Exception {
        shop = AppContextLoader.load(new LocalAppData(directory.resolve("shop")));
        oil = shop.products().create(shop.shopId(), "Huile", 1_500, null, 1_200L, null, "piece", Map.of());
        rice = shop.products().create(shop.shopId(), "Riz", 700, null, null, null, "kg", Map.of());
    }

    @AfterEach void finishBackgroundWork() throws Exception { BackgroundWork.finish(); }

    @Test void aSupplierIsAddedThenAPurchaseFillsTheStock() throws Exception {
        open(shop.suppliers());
        click("addSupplier");
        click("saveSupplier");
        assertEquals("Saisissez le nom du fournisseur.", words("supplierFormMessage"));
        assertTrue(edt(panel::hasOpenWork));
        type("supplierNameField", "Ets Kamga");
        type("supplierPhoneField", "677 00 11 22");
        click("saveSupplier");
        assertEquals("Ets Kamga", words("supplierName"));
        assertEquals("Fournisseur enregistré.", words("supplierMessage"));

        click("newPurchase");
        assertFalse(enabled("savePurchase"));
        type("purchaseReference", "FACT-12");
        choose(oil);
        assertEquals("1200", edt(() -> ((JTextField) find("purchaseCost")).getText()), "The known buying price is suggested");
        addLine("10", "1 150");
        choose(rice);
        assertEquals("", edt(() -> ((JTextField) find("purchaseCost")).getText()), "The price of another product must not stay");
        addLine("2,5", "501");
        assertEquals("12\u202f753 FCFA", words("purchaseTotal"), "2.5 kg at 501 is 1 252.5, rounded to 1 253");
        edt(() -> {
            panel.setSize(776, 553);        // the page in the smallest window
            for (int i = 0; i < 5; i++) layOut(panel);
            Component amount = find("purchaseTotal");
            assertTrue(amount.getWidth() >= 120 && amount.getHeight() >= 20, "The total can be read: " + amount.getBounds());
            return null;
        });
        assertEquals(0, stock(oil), "Nothing is saved before the last button");

        click("savePurchase");
        assertEquals("Achat enregistré. Les produits sont dans le stock.", words("supplierMessage"));
        assertEquals(10_000, stock(oil));
        assertEquals(2_500, stock(rice));
        assertEquals(List.of("FACT-12", "Huile", "10 pièce", "1\u202f150", "11\u202f500"), row("supplierPurchases", 0).subList(1, 6));
        assertFalse(edt(panel::hasOpenWork));

        click("suppliersBack");
        assertEquals("12\u202f753", row("suppliersTable", 0).get(3));
    }

    @Test void wrongLinesAreExplainedAndALineCanBeRemoved() throws Exception {
        shop.suppliers().create(shop.shopId(), "Ets Kamga", null);
        open(shop.suppliers());
        openFirstSupplier();
        click("newPurchase");
        choose(oil);
        addLine("1,5", "100");
        assertEquals("Les pièces et les sacs se comptent en nombres entiers, comme 2.", words("purchaseMessage"));
        addLine("2", "douze");
        assertEquals("Saisissez le prix d’achat en francs entiers, comme 3500.", words("purchaseMessage"));
        choose(rice);
        addLine("0", "100");
        assertEquals("Saisissez une quantité comme 2 ou 1,5, avec trois décimales au maximum.", words("purchaseMessage"));
        addLine("99999999999999999", "999999999999");
        assertEquals(0, edt(() -> ((JTable) find("purchaseLines")).getRowCount()));
        addLine("1", "100");
        type("purchaseQuantity", "3");
        click("savePurchase");
        assertEquals("Cliquez sur Ajouter pour cette ligne, ou effacez la quantité.", words("purchaseMessage"));
        assertEquals(0, stock(rice));
        select("purchaseLines");
        click("removePurchaseLine");
        assertFalse(enabled("savePurchase"));
        click("cancelPurchase");
        assertEquals("Ets Kamga", words("supplierName"));
    }

    @Test void aPurchaseSavedWithoutAnAnswerIsNotSavedTwiceWhenTriedAgain() throws Exception {
        Supplier kamga = shop.suppliers().create(shop.shopId(), "Ets Kamga", null);
        List<UUID> operations = new ArrayList<>();
        SupplierRepository real = new cm.sji.innova.core.persistence.SqliteSupplierRepository(
                new cm.sji.innova.core.persistence.SqliteDatabase(shop.location().databaseFile()), null);
        // The purchase reaches the disk, then the first answer is lost, as when a USB disk stops for a moment.
        SupplierRepository losesTheFirstAnswer = (SupplierRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {SupplierRepository.class}, (proxy, method, arguments) -> {
                    try {
                        Object answer = method.invoke(real, arguments);
                        if (method.getName().equals("record")) {
                            operations.add(((PurchaseRequest) arguments[0]).id());
                            if (operations.size() == 1) throw new SQLException("disk I/O error");
                        }
                        return answer;
                    } catch (InvocationTargetException failure) { throw failure.getCause(); }
                });
        open(new SupplierService(losesTheFirstAnswer));
        openFirstSupplier();
        click("newPurchase");
        choose(oil);
        addLine("4", "1000");
        click("savePurchase");
        assertEquals("L’achat n’est pas confirmé. Réessayez : il ne sera enregistré qu’une seule fois.", words("purchaseMessage"));
        click("savePurchase");
        assertEquals("Achat enregistré. Les produits sont dans le stock.", words("supplierMessage"));
        assertEquals(operations.get(0), operations.get(1));
        assertEquals(4_000, stock(oil));
        List<Purchase> saved = shop.suppliers().purchases(shop.shopId(), kamga.id());
        assertEquals(1, saved.size());
    }

    @Test void aProductArchivedMeanwhileRefusesThePurchaseAndKeepsTheLines() throws Exception {
        shop.suppliers().create(shop.shopId(), "Ets Kamga", null);
        open(shop.suppliers());
        openFirstSupplier();
        click("newPurchase");
        choose(oil);
        addLine("4", "1000");
        shop.products().archive(shop.shopId(), oil.id());
        click("savePurchase");
        assertEquals("Un produit a changé ou a été archivé. Vérifiez les lignes. Rien n’a été ajouté au stock.", words("purchaseMessage"));
        assertEquals(1, edt(() -> ((JTable) find("purchaseLines")).getRowCount()));
        assertTrue(enabled("savePurchase"));
    }

    // ----- Helpers -----

    private void open(SupplierService suppliers) throws Exception {
        panel = edt(() -> new SuppliersPanel(suppliers, shop.products(), shop.shopId(), shop.deviceId(), Messages.load(Locale.FRENCH)));
        settle();
    }

    private void openFirstSupplier() throws Exception {
        select("suppliersTable");
        click("openSupplier");
    }

    private void addLine(String quantity, String cost) throws Exception {
        type("purchaseQuantity", quantity);
        type("purchaseCost", cost);
        click("addPurchaseLine");
    }

    private void choose(Product product) throws Exception {
        edt(() -> {
            JComboBox<?> choice = (JComboBox<?>) find("purchaseProduct");
            for (int i = 0; i < choice.getItemCount(); i++) {
                if (((Product) choice.getItemAt(i)).id().equals(product.id())) choice.setSelectedIndex(i);
            }
            assertEquals(product.id(), ((Product) choice.getSelectedItem()).id());
            return null;
        });
    }

    private void type(String field, String text) throws Exception { edt(() -> { ((JTextField) find(field)).setText(text); return null; }); }

    private void select(String table) throws Exception {
        edt(() -> { ((JTable) find(table)).setRowSelectionInterval(0, 0); return null; });
    }

    private void click(String button) throws Exception {
        edt(() -> {
            assertTrue(find(button).isEnabled(), button + " can be used");
            ((JButton) find(button)).doClick();
            return null;
        });
        settle();
    }

    private void settle() throws Exception {
        for (int i = 0; i < 2; i++) {       // saving a purchase then reads the supplier again
            edt(panel::work).get(10, TimeUnit.SECONDS);
            edt(() -> null);
        }
    }

    private boolean enabled(String name) throws Exception { return edt(() -> find(name).isEnabled()); }

    private String words(String name) throws Exception { return edt(() -> ((JLabel) find(name)).getText()); }

    private List<String> row(String table, int row) throws Exception {
        return edt(() -> {
            JTable found = (JTable) find(table);
            List<String> cells = new ArrayList<>();
            for (int i = 0; i < found.getColumnCount(); i++) cells.add(String.valueOf(found.getValueAt(row, i)));
            return cells;
        });
    }

    private long stock(Product product) throws Exception { return shop.stock().current(shop.shopId(), product.id()).quantityMilli(); }

    private static void layOut(Component component) {
        component.doLayout();
        if (component instanceof Container container) for (Component child : container.getComponents()) layOut(child);
    }

    private Component find(String name) {
        Component found = find(panel, name);
        assertNotNull(found, name + " is on the page");
        return found;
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

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}

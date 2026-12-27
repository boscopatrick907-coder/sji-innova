package cm.sji.innova.desktop.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductFamilyRepository;
import cm.sji.innova.core.persistence.SqliteProductRepository;
import cm.sji.innova.core.persistence.SqliteSaleRepository;
import cm.sji.innova.core.persistence.SqliteStockRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductFamilyService;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.shell.Messages;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C3a: the question asked before a sale is saved. A click here is a real mouse click at a point of the page, sent
 * through the event queue to whatever is there at that moment: that is how a double click can reach two different
 * buttons. The shop has 10 pieces of three products. No window opens.
 */
class PaymentPanelTest {
    /** What the 960×600 and the 1100×720 windows leave beside the sidebar. */
    private static final int[][] SIZES = {{792, 600}, {884, 720}};

    @TempDir Path directory;

    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private SqliteDatabase database;
    private ProductService products;
    private StockService stock;
    private FlakySaleRepository repository;
    private SaleService sales;

    @BeforeEach
    void aShopWithThreeProducts() throws Exception {
        database = new SqliteDatabase(directory.resolve("cella.db"));
        database.initialize();
        products = new ProductService(new SqliteProductRepository(database));
        stock = new StockService(new SqliteStockRepository(database));
        repository = new FlakySaleRepository(new SqliteSaleRepository(database));
        sales = new SaleService(repository, new SqliteProductRepository(database));
        for (String name : List.of("Huile", "Riz", "Savon")) {
            Product product = products.create(shop, name, 1_000);
            stock.receive(UUID.randomUUID(), shop, product.id(), device, 10_000, "Livraison");
        }
    }

    // ----- Double clicks -----

    @Test
    void aDoubleClickOnEncaisserOnlyAsksTheQuestion() throws Exception {
        for (int[] size : SIZES) {
            SalesPanel panel = open(Locale.FRENCH, size);
            fillTheBasket(panel);

            doubleClick(panel, middleOf(panel, "salesCheckout"));
            settle(panel);

            assertEquals(0, repository.calls.get(), "Nobody said yet that the cash was received: " + size[0] + "×" + size[1]);
            assertTrue(edt(() -> asked(panel)));
            assertEquals("Total : 3 000 FCFA. Avez-vous reçu le paiement en espèces ?", edt(() -> question(panel)).replace('\u202f', ' ').replace('\u00a0', ' '));
        }
    }

    @Test
    void aDoubleClickOnTheAnswerSavesOneSaleAndPutsNothingInTheNextBasket() throws Exception {
        for (int[] size : SIZES) {
            repository.calls.set(0);
            SalesPanel panel = open(Locale.FRENCH, size);
            panel.doubleClick = TimeUnit.MINUTES.toNanos(1);
            fillTheBasket(panel);
            click(panel, middleOf(panel, "salesCheckout"));
            Point answer = middleOf(panel, "salesConfirm");

            click(panel, answer);
            settle(panel);                                      // the fastest computer: saved before the second click
            assertTrue(edt(() -> button(panel, "salesAdd").isEnabled()), "The products are back under the mouse");
            click(panel, answer);
            settle(panel);

            assertEquals(1, repository.calls.get());
            assertEquals(0, edt(() -> basket(panel).getRowCount()), "Nothing was added by the second click");
        }
    }

    @Test
    void aDoubleClickOnRetourOnlyGoesBackAndALaterClickWorksAsUsual() throws Exception {
        for (int[] size : SIZES) {
            SalesPanel panel = open(Locale.FRENCH, size);
            fillTheBasket(panel);
            click(panel, middleOf(panel, "salesCheckout"));
            Point back = middleOf(panel, "salesBack");
            panel.doubleClick = TimeUnit.MINUTES.toNanos(1);

            doubleClick(panel, back);
            assertFalse(edt(() -> asked(panel)));
            secondClickOnTheList(panel);                        // in another window size, the list may be under the mouse
            assertEquals(List.of("1", "1", "1"), quantities(panel), "The basket is exactly as it was");

            panel.doubleClick = TimeUnit.MILLISECONDS.toNanos(1);       // the same clicks, later
            click(panel, middleOf(panel, "salesAdd"));
            secondClickOnTheList(panel);
            assertEquals(5, quantities(panel).stream().mapToInt(Integer::parseInt).sum(), "Each adds one");
        }
        assertEquals(0, repository.calls.get());
    }

    @Test
    void onlyAMouseClickIsHeldBackSoTheKeyboardIsNeverSlowedDown() throws Exception {
        SalesPanel panel = open(Locale.FRENCH, SIZES[0]);
        fillTheBasket(panel);
        click(panel, middleOf(panel, "salesCheckout"));
        panel.doubleClick = TimeUnit.MINUTES.toNanos(1);
        edt(() -> { button(panel, "salesBack").doClick(); button(panel, "salesAdd").doClick(); return null; });
        assertEquals(4, quantities(panel).stream().mapToInt(Integer::parseInt).sum());
    }

    // ----- What the cashier sees -----

    @Test
    void theWholeBasketStaysVisibleBesideTheQuestionInTheSmallestWindow() throws Exception {
        SalesPanel panel = open(Locale.FRENCH, SIZES[0]);
        fillTheBasket(panel);
        click(panel, middleOf(panel, "salesCheckout"));
        edt(() -> {
            layoutTree(panel);
            JTable lines = basket(panel);
            Rectangle seen = ((JViewport) lines.getParent()).getViewRect();
            for (int row = 0; row < 3; row++) assertTrue(seen.contains(lines.getCellRect(row, 0, true)), "Line " + row + " is hidden: " + seen);
            for (String tool : List.of("salesRemove", "salesResetPrice", "salesCheckout")) assertFalse(shown(panel, button(panel, tool)), tool);
            assertFalse(shown(panel, find(panel, JTable.class, "salesResults")), "The question is in the place of the products");
            for (String name : List.of("salesConfirm", "salesBack", "salesQuestion", "salesTotal")) {
                Component part = find(panel, Component.class, name);
                Rectangle where = SwingUtilities.convertRectangle(part.getParent(), part.getBounds(), panel);
                assertTrue(shown(panel, part) && new Rectangle(panel.getSize()).contains(where), name + " is outside: " + where);
            }
            return null;
        });
    }

    @Test
    void bothAnswersAreWrittenInFullInBothLanguagesAndSizes() throws Exception {
        for (Locale locale : List.of(Locale.FRENCH, Locale.ENGLISH)) for (int[] size : SIZES) {
            SalesPanel panel = open(locale, size);
            fillTheBasket(panel);
            click(panel, middleOf(panel, "salesCheckout"));
            edt(() -> {
                layoutTree(panel);
                for (String name : List.of("salesConfirm", "salesBack")) {
                    JButton button = button(panel, name);
                    assertTrue(button.getWidth() >= button.getPreferredSize().width, locale + " " + size[0] + ": « " + button.getText() + " » is cut");
                }
                return null;
            });
        }
    }

    @Test
    void askingNeverChangesTheWidthsOfTheTwoColumns() throws Exception {
        SalesPanel panel = open(Locale.FRENCH, SIZES[1]);
        fillTheBasket(panel);
        int before = edt(() -> { layoutTree(panel); return where(panel, basket(panel)).x; });
        click(panel, middleOf(panel, "salesCheckout"));
        assertEquals(before, edt(() -> { layoutTree(panel); return where(panel, basket(panel)).x; }));
    }

    @Test
    void whileTheSaleIsSavedTheQuestionStaysAndNothingCanBeClicked() throws Exception {
        SalesPanel panel = open(Locale.FRENCH, SIZES[0]);
        fillTheBasket(panel);
        click(panel, middleOf(panel, "salesCheckout"));
        CountDownLatch saved = new CountDownLatch(1), goOn = new CountDownLatch(1);
        repository.afterSaving = () -> { saved.countDown(); return goOn.await(20, TimeUnit.SECONDS); };
        click(panel, middleOf(panel, "salesConfirm"));
        assertTrue(saved.await(10, TimeUnit.SECONDS));
        edt(() -> {
            assertTrue(asked(panel));
            for (String name : List.of("salesConfirm", "salesBack", "salesAdd", "salesHistory")) assertFalse(button(panel, name).isEnabled(), name);
            return null;
        });
        goOn.countDown();
        settle(panel);
        edt(() -> {
            assertFalse(asked(panel), "The products are back for the next customer");
            assertTrue(shown(panel, find(panel, JTable.class, "salesResults")));
            assertTrue(find(panel, JTextArea.class, "salesNotice").getText().startsWith("Vente enregistrée."));
            return null;
        });
    }

    @Test
    void aRefusedSaleGivesTheBasketAndTheProductsBack() throws Exception {
        SalesPanel panel = open(Locale.FRENCH, SIZES[0]);
        fillTheBasket(panel);
        edt(() -> { basket(panel).setValueAt("50", 0, SalesPanel.COLUMN_QUANTITY); return null; });
        click(panel, middleOf(panel, "salesCheckout"));
        click(panel, middleOf(panel, "salesConfirm"));
        settle(panel);
        edt(() -> {
            assertFalse(asked(panel));
            assertEquals(3, basket(panel).getRowCount());
            assertTrue(shown(panel, find(panel, JTable.class, "salesResults")), "The products are back");
            assertTrue(shown(panel, button(panel, "salesCheckout")) && button(panel, "salesCheckout").isEnabled());
            assertTrue(shown(panel, button(panel, "salesRemove")), "The basket can be changed again");
            return null;
        });
        assertEquals(List.of(), sales.listSales(shop));
    }

    // ----- Helpers -----

    private SalesPanel open(Locale locale, int[] size) throws Exception {
        SalesPanel panel = edt(() -> {
            FlatLightLaf.setup();
            CatalogStyle.installDefaults();
            SalesPanel created = new SalesPanel(sales, products, new ProductFamilyService(new SqliteProductFamilyRepository(database), products),
                    stock, shop, device, new PendingCheckoutStore(directory.resolve("pending-checkout.txt")), Messages.load(locale).bundle());
            created.setSize(size[0], size[1]);
            created.reload();
            return created;
        });
        settle(panel);
        return panel;
    }

    /** One of each product, with the keyboard. */
    private static void fillTheBasket(SalesPanel panel) throws Exception {
        edt(() -> {
            for (String name : List.of("Huile", "Riz", "Savon")) {
                find(panel, JTextField.class, "salesSearch").setText(name);
                button(panel, "salesAdd").doClick();
            }
            return null;
        });
    }

    private static Point middleOf(SalesPanel panel, String name) throws Exception {
        return edt(() -> {
            layoutTree(panel);
            JButton button = button(panel, name);
            assertTrue(shown(panel, button) && button.isEnabled(), name + " cannot be clicked");
            Rectangle where = where(panel, button);
            return new Point((int) where.getCenterX(), (int) where.getCenterY());
        });
    }

    private static void doubleClick(SalesPanel panel, Point point) throws Exception {
        click(panel, point);
        click(panel, point);
    }

    /** Presses and releases the mouse on whatever is at this point now. */
    private static void click(SalesPanel panel, Point point) throws Exception {
        Component under = edt(() -> { layoutTree(panel); return SwingUtilities.getDeepestComponentAt(panel, point.x, point.y); });
        Point inside = edt(() -> SwingUtilities.convertPoint(panel, point, under));
        for (int kind : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new MouseEvent(under, kind, System.currentTimeMillis(),
                    InputEvent.BUTTON1_DOWN_MASK, inside.x, inside.y, 1, false, MouseEvent.BUTTON1));
        }
        edt(() -> null);
    }

    /** The end of a double click on the first product of the list. */
    private static void secondClickOnTheList(SalesPanel panel) throws Exception {
        JTable list = find(panel, JTable.class, "salesResults");
        Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new MouseEvent(list, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                0, 5, 5, 2, false, MouseEvent.BUTTON1));
        edt(() -> null);
    }

    private static boolean asked(SalesPanel panel) { return shown(panel, button(panel, "salesConfirm")); }

    private static String question(SalesPanel panel) { return find(panel, JTextArea.class, "salesQuestion").getText(); }

    private static JTable basket(SalesPanel panel) { return find(panel, JTable.class, "salesBasket"); }

    private static List<String> quantities(SalesPanel panel) throws Exception {
        return edt(() -> java.util.stream.IntStream.range(0, basket(panel).getRowCount())
                .mapToObj(row -> String.valueOf(basket(panel).getValueAt(row, SalesPanel.COLUMN_QUANTITY))).toList());
    }

    private static Rectangle where(SalesPanel panel, Component part) { return SwingUtilities.convertRectangle(part.getParent(), part.getBounds(), panel); }

    private static boolean shown(SalesPanel panel, Component part) {
        for (Component one = part; one != panel; one = one.getParent()) if (!one.isVisible()) return false;
        return true;
    }

    private static void settle(SalesPanel panel) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (edt(panel::isBusy)) {
            assertTrue(System.nanoTime() < deadline, "The page is still busy");
            Thread.sleep(10);
        }
    }

    private static void layoutTree(Component root) {
        for (int pass = 0; pass < 4; pass++) {                      // wrapped text needs its width first
            forgetSizes(root);
            layoutOnce(root);
        }
    }

    private static void forgetSizes(Component root) {
        root.invalidate();
        if (root instanceof Container container) for (Component child : container.getComponents()) forgetSizes(child);
    }

    private static void layoutOnce(Component root) {
        if (root instanceof Container container) {
            container.doLayout();
            for (Component child : container.getComponents()) layoutOnce(child);
        }
    }

    private static JButton button(SalesPanel panel, String name) {
        JButton button = find(panel, JButton.class, name);
        assertNotNull(button, name);
        return button;
    }

    private static <T extends Component> T find(Component root, Class<T> type, String name) {
        if (type.isInstance(root) && name.equals(root.getName())) return type.cast(root);
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                T found = find(child, type, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T> T edt(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        SwingUtilities.invokeAndWait(task);
        try {
            return task.get();
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }
}

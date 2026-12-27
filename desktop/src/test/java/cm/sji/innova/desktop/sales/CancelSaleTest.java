package cm.sji.innova.desktop.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductRepository;
import cm.sji.innova.core.persistence.SqliteSaleRepository;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.persistence.SqliteStockRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleEvent;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.core.stock.StockMovement;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.sales.SaleCancellation.Outcome;
import cm.sji.innova.desktop.shell.Messages;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C1: the owner cancels a sale from its receipt, on a real temporary database and with the core's own
 * permissions. The shop received 10 bags of cement and sold 2 of them (REC-1), so 8 are left. No window opens.
 */
class CancelSaleTest {
    @TempDir Path directory;

    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private SqliteDatabase database;
    private ProductService products;
    private StockService stock;
    private FlakySaleRepository repository;
    private StaffMember owner;
    private SaleService sales;
    private PendingCancellationStore store;
    private Product cement;
    private Sale sale;

    @BeforeEach
    void aShopWhereTwoOfTenBagsWereSold() throws Exception {
        database = new SqliteDatabase(directory.resolve("cella.db"));
        database.initialize();
        products = new ProductService(new SqliteProductRepository(database));
        stock = new StockService(new SqliteStockRepository(database));
        owner = new SqliteStaffDirectory(database).createOwner(shop, "Awa", "4826").owner();
        repository = new FlakySaleRepository(new SqliteSaleRepository(database, owner.id()));
        sales = new SaleService(StaffPermissions.sales(repository, owner), new SqliteProductRepository(database));
        store = new PendingCancellationStore(directory.resolve("pending-cancellation.properties"));
        cement = products.create(shop, "Cement", 28_000, null, 20_000L, null, "bag", Map.of());
        stock.receive(UUID.randomUUID(), shop, cement.id(), device, 10_000, "Delivery");
        sale = sell("REC-1", new SaleItemRequest(cement.id(), 2_000));
    }

    // ----- What the brief asks for -----

    @Test
    void theOwnerCancelsASaleFromItsReceiptAndTheStockComesBack() throws Exception {
        sell("REC-2", new SaleItemRequest(cement.id(), 1_000));
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> {
            assertFalse(questionIsOpen(panel));
            button(panel, "receiptCancel").doClick();
            assertTrue(questionIsOpen(panel), "The question is on the page");
            assertEquals("Cancel receipt REC-1?", find(panel, JLabel.class, "receiptCancelTitle").getText());
            assertEquals("Back into stock: Cement (2 bags). Give 56,000 FCFA back to the customer. The sale stays in the history, marked Cancelled.",
                    words(panel, "receiptCancelEffect"));
            return null;
        });
        assertEquals(7_000, cementLeft(), "Asking changes nothing");

        cancel(panel, "  Wrong quantity ");

        assertEquals(9_000, cementLeft());
        edt(() -> {
            assertTrue(panel.showingDetails(), "Still on the receipt");
            assertEquals("Cancelled", find(panel, JLabel.class, "receiptStatus").getText());
            assertTrue(words(panel, "receiptCancelled").contains("“Wrong quantity”"));
            assertEquals("Sale cancelled. The items are back in stock. Give 56,000 FCFA back to the customer.", words(panel, "receiptCancelAnswer"));
            assertFalse(questionIsOpen(panel));
            assertFalse(button(panel, "receiptCancel").isShowing() || find(panel, CancelSalePanel.class, null).isVisible(), "Nothing more to cancel");
            assertTrue(button(panel, "receiptBack").isEnabled());
            return null;
        });
        SaleEvent cancellation = saved().voidEvent().orElseThrow();
        assertEquals(owner.id(), cancellation.performedBy(), "The record names the owner");
        assertEquals("Wrong quantity", cancellation.reason());
        assertEquals(1, sales.listAuditRecords(shop, sale.id()).size());
    }

    @Test
    void anEmptyOrTooLongReasonIsRefusedAndNothingIsSent() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });

        cancel(panel, "   ");
        assertEquals("Write the reason for the cancellation.", edt(() -> words(panel, "receiptCancelProblem")));
        cancel(panel, "x".repeat(201));
        assertEquals("The reason is too long: 200 characters at most.", edt(() -> words(panel, "receiptCancelProblem")));

        assertTrue(edt(() -> questionIsOpen(panel)));
        assertEquals(List.of(), repository.voids);
        assertFalse(saved().voided());
        cancel(panel, "x".repeat(200));
        assertTrue(saved().voided(), "200 characters are accepted");
    }

    @Test
    void aDoubleClickCancelsOnceAndNothingCanBeClickedMeanwhile() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> {
            button(panel, "receiptCancel").doClick();
            reason(panel).setText("Wrong quantity");
            JButton confirm = button(panel, "receiptCancelConfirm");
            confirm.doClick();
            confirm.doClick();
            confirm.getActionListeners()[0].actionPerformed(new ActionEvent(confirm, ActionEvent.ACTION_PERFORMED, ""));   // a click already waiting
            assertEquals("Cancelling the sale…", words(panel, "receiptCancelProblem"));
            for (String name : List.of("receiptCancelConfirm", "receiptCancelBack", "receiptBack")) assertFalse(button(panel, name).isEnabled(), name);
            assertFalse(reason(panel).isEnabled());
            press(find(panel, SaleDetailsPanel.class, null), KeyEvent.VK_ESCAPE);
            assertTrue(panel.showingDetails() && panel.hasOpenWork(), "Escape does not leave a cancellation on its way");
            return null;
        });
        settle(panel);

        assertEquals(1, repository.voids.size());
        assertEquals(10_000, cementLeft());
        assertEquals(1, stock.history(shop, cement.id()).stream().filter(m -> m.type() == StockMovement.Type.VOID).count());
        assertFalse(edt(panel::hasOpenWork));
    }

    @Test
    void anArchivedProductComesBackOnSale() throws Exception {
        stock.adjust(UUID.randomUUID(), shop, cement.id(), device, -8_000, "Damaged");
        products.archive(shop, cement.id());
        assertEquals(List.of(), products.list(shop));
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });

        cancel(panel, "Wrong product");

        assertEquals(List.of(cement.id()), products.list(shop).stream().map(Product::id).toList());
        assertEquals(2_000, cementLeft());
    }

    @Test
    void aSaleAlreadyCancelledInAnotherWindowSaysSoAndTheStockComesBackOnce() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });
        sales.voidCashSale(UUID.randomUUID(), shop, sale.id(), device, owner.id(), "Seen first in the other window");

        cancel(panel, "Wrong quantity");

        edt(() -> {
            assertEquals("This sale had already been cancelled in another window. The stock did not change again.", words(panel, "receiptCancelAnswer"));
            assertTrue(words(panel, "receiptCancelled").contains("“Seen first in the other window”"), "The first reason stays");
            assertFalse(questionIsOpen(panel));
            return null;
        });
        assertEquals(10_000, cementLeft());
    }

    @Test
    void theHistoryKeepsItsFiltersAndSelection() throws Exception {
        sell("REC-2", new SaleItemRequest(cement.id(), 1_000));
        sell("OTHER-3", new SaleItemRequest(cement.id(), 1_000));
        SalesHistoryPanel panel = history(Locale.ENGLISH);
        edt(() -> {
            find(panel, JTextField.class, "historySearch").setText("rec-");
            select(panel, "REC-1");
            button(panel, "historyOpen").doClick();
            button(panel, "receiptCancel").doClick();
            return null;
        });

        cancel(panel, "Wrong quantity");

        edt(() -> {
            button(panel, "receiptBack").doClick();
            JTable table = find(panel, JTable.class, "historyTable");
            assertEquals("rec-", find(panel, JTextField.class, "historySearch").getText());
            assertEquals(2, table.getRowCount());
            assertEquals("REC-1", table.getValueAt(table.getSelectedRow(), SalesHistoryPanel.COLUMN_RECEIPT));
            assertEquals("Cancelled", table.getValueAt(table.getSelectedRow(), SalesHistoryPanel.COLUMN_STATUS));
            return null;
        });
    }

    // ----- When something fails -----

    @Test
    void aFailureBeforeSavingChangesNothingAndTheNextTryUsesTheSameOperation() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });
        repository.failBeforeVoiding = true;

        cancel(panel, "Wrong quantity");
        edt(() -> {
            assertEquals("The cancellation was not saved. Nothing was changed. Try again.", words(panel, "receiptCancelProblem"));
            assertTrue(questionIsOpen(panel) && reason(panel).isEnabled());
            assertEquals("Paid", find(panel, JLabel.class, "receiptStatus").getText());
            return null;
        });
        assertEquals(8_000, cementLeft());

        cancel(panel, "Wrong quantity, second try");
        assertEquals(10_000, cementLeft());
        assertEquals(2, repository.voids.size());
        assertEquals(1, repository.voids.stream().map(request -> request.operationId()).distinct().count(), "The same operation ID");
    }

    @Test
    void anAnswerLostAfterSavingIsRecognisedAsDone() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });
        repository.failAfterVoiding = true;

        cancel(panel, "Wrong quantity");

        assertEquals("Sale cancelled. The items are back in stock. Give 56,000 FCFA back to the customer.", edt(() -> words(panel, "receiptCancelAnswer")));
        assertEquals(10_000, cementLeft());
        assertEquals(1, repository.voids.size());
    }

    @Test
    void withNoCertainAnswerTheSameRequestIsSentAgainAndTheStockComesBackOnce() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });
        repository.failAfterVoiding = true;
        repository.failReadingState = true;

        cancel(panel, "Wrong quantity");
        edt(() -> {
            assertTrue(words(panel, "receiptCancelProblem").startsWith("The cancellation could not be confirmed. It may have been saved."));
            assertEquals("Try again", button(panel, "receiptCancelConfirm").getText());
            assertFalse(reason(panel).isEnabled(), "The same request, with the same reason");
            assertFalse(panel.hasOpenWork(), "Leaving loses nothing: the request is on the disk");
            return null;
        });
        assertEquals(10_000, cementLeft(), "It was saved, but the page does not know that yet");

        repository.failReadingState = false;
        edt(() -> { button(panel, "receiptCancelConfirm").doClick(); return null; });
        settle(panel);

        assertEquals("Cancelled", edt(() -> find(panel, JLabel.class, "receiptStatus").getText()));
        assertEquals(10_000, cementLeft(), "Not twice");
        assertEquals(2, repository.voids.size());
        assertEquals(repository.voids.get(0), repository.voids.get(1), "Exactly the same request");
    }

    @Test
    void keepingASaleWithAnUncertainAnswerFirstChecksWhatReallyHappened() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); return null; });
        repository.failAfterVoiding = true;
        repository.failReadingState = true;
        cancel(panel, "Wrong quantity");
        repository.failReadingState = false;

        edt(() -> { button(panel, "receiptCancelBack").doClick(); return null; });
        settle(panel);

        edt(() -> {
            assertEquals("Cancelled", find(panel, JLabel.class, "receiptStatus").getText());
            assertFalse(find(panel, CancelSalePanel.class, null).isVisible());
            return null;
        });
        assertEquals("Sale cancelled. The items are back in stock. Give 56,000 FCFA back to the customer.",
                edt(() -> words(panel, "receiptCancelAnswer")), "It had been saved, so the owner is not told that the sale was kept");
        assertEquals(1, repository.voids.size(), "Nothing was sent again");
    }

    @Test
    void theCoreRefusesACashierEvenIfAPageAsked() throws Exception {
        StaffMember jean = new SqliteStaffDirectory(database).addCashier(shop, owner.id(), "Jean", "7391");
        SaleService till = new SaleService(StaffPermissions.sales(repository, jean), new SqliteProductRepository(database));
        var fromTheTill = new SaleCancellation(till, store, shop, device, jean.id());
        var request = fromTheTill.request(UUID.randomUUID(), saved(), "Mine");

        var refused = assertInstanceOf(Outcome.NotCancelled.class, fromTheTill.send(request));
        assertEquals(SaleCancellation.Why.OWNER_ONLY, refused.why());
        var borrowed = assertInstanceOf(Outcome.NotCancelled.class, new SaleCancellation(sales, store, shop, device, jean.id()).send(request));
        assertEquals(SaleCancellation.Why.REFUSED, borrowed.why(), "The owner cannot cancel in someone else's name");
        assertEquals(List.of(), repository.voids);
        assertEquals(8_000, cementLeft());
        assertFalse(store.exists(), "A certain refusal leaves nothing waiting");
    }

    // ----- The page -----

    @Test
    void withoutAnOwnerThereIsNoButtonAndACancelledSaleHasNoneEither() throws Exception {
        ResourceBundle bundle = Messages.load(Locale.ENGLISH).bundle();
        SalesHistoryPanel cashier = edt(() -> new SalesHistoryPanel(sales, shop, bundle, () -> { }));
        edt(() -> { cashier.reload(); return null; });
        settle(cashier);
        edt(() -> {
            select(cashier, "REC-1");
            button(cashier, "historyOpen").doClick();
            assertNull(find(cashier, JButton.class, "receiptCancel"));
            assertNull(find(cashier, CancelSalePanel.class, null));
            assertFalse(cashier.hasOpenWork());
            return null;
        });

        sales.voidCashSale(UUID.randomUUID(), shop, sale.id(), device, owner.id(), "Test");
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        assertFalse(edt(() -> find(panel, CancelSalePanel.class, null).isVisible()));
    }

    @Test
    void escapeClosesTheQuestionFirstAndAnotherReceiptStartsClean() throws Exception {
        sell("REC-2", new SaleItemRequest(cement.id(), 1_000));
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> {
            button(panel, "receiptCancel").doClick();
            reason(panel).setText("Half a rea");
            assertTrue(panel.hasOpenWork());
            press(find(panel, SaleDetailsPanel.class, null), KeyEvent.VK_ESCAPE);
            assertTrue(panel.showingDetails() && !questionIsOpen(panel), "The first Escape only closes the question");
            assertFalse(panel.hasOpenWork());
            button(panel, "receiptCancel").doClick();
            assertEquals("Half a rea", reason(panel).getText(), "The same receipt keeps it");
            press(find(panel, SaleDetailsPanel.class, null), KeyEvent.VK_ESCAPE);
            press(find(panel, SaleDetailsPanel.class, null), KeyEvent.VK_ESCAPE);
            assertFalse(panel.showingDetails(), "The second one goes back");
            select(panel, "REC-2");
            button(panel, "historyOpen").doClick();
            assertFalse(questionIsOpen(panel));
            button(panel, "receiptCancel").doClick();
            assertEquals("", reason(panel).getText());
            assertEquals("Cancel receipt REC-2?", find(panel, JLabel.class, "receiptCancelTitle").getText());
            return null;
        });
        assertEquals(List.of(), repository.voids);
    }

    @Test
    void readingTheHistoryAgainKeepsAQuestionUnlessTheSaleWasCancelledMeanwhile() throws Exception {
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.ENGLISH);
        edt(() -> { button(panel, "receiptCancel").doClick(); reason(panel).setText("Wrong quan"); panel.reload(); return null; });
        settle(panel);
        assertTrue(edt(() -> questionIsOpen(panel) && "Wrong quan".equals(reason(panel).getText())));

        sales.voidCashSale(UUID.randomUUID(), shop, sale.id(), device, owner.id(), "Other window");
        edt(() -> { panel.reload(); return null; });
        settle(panel);
        edt(() -> {
            assertFalse(questionIsOpen(panel));
            assertTrue(words(panel, "receiptCancelled").contains("“Other window”"));
            return null;
        });
    }

    @Test
    void inTheSmallestWindowTheWholeQuestionFitsAndTheLinesHideOnlyWhenNoneFits() throws Exception {
        edt(() -> { FlatLightLaf.setup(); CatalogStyle.installDefaults(); return null; });      // the real sizes
        SalesHistoryPanel panel = openReceipt("REC-1", Locale.FRENCH);
        edt(() -> {
            panel.setSize(732, 572);                    // what the 960×600 window leaves beside the sidebar
            layoutTree(panel);
            assertTrue(find(panel, JTable.class, "receiptLines").getParent().getParent().isVisible());
            button(panel, "receiptCancel").doClick();
            button(panel, "receiptCancelConfirm").doClick();        // no reason: the tallest question
            layoutTree(panel);
            assertFalse(find(panel, JTable.class, "receiptLines").getParent().getParent().isVisible());
            for (String name : List.of("receiptCancelConfirm", "receiptCancelBack", "receiptCancelReason", "receiptCancelProblem", "receiptCancelEffect")) {
                Component part = find(panel, Component.class, name);
                var where = SwingUtilities.convertRectangle(part.getParent(), part.getBounds(), panel);
                assertTrue(where.width > 0 && where.height >= part.getPreferredSize().height, name + " is squeezed: " + where);
                assertTrue(new java.awt.Rectangle(panel.getSize()).contains(where), name + " is outside: " + where);
            }
            press(find(panel, SaleDetailsPanel.class, null), KeyEvent.VK_ESCAPE);
            layoutTree(panel);
            assertTrue(find(panel, JTable.class, "receiptLines").getParent().getParent().isVisible(), "The lines are back");
            return null;
        });
    }

    @Test
    void aLongReceiptNamesItsFirstThreeLinesAndCountsTheOthers() throws Exception {
        List<SaleItemRequest> five = new ArrayList<>();
        for (String name : List.of("Soap", "Rice", "Oil", "Salt", "Sugar")) {
            Product product = products.create(shop, name, 100, null, null, null, name.equals("Rice") ? "kg" : "piece", Map.of());
            stock.receive(UUID.randomUUID(), shop, product.id(), device, 5_000, "Delivery");
            five.add(new SaleItemRequest(product.id(), name.equals("Rice") ? 1_500 : 1_000));
        }
        sell("REC-5", five.toArray(SaleItemRequest[]::new));
        sell("REC-4", five.subList(0, 4).toArray(SaleItemRequest[]::new));

        for (var expected : Map.of("REC-5", "Soap (1 piece), Rice (1.5 kg), Oil (1 piece) and 2 more lines.",
                "REC-4", "Soap (1 piece), Rice (1.5 kg), Oil (1 piece) and 1 more line.").entrySet()) {
            SalesHistoryPanel panel = openReceipt(expected.getKey(), Locale.ENGLISH);
            edt(() -> {
                button(panel, "receiptCancel").doClick();
                assertTrue(words(panel, "receiptCancelEffect").startsWith("Back into stock: " + expected.getValue()), words(panel, "receiptCancelEffect"));
                return null;
            });
        }
    }

    @Test
    void everyWordIsInFrenchAndInEnglishWithTheSamePlaceholders() throws Exception {
        ResourceBundle french = Messages.load(Locale.FRENCH).bundle();
        ResourceBundle english = Messages.load(Locale.ENGLISH).bundle();
        List<String> keys = english.keySet().stream().filter(key -> key.startsWith("sales.cancel.")).sorted().toList();
        assertEquals(32, keys.size());
        assertEquals(keys, french.keySet().stream().filter(key -> key.startsWith("sales.cancel.")).sorted().toList());
        for (String key : keys) {
            assertFalse(french.getString(key).isBlank() || english.getString(key).isBlank(), key);
            assertFalse(french.getString(key).equals(english.getString(key)), "Not translated: " + key);
            assertEquals(new MessageFormat(english.getString(key)).getFormatsByArgumentIndex().length,
                    new MessageFormat(french.getString(key)).getFormatsByArgumentIndex().length, key);
        }

        SalesHistoryPanel panel = openReceipt("REC-1", Locale.FRENCH);
        edt(() -> {
            assertEquals("Annuler la vente", button(panel, "receiptCancel").getText());
            button(panel, "receiptCancel").doClick();
            assertEquals("Annuler le reçu REC-1 ?", find(panel, JLabel.class, "receiptCancelTitle").getText());
            assertTrue(words(panel, "receiptCancelEffect").startsWith("Retour au stock : Cement (2 sacs). Rendez 56"), words(panel, "receiptCancelEffect"));
            assertEquals("Motif (obligatoire)", reason(panel).getAccessibleContext().getAccessibleName());
            return null;
        });
        cancel(panel, "Erreur de caisse");
        assertEquals("Annulée", edt(() -> find(panel, JLabel.class, "receiptStatus").getText()));
    }

    // ----- Helpers -----

    private Sale sell(String receipt, SaleItemRequest... items) throws Exception {
        return sales.makeCashSale(UUID.randomUUID(), shop, device, receipt, List.of(items)).sale();
    }

    private long cementLeft() throws Exception { return stock.current(shop, cement.id()).quantityMilli(); }

    private SaleState saved() throws Exception { return sales.getSaleState(shop, sale.id()).orElseThrow(); }

    /** The history as the shell gives it to the signed-in owner. */
    private SalesHistoryPanel history(Locale locale) throws Exception {
        ResourceBundle bundle = Messages.load(locale).bundle();
        SalesHistoryPanel panel = edt(() -> {
            SalesHistoryPanel created = new SalesHistoryPanel(sales, shop, bundle, () -> { });
            created.allowCancelling(new SaleCancellation(sales, store, shop, device, owner.id()), created::reload, () -> { }, () -> true);
            created.reload();
            return created;
        });
        settle(panel);
        return panel;
    }

    private SalesHistoryPanel openReceipt(String receipt, Locale locale) throws Exception {
        SalesHistoryPanel panel = history(locale);
        edt(() -> { select(panel, receipt); button(panel, "historyOpen").doClick(); return null; });
        return panel;
    }

    /** Types the reason, confirms, and waits for the answer and the history read that follows it. */
    private static void cancel(SalesHistoryPanel panel, String why) throws Exception {
        edt(() -> { reason(panel).setText(why); button(panel, "receiptCancelConfirm").doClick(); return null; });
        settle(panel);
    }

    private static void settle(SalesHistoryPanel panel) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (edt(panel::isBusy)) {
            assertTrue(System.nanoTime() < deadline, "The page is still busy");
            Thread.sleep(10);
        }
    }

    private static <T> T edt(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        SwingUtilities.invokeAndWait(task);
        try {
            return task.get();
        } catch (java.util.concurrent.ExecutionException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }

    private static boolean questionIsOpen(SalesHistoryPanel panel) {
        for (Component part = reason(panel); part != panel; part = part.getParent()) if (!part.isVisible()) return false;
        return true;
    }

    private static void layoutTree(Component root) {
        for (int pass = 0; pass < 4; pass++) {                      // wrapped text needs its width first
            forgetSizes(root);
            layoutOnce(root);
        }
    }

    /** A real window does this by itself when a text or a part changes. */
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

    private static JTextField reason(Component panel) { return find(panel, JTextField.class, "receiptCancelReason"); }

    private static String words(Component panel, String name) { return find(panel, JTextArea.class, name).getText(); }

    private static JButton button(Component panel, String name) {
        JButton button = find(panel, JButton.class, name);
        assertNotNull(button, name);
        return button;
    }

    private static void select(Component panel, String receipt) {
        JTable table = find(panel, JTable.class, "historyTable");
        for (int row = 0; row < table.getRowCount(); row++) {
            if (receipt.equals(table.getValueAt(row, SalesHistoryPanel.COLUMN_RECEIPT))) {
                table.setRowSelectionInterval(row, row);
                return;
            }
        }
        throw new AssertionError("Not listed: " + receipt);
    }

    private static void press(JComponent component, int key) {
        Object name = component.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(key, 0));
        assertNotNull(name, "No action for key " + key);
        component.getActionMap().get(name).actionPerformed(new ActionEvent(component, ActionEvent.ACTION_PERFORMED, ""));
    }

    private static <T extends Component> T find(Component root, Class<T> type, String name) {
        if (type.isInstance(root) && (name == null || name.equals(root.getName()))) return type.cast(root);
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                T found = find(child, type, name);
                if (found != null) return found;
            }
        }
        return null;
    }
}

package cm.sji.innova.desktop.sales;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductFamilyRepository;
import cm.sji.innova.core.persistence.SqliteProductRepository;
import cm.sji.innova.core.persistence.SqliteSaleRepository;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.persistence.SqliteStockRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductFamilyService;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.core.sale.VoidSaleRequest;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.desktop.UndeletableFile;
import cm.sji.innova.desktop.sales.SaleCancellation.Outcome;
import cm.sji.innova.desktop.sales.SaleCancellation.Recovery;
import cm.sji.innova.desktop.sales.SaleCancellation.Why;
import cm.sji.innova.desktop.shell.Messages;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C2: a cancellation cut short is found at the next opening, on a real temporary database. The shop received 10 bags
 * of cement and sold 2 of them (REC-1), so 8 are left. "Reopening" builds the whole Ventes page again on the same
 * folder. The real kill of a Cella process is in {@code CancelForcedCloseDrillTest}.
 */
class CancelRecoveryTest {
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
        store = new PendingCancellationStore(directory.resolve("requests").resolve("pending-cancellation.properties"));
        cement = products.create(shop, "Cement", 28_000, null, 20_000L, null, "bag", Map.of());
        stock.receive(UUID.randomUUID(), shop, cement.id(), device, 10_000, "Delivery");
        sale = sell("REC-1");
    }

    // ----- Saved first, sent second, forgotten last -----

    @Test
    void theRequestIsOnTheDiskBeforeTheDatabaseIsAskedAndGoneAfterTheAnswer() throws Exception {
        var request = cancellation().request(UUID.randomUUID(), saved(), "Wrong quantity");
        VoidSaleRequest[] onTheDisk = new VoidSaleRequest[1];
        repository.beforeVoiding = () -> onTheDisk[0] = store.load().orElseThrow();

        assertInstanceOf(Outcome.Cancelled.class, cancellation().send(request));

        assertEquals(request.details(), onTheDisk[0], "Operation, sale, reason and person, exactly as sent");
        assertEquals(owner.id(), onTheDisk[0].performedBy());
        assertEquals(List.of(request.details()), repository.voids);
        assertFalse(store.exists());
    }

    @Test
    void ifTheRequestCannotBeSavedNothingIsSent() throws Exception {
        Files.writeString(directory.resolve("requests"), "a file where the folder should be");
        SalesPanel panel = open();
        askToCancel(panel, "REC-1", "Wrong quantity");

        assertEquals("Cella could not prepare the cancellation on the disk. Nothing was sent or changed. Check the free space, then try again.",
                words(panel, "receiptCancelProblem"));
        assertEquals(List.of(), repository.voids);
        assertEquals(8_000, cementLeft());

        Files.delete(directory.resolve("requests"));
        click(panel, "receiptCancelConfirm");
        assertEquals(10_000, cementLeft(), "The next try works");
    }

    // ----- The next opening -----

    @Test
    void aCancellationThatNeverReachedTheDatabaseIsShownNotSentAndTheOwnerCanTryAgain() throws Exception {
        VoidSaleRequest left = cutShort("Wrong quantity — «2» au lieu de 1");
        byte[] before = Files.readAllBytes(store.file());

        SalesPanel panel = open();

        assertEquals("The cancellation of receipt REC-1 is not finished. Open the receipt to try again, or to keep the sale.",
                words(panel, "salesCancellationText"), "At the top of the till");
        assertEquals(List.of(), repository.voids, "Opening sends nothing");
        assertArrayEquals(before, Files.readAllBytes(store.file()), "The request is kept exactly");
        assertEquals(8_000, cementLeft());

        click(panel, "salesCancellationButton");
        edt(() -> {
            assertEquals("Receipt REC-1", find(panel, JLabel.class, "receiptTitle").getText());
            assertEquals("Paid", find(panel, JLabel.class, "receiptStatus").getText());
            assertEquals("This cancellation is not finished, and the sale is not cancelled. Try again, or keep the sale.", now(panel, "receiptCancelProblem"));
            JTextField reason = find(panel, JTextField.class, "receiptCancelReason");
            assertEquals("Wrong quantity — «2» au lieu de 1", reason.getText());
            assertFalse(reason.isEnabled(), "The request cannot be changed");
            assertEquals("Try again", button(panel, "receiptCancelConfirm").getText());
            assertEquals("Keep the sale", button(panel, "receiptCancelBack").getText());
            assertFalse(panel.hasOpenWork(), "It is on the disk: someone else may sign in");
            return null;
        });
        assertEquals(List.of(), repository.voids, "Looking at it sends nothing either");

        click(panel, "receiptCancelConfirm");

        assertEquals(List.of(left), repository.voids, "Exactly the request that was cut short");
        assertEquals(10_000, cementLeft());
        assertEquals(left.operationId(), saved().voidEvent().orElseThrow().id());
        assertFalse(store.exists());
        assertEquals("Sale cancelled. The items are back in stock. Give 56,000 FCFA back to the customer.", words(panel, "receiptCancelAnswer"));
        assertNoNotice(panel);
        assertNoNotice(open());
    }

    @Test
    void aCancellationTheDatabaseHadSavedIsRecognisedAndNotSentAgain() throws Exception {
        VoidSaleRequest left = cutShort("Wrong quantity");
        sales.voidCashSale(left.operationId(), shop, sale.id(), device, owner.id(), left.reason());
        repository.voids.clear();

        SalesPanel panel = open();

        String told = "The cancellation of receipt REC-1 is saved. The items are back in stock. Give 56,000 FCFA back to the customer, if you have not done it yet.";
        assertEquals(told, words(panel, "salesCancellationText"));
        assertFalse(store.exists(), "The answer is certain, so nothing waits any more");
        assertEquals(List.of(), repository.voids);
        assertEquals(10_000, cementLeft(), "Back once");

        edt(() -> { panel.reload(); return null; });
        settle(panel);
        assertEquals(told, words(panel, "salesCancellationText"), "It stays until the owner reads it");
        click(panel, "salesCancellationButton");
        assertEquals("Cancelled", edt(() -> find(panel, JLabel.class, "receiptStatus").getText()));
        assertNoNotice(panel);
    }

    @Test
    void ifAnotherWindowCancelledItMeanwhileTheOwnerIsToldAndTheStockComesBackOnce() throws Exception {
        cutShort("Wrong quantity");
        sales.voidCashSale(UUID.randomUUID(), shop, sale.id(), device, owner.id(), "Other window");

        SalesPanel panel = open();

        assertEquals("Receipt REC-1 had already been cancelled in another window. The stock did not change again.", words(panel, "salesCancellationText"));
        assertFalse(store.exists());
        assertEquals(10_000, cementLeft());
        assertEquals("Other window", saved().voidEvent().orElseThrow().reason());
    }

    @Test
    void theOwnerCanKeepTheSaleAndNothingIsSent() throws Exception {
        cutShort("Changed my mind");
        SalesPanel panel = open();
        click(panel, "salesCancellationButton");

        click(panel, "receiptCancelBack");

        edt(() -> {
            assertEquals("The sale is not cancelled. Nothing was changed.", now(panel, "receiptCancelAnswer"));
            assertEquals("Paid", find(panel, JLabel.class, "receiptStatus").getText());
            assertTrue(button(panel, "receiptCancel").getParent().isVisible(), "It can be asked again later");
            button(panel, "receiptCancel").doClick();
            assertEquals("", find(panel, JTextField.class, "receiptCancelReason").getText());
            assertEquals("Back to the receipt", button(panel, "receiptCancelBack").getText());
            assertEquals("Yes, cancel this sale", button(panel, "receiptCancelConfirm").getText());
            return null;
        });
        assertFalse(store.exists());
        assertEquals(List.of(), repository.voids);
        assertFalse(saved().voided());
        assertNoNotice(panel);
    }

    @Test
    void theNoticeAlsoWaitsInTheHistoryEvenWhenTheFiltersHideTheSale() throws Exception {
        cutShort("Wrong quantity");
        sell("OTHER-2");
        SalesPanel panel = open();
        click(panel, "salesHistory");
        edt(() -> { find(panel, JTextField.class, "historySearch").setText("other"); return null; });
        assertTrue(words(panel, "historyCancellationText").contains("REC-1"));

        click(panel, "historyCancellationButton");
        assertEquals("Receipt REC-1", edt(() -> find(panel, JLabel.class, "receiptTitle").getText()));
        click(panel, "receiptBack");        // nothing is lost by leaving
        edt(() -> {
            JTable table = find(panel, JTable.class, "historyTable");
            assertEquals("OTHER-2", table.getValueAt(0, SalesHistoryPanel.COLUMN_RECEIPT));
            table.setRowSelectionInterval(0, 0);
            button(panel, "historyOpen").doClick();
            assertTrue(button(panel, "receiptCancel").getParent().isVisible(), "Another receipt is a new question");
            return null;
        });
    }

    // ----- One at a time, and only by the person who asked -----

    @Test
    void anotherSaleCannotBeCancelledWhileOneIsWaiting() throws Exception {
        VoidSaleRequest left = cutShort("Wrong quantity");
        sell("REC-2");
        SalesPanel panel = open();

        askToCancel(panel, "REC-2", "Other reason");

        assertEquals("Another cancellation is not finished. Finish it first: it is shown at the top of Sales. Nothing was changed.", words(panel, "receiptCancelProblem"));
        assertEquals(List.of(), repository.voids);
        assertEquals(left, store.load().orElseThrow(), "The first one is untouched");
        assertTrue(words(panel, "historyCancellationText").contains("REC-1"));
    }

    @Test
    void someoneElsesRequestIsNeverSentButCanBeDroppedAfterCheckingTheDatabase() throws Exception {
        VoidSaleRequest theirs = new VoidSaleRequest(UUID.randomUUID(), shop, sale.id(), device, UUID.randomUUID(), "By the owner before");
        store.save(theirs);
        SalesPanel panel = open();
        click(panel, "salesCancellationButton");
        edt(() -> {
            assertEquals("Someone else asked for this cancellation, and only they can send it again. The sale is not cancelled.", now(panel, "receiptCancelProblem"));
            assertFalse(button(panel, "receiptCancelConfirm").isVisible());
            button(panel, "receiptCancelConfirm").doClick();
            return null;
        });
        settle(panel);
        var refused = assertInstanceOf(Outcome.NotCancelled.class, cancellation().send(new SaleCancellation.Request(theirs, saved())));
        assertEquals(Why.OWNER_ONLY, refused.why());
        assertEquals(List.of(), repository.voids);
        assertEquals(theirs, store.load().orElseThrow());

        click(panel, "receiptCancelBack");
        assertFalse(store.exists());
        assertFalse(saved().voided());
    }

    @Test
    void aCashierIsShownNothingAndTheRequestWaitsUntouched() throws Exception {
        cutShort("Wrong quantity");
        byte[] before = Files.readAllBytes(store.file());

        SalesPanel panel = edt(() -> page());       // the shell does not call allowCancelling for a cashier
        edt(() -> { panel.reload(); return null; });
        settle(panel);

        assertNoNotice(panel);
        assertArrayEquals(before, Files.readAllBytes(store.file()));
        assertEquals(List.of(), repository.voids);
    }

    // ----- When something else fails too -----

    @Test
    void anAnswerThatNeverCameStaysOnTheDiskAndTheNextOpeningTellsWhatHappened() throws Exception {
        repository.failAfterVoiding = true;
        repository.failReadingState = true;
        SalesPanel panel = open();
        askToCancel(panel, "REC-1", "Wrong quantity");
        assertTrue(words(panel, "receiptCancelProblem").startsWith("The cancellation could not be confirmed."));
        VoidSaleRequest kept = store.load().orElseThrow();
        assertEquals(List.of(kept), repository.voids, "The request without an answer is still on the disk");
        click(panel, "receiptBack");
        assertTrue(words(panel, "historyCancellationText").contains("REC-1"), "And the list says so");

        repository.failReadingState = false;
        SalesPanel reopened = open();

        assertTrue(words(reopened, "salesCancellationText").startsWith("The cancellation of receipt REC-1 is saved."));
        assertFalse(store.exists());
        assertEquals(1, repository.voids.size());
        assertEquals(10_000, cementLeft());
    }

    @Test
    void withTheDatabaseUnreadableTheRequestStaysAndTheNextLookSettlesIt() throws Exception {
        cutShort("Wrong quantity");
        repository.failReadingState = true;
        SalesPanel panel = open();
        assertEquals("A cancellation is waiting for an answer, but Cella could not check it. Refresh the page.", words(panel, "salesCancellationText"));
        assertFalse(edt(() -> button(panel, "salesCancellationButton").getParent().isVisible()));
        assertTrue(store.exists());

        repository.failReadingState = false;
        click(panel, "salesRefresh");
        assertTrue(words(panel, "salesCancellationText").contains("REC-1"));

        repository.failReadingState = true;
        click(panel, "salesCancellationButton");
        click(panel, "receiptCancelBack");
        assertTrue(store.exists(), "Without the database's answer the request is not dropped");
        assertTrue(words(panel, "receiptCancelProblem").startsWith("The cancellation could not be confirmed."));
    }

    @Test
    void aRetryThatIsCertainlyNotSavedAsksAgainWithTheSameOperation() throws Exception {
        VoidSaleRequest left = cutShort("Wrong quantity");
        SalesPanel panel = open();
        click(panel, "salesCancellationButton");
        repository.failBeforeVoiding = true;

        click(panel, "receiptCancelConfirm");
        assertEquals("The cancellation was not saved. Nothing was changed. Try again.", words(panel, "receiptCancelProblem"));
        assertFalse(store.exists(), "Its answer is certain");
        assertNoNotice(panel);
        click(panel, "receiptCancelConfirm");

        assertEquals(List.of(left, left), repository.voids);
        assertEquals(10_000, cementLeft());
    }

    @Test
    void whileAnotherWindowIsCancellingNothingIsSentAndTheRequestStays() throws Exception {
        cutShort("Wrong quantity");
        SalesPanel panel = open();
        click(panel, "salesCancellationButton");
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (var other = Executors.newSingleThreadExecutor()) {
            other.submit(() -> {
                try (var lease = store.acquire()) { held.countDown(); return release.await(20, TimeUnit.SECONDS); }
            });
            assertTrue(held.await(10, TimeUnit.SECONDS));
            click(panel, "receiptCancelConfirm");
            assertEquals("Another window or a backup is using this shop. Nothing was sent. Try again in a moment.", words(panel, "receiptCancelProblem"));
            assertEquals("Try again", edt(() -> button(panel, "receiptCancelConfirm").getText()), "It is still the waiting request");
            assertInstanceOf(Recovery.Busy.class, cancellation().recover());
            release.countDown();
        }
        assertEquals(List.of(), repository.voids);

        click(panel, "receiptCancelConfirm");
        assertEquals(10_000, cementLeft());
    }

    @Test
    void aFileThatCouldNotBeRemovedIsCleanedUpAtTheNextOpeningAndCountsOnce() throws Exception {
        UndeletableFile.assumeSupported(directory);
        UndeletableFile[] protection = new UndeletableFile[1];
        repository.beforeVoiding = () -> protection[0] = new UndeletableFile(store.file());
        try {
            assertInstanceOf(Outcome.Cancelled.class, cancellation().send(cancellation().request(UUID.randomUUID(), saved(), "Wrong quantity")),
                    "The database has it, so the owner sees it as done");
            assertTrue(store.exists());
        } finally {
            if (protection[0] != null) protection[0].close();
        }

        assertTrue(assertInstanceOf(Recovery.Finished.class, cancellation().recover()).byThisRequest());
        assertInstanceOf(Recovery.Nothing.class, cancellation().recover());
        assertEquals(1, repository.voids.size());
        assertEquals(10_000, cementLeft());
    }

    // ----- A file that cannot be used -----

    @Test
    void aDamagedFileIsShownAndSetAsideThenCancellingWorksAgain() throws Exception {
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.file(), "not our file");
        SalesPanel panel = open();
        assertEquals("The file of an unfinished cancellation cannot be used and was left untouched: pending-cancellation.properties. "
                + "Check the sale in the history, then set the file aside.", words(panel, "salesCancellationText"));

        click(panel, "salesCancellationButton");

        assertTrue(words(panel, "salesCancellationText").matches("The file was kept as pending-cancellation-damaged-[0-9a-f-]+\\.properties\\."), words(panel, "salesCancellationText"));
        assertFalse(store.exists());
        askToCancel(panel, "REC-1", "Wrong quantity");
        assertEquals(10_000, cementLeft());
    }

    @Test
    void aRequestForAnotherShopOrAnUnknownSaleIsNotUsedAndAGoodOneIsNeverSetAside() throws Exception {
        for (VoidSaleRequest foreign : List.of(
                new VoidSaleRequest(UUID.randomUUID(), UUID.randomUUID(), sale.id(), device, owner.id(), "Other shop"),
                new VoidSaleRequest(UUID.randomUUID(), shop, UUID.randomUUID(), device, owner.id(), "Unknown sale"))) {
            store.save(foreign);
            assertInstanceOf(Recovery.Damaged.class, cancellation().recover(), foreign.reason());
            assertTrue(cancellation().setAside().getFileName().toString().startsWith("pending-cancellation-set-aside-"));
        }

        cutShort("Good");
        assertThrows(PendingCancellationStore.ConflictException.class, () -> cancellation().setAside());
        assertTrue(store.exists());
    }

    // ----- Helpers -----

    private Sale sell(String receipt) throws Exception {
        return sales.makeCashSale(UUID.randomUUID(), shop, device, receipt, List.of(new SaleItemRequest(cement.id(), 2_000))).sale();
    }

    /** What a power cut leaves when it comes after the request was written and before the database had it. */
    private VoidSaleRequest cutShort(String reason) throws Exception {
        VoidSaleRequest request = new VoidSaleRequest(UUID.randomUUID(), shop, sale.id(), device, owner.id(), reason);
        store.save(request);
        return request;
    }

    private SaleCancellation cancellation() { return new SaleCancellation(sales, store, shop, device, owner.id()); }

    private long cementLeft() throws Exception { return stock.current(shop, cement.id()).quantityMilli(); }

    private SaleState saved() throws Exception { return sales.getSaleState(shop, sale.id()).orElseThrow(); }

    private SalesPanel page() {
        return new SalesPanel(sales, products, new ProductFamilyService(new SqliteProductFamilyRepository(database), products), stock,
                shop, device, new PendingCheckoutStore(directory.resolve("pending-checkout.txt")), Messages.load(Locale.ENGLISH).bundle());
    }

    /** Ventes as the shell opens it for the signed-in owner. */
    private SalesPanel open() throws Exception {
        SalesPanel panel = edt(() -> {
            SalesPanel created = page();
            created.allowCancelling(owner.id(), store);
            created.reload();
            return created;
        });
        settle(panel);
        return panel;
    }

    /** From the till: opens this receipt, asks, writes the reason and confirms. */
    private static void askToCancel(SalesPanel panel, String receipt, String reason) throws Exception {
        click(panel, "salesHistory");
        edt(() -> {
            JTable table = find(panel, JTable.class, "historyTable");
            for (int row = 0; row < table.getRowCount(); row++) {
                if (receipt.equals(table.getValueAt(row, SalesHistoryPanel.COLUMN_RECEIPT))) table.setRowSelectionInterval(row, row);
            }
            button(panel, "historyOpen").doClick();
            assertEquals("Receipt " + receipt, find(panel, JLabel.class, "receiptTitle").getText());
            button(panel, "receiptCancel").doClick();
            find(panel, JTextField.class, "receiptCancelReason").setText(reason);
            return null;
        });
        click(panel, "receiptCancelConfirm");
    }

    private static void assertNoNotice(SalesPanel panel) throws Exception {
        edt(() -> {
            for (String bar : List.of("salesCancellation", "historyCancellation")) {
                assertEquals("", now(panel, bar + "Text"));
                assertFalse(find(panel, JTextArea.class, bar + "Text").getParent().getParent().isVisible());
            }
            return null;
        });
    }

    private static void click(SalesPanel panel, String name) throws Exception {
        edt(() -> { assertTrue(button(panel, name).isEnabled(), name); button(panel, name).doClick(); return null; });
        settle(panel);
    }

    private static void settle(SalesPanel panel) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (edt(panel::isBusy)) {
            assertTrue(System.nanoTime() < deadline, "The page is still busy");
            Thread.sleep(10);
        }
    }

    private static String words(SalesPanel panel, String name) throws Exception { return edt(() -> now(panel, name)); }

    private static String now(Component panel, String name) { return find(panel, JTextArea.class, name).getText(); }

    private static JButton button(Component panel, String name) {
        JButton button = find(panel, JButton.class, name);
        assertNotNull(button, name);
        return button;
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
}

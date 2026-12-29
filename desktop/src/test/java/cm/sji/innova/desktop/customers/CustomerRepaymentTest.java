package cm.sji.innova.desktop.customers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.customer.CustomerHistoryEntry;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.persistence.SqliteCustomerRepository;
import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.sale.Payment;
import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.desktop.BackgroundWork;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.LocalAppData;
import cm.sji.innova.desktop.shell.Messages;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomerRepaymentTest {
    @TempDir Path directory;
    private LocalAppData location;
    private AppContext shop;
    private StaffMember owner;
    private StaffMember cashier;
    private Product product;
    private Customer awa;
    private Customer musa;
    private Messages english;

    @BeforeEach void openShop() throws Exception {
        location = new LocalAppData(directory.resolve("shop"));
        shop = AppContextLoader.load(location);
        owner = new StaffMember(UUID.randomUUID(), shop.shopId(), "Owner", StaffMember.Role.OWNER, true, Instant.now());
        cashier = new StaffMember(UUID.randomUUID(), shop.shopId(), "Cashier", StaffMember.Role.CASHIER, true, Instant.now());
        product = shop.products().create(shop.shopId(), "Rice", 500);
        shop.stock().receive(UUID.randomUUID(), shop.shopId(), product.id(), shop.deviceId(), 100_000, "Opening");
        awa = shop.customers().create(shop.shopId(), "Awa", "690000001");
        musa = shop.customers().create(shop.shopId(), "Musa", "690000002");
        creditSale(awa, "AWA-1", 4);   // 2,000 FCFA debt
        creditSale(musa, "MUSA-1", 2); // 1,000 FCFA debt
        english = Messages.load(Locale.ENGLISH);
    }

    @AfterEach void finishBackgroundWork() throws Exception { BackgroundWork.finish(); }

    @Test void cashRepaymentValidatesConfirmsRecordsAndKeepsFeedbackVisible() throws Exception {
        FilePendingRepaymentStore store = pendingStore();
        CustomersPanel panel = createPanel(owner, store, english);
        openCustomer(panel, "Awa");
        CustomerRepaymentPanel repayment = panel.repaymentPanel();

        // Cash hides both the reference field and its label.
        edt(() -> {
            assertFalse(repayment.referenceField().isVisible());
            assertFalse(repayment.referenceLabel().isVisible());
        });

        // Invalid whole-FCFA amounts are rejected before calling core.
        for (String invalid : List.of("", "   ", "0", "-100", "100.5", "100,5", "abc")) {
            edt(() -> {
                repayment.amountField().setText(invalid);
                repayment.reviewButton().doClick();
                assertEquals(english.get("customers.repayment.error.amount"), repayment.statusLabel().getText());
            });
        }

        // Over-debt amount is rejected and feedback remains visible after refresh.
        edt(() -> {
            repayment.amountField().setText("2500");
            repayment.reviewButton().doClick();
        });
        await(repayment.operationCompletion());
        await(panel.detailLoadCompletion());
        edt(() -> assertEquals(english.get("customers.repayment.error.overDebt"), repayment.statusLabel().getText()));

        // Valid cash amount shows exact debt before, amount, and projected debt after.
        edt(() -> {
            repayment.amountField().setText("750");
            repayment.reviewButton().doClick();
        });
        await(repayment.operationCompletion());
        edt(() -> {
            assertTrue(repayment.confirmationPanel().isVisible());
            assertEquals("2,000 FCFA", repayment.beforeValue().getText());
            assertEquals("750 FCFA", repayment.amountValue().getText());
            assertEquals("1,250 FCFA", repayment.afterValue().getText());
            assertEquals("Cash", repayment.methodValue().getText());
            repayment.confirmButton().doClick();
        });
        await(repayment.operationCompletion());
        await(panel.detailLoadCompletion());

        assertEquals(1_250, shop.customers().balance(shop.shopId(), awa.id()));
        assertFalse(Files.exists(store.file()), "Pending file is cleared after confirmation");
        edt(() -> {
            assertEquals("1,250 FCFA", panel.customerBalanceLabel().getText());
            assertEquals(english.get("customers.repayment.success"), repayment.statusLabel().getText());
            assertFalse(repayment.confirmationPanel().isVisible());
        });
    }

    @Test void mobileMoneyRequiresReferenceAndSavesIt() throws Exception {
        FilePendingRepaymentStore store = pendingStore();
        CustomersPanel panel = createPanel(cashier, store, english);
        openCustomer(panel, "Awa");
        CustomerRepaymentPanel repayment = panel.repaymentPanel();

        edt(() -> {
            repayment.methodChoice().setSelectedItem(PaymentMethod.MOMO);
            assertTrue(repayment.referenceField().isVisible());
            assertTrue(repayment.referenceLabel().isVisible());
            repayment.amountField().setText("500");
            repayment.referenceField().setText("   ");
            repayment.reviewButton().doClick();
            assertEquals(english.get("customers.repayment.error.reference"), repayment.statusLabel().getText());
            repayment.referenceField().setText("  MM-9988  ");
            repayment.reviewButton().doClick();
        });
        await(repayment.operationCompletion());
        edt(() -> {
            assertEquals("Mobile Money — MM-9988", repayment.methodValue().getText());
            repayment.confirmButton().doClick();
        });
        await(repayment.operationCompletion());
        await(panel.detailLoadCompletion());

        assertEquals(1_500, shop.customers().balance(shop.shopId(), awa.id()));
        var entry = shop.customers().history(shop.shopId(), awa.id()).stream()
                .filter(e -> e.kind() == CustomerHistoryEntry.Kind.REPAYMENT)
                .findFirst().orElseThrow();
        assertEquals(PaymentMethod.MOMO, entry.method());
        assertEquals("MM-9988", entry.reference());
        assertFalse(Files.exists(store.file()));
    }

    @Test void cleanupFailureKeepsSameOperationIdAndRetryIsIdempotent() throws Exception {
        FilePendingRepaymentStore delegate = pendingStore();
        AtomicBoolean failClear = new AtomicBoolean(true);
        PendingRepaymentStore flaky = new PendingRepaymentStore() {
            @Override public Optional<PendingRepayment> load() throws IOException { return delegate.load(); }
            @Override public void save(PendingRepayment repayment) throws IOException { delegate.save(repayment); }
            @Override public void clear(UUID expectedOperationId) throws IOException {
                if (failClear.getAndSet(false)) throw new IOException("Disk busy while clearing");
                delegate.clear(expectedOperationId);
            }
            @Override public Path file() { return delegate.file(); }
        };

        CustomersPanel panel = createPanel(owner, flaky, english);
        openCustomer(panel, "Awa");
        CustomerRepaymentPanel repayment = panel.repaymentPanel();

        edt(() -> {
            repayment.amountField().setText("600");
            repayment.reviewButton().doClick();
        });
        await(repayment.operationCompletion());
        edt(() -> repayment.confirmButton().doClick());
        await(repayment.operationCompletion());
        await(panel.detailLoadCompletion());

        PendingRepayment saved = delegate.load().orElseThrow();
        assertEquals(1_400, shop.customers().balance(shop.shopId(), awa.id()));
        edt(() -> {
            assertEquals(english.get("customers.repayment.cleanupPending"), repayment.statusLabel().getText());
            assertTrue(repayment.retryButton().isVisible());
            assertTrue(repayment.retryButton().isEnabled());
            repayment.retryButton().doClick();
        });
        await(repayment.operationCompletion());
        await(panel.detailLoadCompletion());

        assertFalse(Files.exists(delegate.file()));
        assertEquals(1_400, shop.customers().balance(shop.shopId(), awa.id()), "Retry must not count repayment twice");
        long repayments = shop.customers().history(shop.shopId(), awa.id()).stream()
                .filter(e -> e.kind() == CustomerHistoryEntry.Kind.REPAYMENT).count();
        assertEquals(1, repayments);
        var recorded = shop.customers().history(shop.shopId(), awa.id()).stream()
                .filter(e -> e.kind() == CustomerHistoryEntry.Kind.REPAYMENT).findFirst().orElseThrow();
        assertEquals(saved.operationId(), recorded.id());
        edt(() -> assertEquals(english.get("customers.repayment.replayed"), repayment.statusLabel().getText()));
    }

    @Test void restartRecoveryResumesPendingRepaymentFromListAndEnforcesStaffPermissions() throws Exception {
        FilePendingRepaymentStore store = pendingStore();
        PendingRepayment saved = new PendingRepayment(UUID.randomUUID(), shop.shopId(), awa.id(), 400,
                PaymentMethod.MOMO, "MM-RESTART", shop.deviceId(), cashier.id(), 2_000);
        store.save(saved);

        // Owner cannot retry a repayment saved by a cashier; core StaffPermissions also refuses mismatched actor.
        CustomersPanel ownerPanel = createPanel(owner, store, english);
        await(ownerPanel.initialLoadCompletion());
        await(ownerPanel.repaymentPanel().recoveryCompletion());
        edt(() -> {
            assertTrue(ownerPanel.resumePendingRepaymentButton().isVisible());
            assertEquals(english.get("customers.repayment.pendingInList"), listFeedbackText(ownerPanel));
            ownerPanel.resumePendingRepaymentButton().doClick();
        });
        await(ownerPanel.detailLoadCompletion());
        edt(() -> {
            assertEquals("Awa", ownerPanel.customerNameLabel().getText());
            assertTrue(ownerPanel.repaymentPanel().retryButton().isVisible());
            assertFalse(ownerPanel.repaymentPanel().retryButton().isEnabled());
            assertEquals(english.get("customers.repayment.pendingOtherStaff"),
                    ownerPanel.repaymentPanel().statusLabel().getText());
        });

        CustomerService cashierService = new CustomerService(
                StaffPermissions.customers(new SqliteCustomerRepository(new SqliteDatabase(location.databaseFile())), cashier));
        assertThrows(IllegalArgumentException.class, () -> cashierService.recordRepayment(UUID.randomUUID(),
                shop.shopId(), awa.id(), 100, PaymentMethod.CASH, null, shop.deviceId(), owner.id()));

        // Cashier signs in and completes the exact pending operation.
        CustomersPanel cashierPanel = createPanel(cashier, store, english);
        await(cashierPanel.initialLoadCompletion());
        await(cashierPanel.repaymentPanel().recoveryCompletion());
        edt(() -> cashierPanel.resumePendingRepaymentButton().doClick());
        await(cashierPanel.detailLoadCompletion());
        edt(() -> {
            assertTrue(cashierPanel.repaymentPanel().retryButton().isEnabled());
            cashierPanel.repaymentPanel().retryButton().doClick();
        });
        await(cashierPanel.repaymentPanel().operationCompletion());
        await(cashierPanel.detailLoadCompletion());

        assertFalse(Files.exists(store.file()));
        assertEquals(1_600, shop.customers().balance(shop.shopId(), awa.id()));
        var recorded = shop.customers().history(shop.shopId(), awa.id()).stream()
                .filter(e -> e.kind() == CustomerHistoryEntry.Kind.REPAYMENT).findFirst().orElseThrow();
        assertEquals(saved.operationId(), recorded.id());
        assertEquals("MM-RESTART", recorded.reference());
    }

    @Test void overpaymentOnRetryClearsPendingFileAndShowsError() throws Exception {
        FilePendingRepaymentStore store = pendingStore();
        var sale = creditSale(musa, "MUSA-EXTRA", 1); // +500 => 1,500 total
        PendingRepayment saved = new PendingRepayment(UUID.randomUUID(), shop.shopId(), musa.id(), 1_400,
                PaymentMethod.CASH, null, shop.deviceId(), owner.id(), 1_500);
        store.save(saved);
        // Void the extra credit sale so current debt drops to 1,000 (< 1,400).
        shop.sales().voidSale(UUID.randomUUID(), shop.shopId(), sale.id(), shop.deviceId(), owner.id(), "Returned");

        CustomersPanel panel = createPanel(owner, store, english);
        await(panel.initialLoadCompletion());
        await(panel.repaymentPanel().recoveryCompletion());
        edt(() -> panel.resumePendingRepaymentButton().doClick());
        await(panel.detailLoadCompletion());
        edt(() -> panel.repaymentPanel().retryButton().doClick());
        await(panel.repaymentPanel().operationCompletion());
        await(panel.detailLoadCompletion());

        assertFalse(Files.exists(store.file()));
        assertEquals(1_000, shop.customers().balance(shop.shopId(), musa.id()));
        edt(() -> assertEquals(english.get("customers.repayment.error.overDebt"),
                panel.repaymentPanel().statusLabel().getText()));
    }

    @Test void reviewAndPendingStateDoNotLeakOntoAnotherCustomer() throws Exception {
        FilePendingRepaymentStore store = pendingStore();
        CustomersPanel panel = createPanel(owner, store, english);
        openCustomer(panel, "Awa");
        CustomerRepaymentPanel repayment = panel.repaymentPanel();

        // Unconfirmed review on Awa is cleared when going back and opening Musa.
        edt(() -> {
            repayment.amountField().setText("300");
            repayment.reviewButton().doClick();
        });
        await(repayment.operationCompletion());
        edt(() -> {
            assertTrue(repayment.confirmationPanel().isVisible());
            panel.backToListButton().doClick();
        });
        await(panel.loadCompletion());
        openCustomerWithoutReload(panel, "Musa");
        edt(() -> {
            assertFalse(repayment.confirmationPanel().isVisible());
            assertFalse(repayment.confirmButton().isVisible());
        });

        // A saved pending repayment for Awa hides Awa's figures when viewing Musa.
        store.save(new PendingRepayment(UUID.randomUUID(), shop.shopId(), awa.id(), 500,
                PaymentMethod.CASH, null, shop.deviceId(), owner.id(), 2_000));
        CustomersPanel restarted = createPanel(owner, store, english);
        openCustomer(restarted, "Musa");
        edt(() -> {
            assertFalse(restarted.repaymentPanel().confirmationPanel().isVisible());
            assertFalse(restarted.repaymentPanel().retryButton().isVisible());
            assertEquals(english.get("customers.repayment.otherPending"),
                    restarted.repaymentPanel().statusLabel().getText());
        });
    }

    @Test void aDebtCheckThatEndsAfterAnotherCustomerIsOpenedIsDropped() throws Exception {
        CustomersPanel panel = createPanel(owner, pendingStore(), english);
        openCustomer(panel, "Awa");
        CustomerRepaymentPanel repayment = panel.repaymentPanel();
        edt(() -> {
            repayment.amountField().setText("500");
            repayment.reviewButton().doClick();
            repayment.showCustomer(musa, 1_000);
        });
        await(repayment.operationCompletion());
        edt(() -> {
            assertFalse(repayment.confirmationPanel().isVisible());
            assertFalse(repayment.confirmButton().isVisible());
            assertTrue(repayment.reviewButton().isEnabled());
        });
    }

    @Test void damagedPendingFileIsPreservedAndReportedInListAndDetail() throws Exception {
        FilePendingRepaymentStore store = pendingStore();
        byte[] bytes = "format=1\noperationId=broken\n".getBytes(StandardCharsets.UTF_8);
        Files.write(store.file(), bytes);

        CustomersPanel panel = createPanel(owner, store, english);
        await(panel.initialLoadCompletion());
        try { await(panel.repaymentPanel().recoveryCompletion()); } catch (Exception expected) { }
        edt(() -> {
            assertEquals(english.get("customers.repayment.recoveryError"), listFeedbackText(panel));
            assertFalse(panel.resumePendingRepaymentButton().isVisible());
        });
        openCustomerWithoutReload(panel, "Awa");
        edt(() -> {
            assertEquals(english.get("customers.repayment.recoveryError"),
                    panel.repaymentPanel().statusLabel().getText());
            assertTrue(panel.repaymentPanel().retryLoadButton().isVisible());
            assertFalse(panel.repaymentPanel().reviewButton().isEnabled());
        });
        assertEquals(new String(bytes, StandardCharsets.UTF_8), Files.readString(store.file()));
    }

    private FilePendingRepaymentStore pendingStore() {
        return new FilePendingRepaymentStore(location.directory().resolve("pending-repayment.properties"));
    }

    private CustomersPanel createPanel(StaffMember user, PendingRepaymentStore store, Messages messages) throws Exception {
        CustomerService service = new CustomerService(
                StaffPermissions.customers(new SqliteCustomerRepository(new SqliteDatabase(location.databaseFile())), user));
        AtomicReference<CustomersPanel> result = new AtomicReference<>();
        edt(() -> result.set(new CustomersPanel(service, shop.shopId(), user.isOwner(), shop.deviceId(),
                user.id(), store, messages)));
        return result.get();
    }

    private void openCustomer(CustomersPanel panel, String name) throws Exception {
        await(panel.initialLoadCompletion());
        await(panel.repaymentPanel().recoveryCompletion());
        openCustomerWithoutReload(panel, name);
    }

    private void openCustomerWithoutReload(CustomersPanel panel, String name) throws Exception {
        edt(() -> {
            panel.searchField().setText(name);
            panel.customerTable().setRowSelectionInterval(0, 0);
            panel.customerTable().getActionMap().get("openCustomer").actionPerformed(null);
        });
        await(panel.detailLoadCompletion());
    }

    private static String listFeedbackText(CustomersPanel panel) {
        return panel.listStatusLabel().getText();
    }

    private cm.sji.innova.core.sale.Sale creditSale(Customer customer, String receipt, long pieces) throws Exception {
        return shop.sales().makeSale(UUID.randomUUID(), shop.shopId(), shop.deviceId(), receipt,
                List.of(new SaleItemRequest(product.id(), pieces * 1_000)), new Payment.Credit(customer.id())).sale();
    }

    private static void await(CompletionStage<Void> completion) throws Exception {
        completion.toCompletableFuture().get(30, TimeUnit.SECONDS);
    }

    private static void edt(Runnable action) throws Exception { SwingUtilities.invokeAndWait(action); }
}

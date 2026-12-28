package cm.sji.innova.desktop.customers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.sale.Payment;
import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.desktop.BackgroundWork;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.LocalAppData;
import cm.sji.innova.desktop.shell.Messages;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomersPanelTest {
    @TempDir Path directory;
    private AppContext shop;
    private Product product;

    @BeforeEach void openShop() throws Exception {
        shop = AppContextLoader.load(new LocalAppData(directory.resolve("shop")));
        product = shop.products().create(shop.shopId(), "Rice", 500);
        shop.stock().receive(UUID.randomUUID(), shop.shopId(), product.id(), shop.deviceId(), 100_000, "Opening delivery");
    }

    @AfterEach void finishBackgroundWork() throws Exception { BackgroundWork.finish(); }

    @Test void customerListSearchRankingAndHistoryUsePersistedCreditData() throws Exception {
        Customer awa = shop.customers().create(shop.shopId(), "Awa", "690000001");
        Customer musa = shop.customers().create(shop.shopId(), "Musa", "690000002");
        Customer zara = shop.customers().create(shop.shopId(), "Zara", "690000003");
        creditSale(awa, "AWA-CREDIT", 2);
        shop.customers().recordRepayment(UUID.randomUUID(), shop.shopId(), awa.id(), 200,
                PaymentMethod.CASH, null, shop.deviceId(), UUID.randomUUID());
        creditSale(musa, "MUSA-CREDIT", 1);
        shop.customers().recordRepayment(UUID.randomUUID(), shop.shopId(), musa.id(), 100,
                PaymentMethod.MOMO, "MOMO-690000002", shop.deviceId(), UUID.randomUUID());
        var cancelled = creditSale(zara, "ZARA-CREDIT", 1);
        shop.sales().voidSale(UUID.randomUUID(), shop.shopId(), cancelled.id(), shop.deviceId(),
                UUID.randomUUID(), "Wrong customer");

        CustomersPanel panel = createPanel(true);
        await(panel.initialLoadCompletion());
        edt(() -> {
            assertEquals(3, panel.customerTable().getRowCount());
            assertEquals("Awa", panel.customerTable().getValueAt(0, 0));
            assertEquals("800 FCFA", panel.customerTable().getValueAt(0, 2));
            assertEquals("Musa", panel.customerTable().getValueAt(1, 0));
            assertEquals("Zara", panel.customerTable().getValueAt(2, 0));
            assertEquals("0 FCFA", panel.customerTable().getValueAt(2, 2));
            assertEquals("1,200 FCFA", panel.totalOwedLabel().getText());

            panel.searchField().setText("690000002");
            assertEquals(1, panel.customerTable().getRowCount());
            assertEquals("Musa", panel.customerTable().getValueAt(0, 0));
            assertEquals("1,200 FCFA", panel.totalOwedLabel().getText(),
                    "Search narrows the rows while the summary stays the shop total");
            panel.searchField().setText("not here");
            assertEquals(0, panel.customerTable().getRowCount());
            assertEquals("No customers match this search.", panel.customerListStateLabel().getText());
            panel.searchField().setText("");
            panel.searchField().setText("Awa");
            panel.customerTable().setRowSelectionInterval(0, 0);
            panel.customerTable().getActionMap().get("openCustomer").actionPerformed(null);
        });
        await(panel.detailLoadCompletion());
        var awaHistory = shop.customers().history(shop.shopId(), awa.id());
        edt(() -> {
            assertEquals("Awa", panel.customerNameLabel().getText());
            assertEquals("800 FCFA", panel.customerBalanceLabel().getText());
            assertEquals(awaHistory.size(), panel.historyTable().getRowCount());
            for (int i = 0; i < awaHistory.size(); i++) {
                var entry = awaHistory.get(i);
                String expectedActivity = entry.kind().name().equals("CREDIT_SALE") ? "Credit sale" : "Cash repayment";
                assertEquals(expectedActivity, panel.historyTable().getValueAt(i, 1));
                String reference = entry.kind().name().equals("CREDIT_SALE") ? entry.receiptNumber() : entry.reference();
                assertEquals(reference == null ? "" : reference, panel.historyTable().getValueAt(i, 2));
            }
            panel.backToListButton().doClick();
        });
        await(panel.loadCompletion());
        edt(() -> {
            panel.searchField().setText("Musa");
            panel.customerTable().setRowSelectionInterval(0, 0);
            panel.customerTable().getActionMap().get("openCustomer").actionPerformed(null);
        });
        await(panel.detailLoadCompletion());
        edt(() -> {
            assertTrue(java.util.stream.IntStream.range(0, panel.historyTable().getRowCount())
                    .anyMatch(row -> panel.historyTable().getValueAt(row, 1).equals("Mobile Money repayment")
                            && panel.historyTable().getValueAt(row, 2).equals("MOMO-690000002")));
            panel.backToListButton().doClick();
        });
        await(panel.loadCompletion());
        edt(() -> {
            panel.searchField().setText("Zara");
            panel.customerTable().setRowSelectionInterval(0, 0);
            panel.customerTable().getActionMap().get("openCustomer").actionPerformed(null);
        });
        await(panel.detailLoadCompletion());
        assertEquals(0, shop.customers().balance(shop.shopId(), zara.id()));
        edt(() -> {
            assertEquals(1, panel.historyTable().getRowCount());
            assertEquals("Cancelled", panel.historyTable().getValueAt(0, 4));
        });
    }

    @Test void addAndEditFormsPersistThroughCustomerServiceAndRejectBlankNames() throws Exception {
        CustomersPanel panel = createPanel(true);
        await(panel.initialLoadCompletion());
        edt(() -> {
            panel.addButton().doClick();
            panel.saveButton().doClick();
            assertTrue(panel.formStatusLabel().isVisible());
            assertEquals("Enter a customer name.", panel.formStatusLabel().getText());
        });
        assertTrue(shop.customers().list(shop.shopId()).isEmpty());
        edt(() -> {
            panel.customerNameField().setText("  Awa  ");
            panel.customerPhoneField().setText("  690 000 005  ");
            panel.saveButton().doClick();
        });
        await(panel.saveCompletion());
        Customer created = shop.customers().list(shop.shopId()).getFirst();
        assertEquals("Awa", created.name());
        assertEquals("690 000 005", created.phone());

        edt(() -> {
            panel.customerTable().setRowSelectionInterval(0, 0);
            panel.customerTable().getActionMap().get("openCustomer").actionPerformed(null);
        });
        await(panel.detailLoadCompletion());
        edt(() -> {
            assertTrue(panel.editCustomerButton().isVisible());
            panel.editCustomerButton().doClick();
            panel.customerNameField().setText("Awa M.");
            panel.customerPhoneField().setText("   ");
            panel.saveButton().doClick();
        });
        await(panel.saveCompletion());
        await(panel.detailLoadCompletion());
        Customer edited = shop.customers().find(shop.shopId(), created.id()).orElseThrow();
        assertEquals("Awa M.", edited.name());
        assertNull(edited.phone());
        assertEquals(2, edited.version());
        edt(() -> assertEquals(Messages.load(Locale.ENGLISH).get("customers.saved"), panel.detailStatusLabel().getText()));
    }

    @Test void cashierViewAllowsAddingButDoesNotOfferCustomerEditing() throws Exception {
        Customer customer = shop.customers().create(shop.shopId(), "Nadia", null);
        CustomersPanel panel = createPanel(false);
        await(panel.initialLoadCompletion());
        edt(() -> {
            assertTrue(panel.addButton().isVisible());
            panel.customerTable().setRowSelectionInterval(0, 0);
            panel.customerTable().getActionMap().get("openCustomer").actionPerformed(null);
        });
        await(panel.detailLoadCompletion());
        edt(() -> assertFalse(panel.editCustomerButton().isVisible()));
        assertEquals("Nadia", shop.customers().find(shop.shopId(), customer.id()).orElseThrow().name());
    }

    @Test void searchTableAndOpenButtonAreReallyOnThePage() throws Exception {
        shop.customers().create(shop.shopId(), "Awa", null);
        CustomersPanel panel = createPanel(true);
        await(panel.initialLoadCompletion());
        edt(() -> {
            assertTrue(SwingUtilities.isDescendingFrom(panel.searchField(), panel), "search");
            assertTrue(SwingUtilities.isDescendingFrom(panel.customerTable(), panel), "table");
            assertTrue(SwingUtilities.isDescendingFrom(panel.customerListStateLabel(), panel), "empty message");
            assertTrue(SwingUtilities.isDescendingFrom(panel.historyTable(), panel), "history");
        });
    }

    private CustomersPanel createPanel(boolean canEdit) throws Exception {
        AtomicReference<CustomersPanel> result = new AtomicReference<>();
        edt(() -> result.set(new CustomersPanel(shop.customers(), shop.shopId(), canEdit,
                Messages.load(Locale.ENGLISH))));
        return result.get();
    }

    private cm.sji.innova.core.sale.Sale creditSale(Customer customer, String receipt, long pieces) throws Exception {
        return shop.sales().makeSale(UUID.randomUUID(), shop.shopId(), shop.deviceId(), receipt,
                List.of(new SaleItemRequest(product.id(), pieces * 1_000)), new Payment.Credit(customer.id())).sale();
    }

    private static void await(CompletionStage<Void> completion) throws Exception {
        completion.toCompletableFuture().get(10, TimeUnit.SECONDS);
    }

    private static void edt(Runnable action) throws Exception { SwingUtilities.invokeAndWait(action); }

}

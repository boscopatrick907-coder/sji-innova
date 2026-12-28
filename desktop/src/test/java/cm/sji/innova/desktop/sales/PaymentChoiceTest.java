package cm.sji.innova.desktop.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.customer.CustomerRepository;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.persistence.SqliteCustomerRepository;
import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductFamilyRepository;
import cm.sji.innova.core.persistence.SqliteProductRepository;
import cm.sji.innova.core.persistence.SqliteSaleRepository;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.persistence.SqliteStockRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductFamilyService;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.Payment;
import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.core.stock.StockService;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.shell.Messages;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C3: cash, Mobile Money or credit, chosen before a sale is saved, on a real temporary database and with the core's
 * own permissions. The shop has 10 bags of cement at 28,000 FCFA. Awa owns it. Mme Ngono already owes 12,000 FCFA.
 */
class PaymentChoiceTest {
    @TempDir Path directory;

    private final UUID shop = UUID.randomUUID();
    private final UUID device = UUID.randomUUID();
    private SqliteDatabase database;
    private ProductService products;
    private StockService stock;
    private FlakySaleRepository repository;
    private StaffMember owner;
    private SaleService sales;
    private CustomerService customers;
    private PendingCheckoutStore store;
    private Product cement;
    private Customer ngono;

    @BeforeEach
    void aShopWithACustomerWhoOwes() throws Exception {
        database = new SqliteDatabase(directory.resolve("cella.db"));
        database.initialize();
        products = new ProductService(new SqliteProductRepository(database));
        stock = new StockService(new SqliteStockRepository(database));
        owner = new SqliteStaffDirectory(database).createOwner(shop, "Awa", "4826").owner();
        repository = new FlakySaleRepository(new SqliteSaleRepository(database, owner.id()));
        sales = new SaleService(StaffPermissions.sales(repository, owner), new SqliteProductRepository(database));
        customers = customersFor(owner);
        store = new PendingCheckoutStore(directory.resolve("pending-checkout.txt"));
        cement = products.create(shop, "Cement", 28_000, null, 20_000L, null, "bag", Map.of());
        stock.receive(UUID.randomUUID(), shop, cement.id(), device, 10_000, "Delivery");
        Product soap = products.create(shop, "Soap", 500);
        stock.receive(UUID.randomUUID(), shop, soap.id(), device, 100_000, "Delivery");
        ngono = customers.create(shop, "Mme Ngono Awa", "677 12 34 56");
        sales.makeSale(UUID.randomUUID(), shop, device, "OLD-1", List.of(new cm.sji.innova.core.sale.SaleItemRequest(soap.id(), 24_000)), new Payment.Credit(ngono.id()));
        repository.calls.set(0);
    }

    // ----- The three ways -----

    @Test
    void cashIsChosenAndNeedsNoOtherClick() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        assertEquals("Total: 28,000 FCFA. Have you received the cash payment?", words(panel, "salesQuestion"));

        click(panel, "salesConfirm");

        assertEquals(new Payment.Cash(), paymentOfTheNewSale());
        assertTrue(words(panel, "salesNotice").startsWith("Sale completed") || words(panel, "salesNotice").startsWith("Sale saved"), words(panel, "salesNotice"));
    }

    @Test
    void mobileMoneyNeedsItsReferenceWhichTheReceiptKeeps() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-momo");
        assertEquals("Yes, payment received", text(panel, "salesConfirm"));

        click(panel, "salesConfirm");
        assertEquals("Write the reference of the Mobile Money payment.", words(panel, "salesPaymentProblem"));
        type(panel, "salesMomoReference", "x".repeat(PaymentPanel.LONGEST_REFERENCE + 1));
        click(panel, "salesConfirm");
        assertEquals("The reference is too long: 100 characters at most.", words(panel, "salesPaymentProblem"));
        assertEquals(0, repository.calls.get(), "Nothing was sent");

        type(panel, "salesMomoReference", "  MP261227.0941.C48213 ");
        click(panel, "salesConfirm");

        assertEquals(new Payment.Momo("MP261227.0941.C48213"), paymentOfTheNewSale());
        assertTrue(words(panel, "salesNotice").startsWith("Sale saved, paid by Mobile Money."));
        openNewestReceipt(panel);
        assertEquals("Mobile Money", label(panel, "receiptPayment"));
        assertEquals("Ref. MP261227.0941.C48213", label(panel, "receiptPaymentDetail"));
        assertEquals("Mobile Money", edt(() -> table(panel, "historyTable").getValueAt(0, SalesHistoryPanel.COLUMN_PAYMENT)));
    }

    @Test
    void aReceiptShowsOnlyItsOwnPayment() throws Exception {
        sales.makeCashSale(UUID.randomUUID(), shop, device, "CASH-1", List.of(new cm.sji.innova.core.sale.SaleItemRequest(cement.id(), 1_000)));
        SalesPanel panel = soldAndOpened(new Payment.Momo("MP-5"));
        assertEquals("Ref. MP-5", label(panel, "receiptPaymentDetail"));
        edt(() -> { find(panel, SaleDetailsPanel.class, null).showPaymentDetail(UUID.randomUUID(), "read too late"); return null; });
        assertEquals("Ref. MP-5", label(panel, "receiptPaymentDetail"));

        click(panel, "receiptBack");
        edt(() -> { table(panel, "historyTable").setRowSelectionInterval(1, 1); return null; });
        click(panel, "historyOpen");
        assertEquals("Cash", label(panel, "receiptPayment"));
        assertFalse(edt(() -> find(panel, JLabel.class, "receiptPaymentDetail").isVisible()));
        assertEquals(" ", label(panel, "receiptPaymentDetail"));
    }

    @Test
    void creditNeedsACustomerShowsTheDebtAndAddsToIt() throws Exception {
        customers.create(shop, "M. Tchoua Paul", null);
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-credit");
        assertEquals(List.of("M. Tchoua Paul 0", "Mme Ngono Awa 12,000"), listed(panel));
        assertEquals("Choose the customer who is buying on credit.", words(panel, "salesCustomerDebt"));

        click(panel, "salesConfirm");
        assertEquals("Choose the customer who is buying on credit.", words(panel, "salesPaymentProblem"));
        assertEquals(0, repository.calls.get());

        select(panel, "Mme Ngono Awa");
        assertEquals("", words(panel, "salesPaymentProblem"));
        assertEquals("Mme Ngono Awa owes 12,000 FCFA. After this sale: 40,000 FCFA.", words(panel, "salesCustomerDebt"));
        click(panel, "salesConfirm");

        assertEquals(new Payment.Credit(ngono.id()), paymentOfTheNewSale());
        assertEquals(40_000, customers.balance(shop, ngono.id()));
        assertTrue(words(panel, "salesNotice").startsWith("Credit sale saved."), words(panel, "salesNotice"));
        assertTrue(words(panel, "salesNotice").endsWith("28,000 FCFA added to what the customer owes."));
        openNewestReceipt(panel);
        assertEquals("Credit", label(panel, "receiptPayment"));
        assertEquals("Mme Ngono Awa", label(panel, "receiptPaymentDetail"));
        assertEquals("On credit", label(panel, "receiptStatus"), "Nobody has paid this sale yet");
        assertEquals(List.of("Credit", "On credit"), edt(() -> List.of(table(panel, "historyTable").getValueAt(0, SalesHistoryPanel.COLUMN_PAYMENT),
                table(panel, "historyTable").getValueAt(0, SalesHistoryPanel.COLUMN_STATUS))));
    }

    @Test
    void eachSaleStartsAgainOnCashWithNothingLeftFromTheOneBefore() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-momo");
        type(panel, "salesMomoReference", "MP-1");
        click(panel, "salesPay-credit");
        select(panel, "Mme Ngono Awa");
        click(panel, "salesBack");
        click(panel, "salesCheckout");

        assertTrue(edt(() -> button(panel, "salesPay-cash").isSelected()));
        assertEquals("Yes, cash received", text(panel, "salesConfirm"));
        assertEquals("", edt(() -> field(panel, "salesMomoReference").getText()), "Another customer has another reference");
        click(panel, "salesPay-credit");
        click(panel, "salesConfirm");
        assertEquals(0, repository.calls.get(), "The customer must be chosen again");
    }

    // ----- Customers at the till -----

    @Test
    void aNewCustomerIsAddedOnceAndChosenAtOnce() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-credit");
        type(panel, "salesCustomerSearch", "Biloa Rose");
        assertEquals("No customer found. Check the name, or add them.", words(panel, "salesCustomerDebt"));
        click(panel, "salesNewCustomer");
        assertEquals("Biloa Rose", edt(() -> field(panel, "salesNewCustomerName").getText()), "What was typed is not typed again");
        type(panel, "salesNewCustomerPhone", " 690 33 21 08 ");
        edt(() -> {
            button(panel, "salesNewCustomerSave").doClick();
            assertFalse(button(panel, "salesNewCustomerSave").isEnabled());
            button(panel, "salesNewCustomerSave").getActionListeners()[0].actionPerformed(null);        // a click already waiting
            return null;
        });
        settle(panel);

        List<Customer> found = customers.list(shop).stream().filter(one -> one.name().equals("Biloa Rose")).toList();
        assertEquals(1, found.size());
        assertEquals("690 33 21 08", found.getFirst().phone());
        assertEquals("Biloa Rose owes 0 FCFA. After this sale: 28,000 FCFA.", words(panel, "salesCustomerDebt"));
        click(panel, "salesConfirm");
        assertEquals(new Payment.Credit(found.getFirst().id()), paymentOfTheNewSale());
    }

    @Test
    void aCustomerNeedsANameAndIsNotAddedASecondTime() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-credit");
        click(panel, "salesNewCustomer");
        click(panel, "salesNewCustomerSave");
        assertEquals("Write the customer’s name.", words(panel, "salesPaymentProblem"));

        for (String phone : List.of("", "677 12 34 56", "677123456")) {
            type(panel, "salesNewCustomerName", "mme NGONO awa");
            type(panel, "salesNewCustomerPhone", phone);
            click(panel, "salesNewCustomerSave");
            assertEquals("This customer already exists. Cancel, then choose them in the list.", words(panel, "salesPaymentProblem"));
        }
        assertEquals(1, customers.list(shop).size());
        type(panel, "salesNewCustomerPhone", "655 00 00 01");
        click(panel, "salesNewCustomerSave");
        assertEquals(2, customers.list(shop).size(), "Another phone is another person with the same name");
    }

    @Test
    void theSearchIgnoresAccentsAndNobodyHiddenByItCanBuy() throws Exception {
        customers.create(shop, "Hélène Fotso", "699 45 10 22");
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-credit");
        select(panel, "Mme Ngono Awa");

        type(panel, "salesCustomerSearch", "helene");
        assertEquals(List.of("Hélène Fotso 0"), listed(panel));
        click(panel, "salesConfirm");
        assertEquals(0, repository.calls.get(), "Mme Ngono is no longer on screen");
        for (String phone : List.of("677 12", "67712")) {
            type(panel, "salesCustomerSearch", phone);
            assertEquals(List.of("Mme Ngono Awa 12,000"), listed(panel), phone);
        }
    }

    @Test
    void customersThatCannotBeReadAreNotShownWithoutDebtAndCanBeReadAgain() throws Exception {
        AtomicInteger failures = new AtomicInteger(1);
        CustomerRepository real = new SqliteCustomerRepository(database);
        customers = new CustomerService((CustomerRepository) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {CustomerRepository.class}, (proxy, method, arguments) -> {
            if (method.getName().equals("balance") && failures.getAndDecrement() > 0) throw new SQLException("Simulated failure");
            return method.invoke(real, arguments);
        }));
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-credit");
        assertEquals(List.of(), listed(panel));
        assertEquals("The customers could not be read. Click Credit again.", words(panel, "salesCustomerDebt"));
        assertFalse(edt(() -> button(panel, "salesNewCustomer").isEnabled()), "Without the list, a second record could be made");
        click(panel, "salesConfirm");
        assertEquals(0, repository.calls.get());

        click(panel, "salesPay-credit");
        assertEquals(List.of("Mme Ngono Awa 12,000"), listed(panel));
    }

    // ----- Power cuts and failures -----

    @Test
    void afterAPowerCutTheSaleIsSentAgainWithTheSamePayment() throws Exception {
        for (Payment payment : List.of(new Payment.Momo("MP-7"), new Payment.Credit(ngono.id()))) {
            PendingCheckout left = PendingCheckout.start(shop, device, List.of(BasketLine.oneOf(cement, null)), payment, LocalDate.of(2026, 12, 28));
            store.save(left);
            long debt = customers.balance(shop, ngono.id());
            int saved = sales.listSales(shop).size();

            SalesPanel panel = open(Locale.ENGLISH);
            assertTrue(words(panel, "salesNotice").contains("(28,000 FCFA, " + (payment instanceof Payment.Momo ? "Mobile Money" : "Credit") + ")"), words(panel, "salesNotice"));
            assertEquals(saved, sales.listSales(shop).size(), "Opening sends nothing");
            click(panel, "salesRetry");

            assertEquals(payment, sales.getPayment(shop, left.saleId()).orElseThrow());
            assertEquals(saved + 1, sales.listSales(shop).size());
            assertEquals(debt + (payment instanceof Payment.Credit ? 28_000 : 0), customers.balance(shop, ngono.id()), "Added once");
            assertTrue(store.load().isEmpty());
        }
    }

    @Test
    void anAnswerLostAfterSavingACreditSaleNeverDoublesTheDebt() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesPay-credit");
        select(panel, "Mme Ngono Awa");
        repository.failAfterSaving = true;
        click(panel, "salesConfirm");
        assertEquals(new Payment.Credit(ngono.id()), store.load().orElseThrow().payment(), "Uncertain: the whole request waits");

        click(panel, "salesRetry");

        assertEquals(40_000, customers.balance(shop, ngono.id()));
        assertEquals(1, stockMoves(), "The bags left once");
    }

    @Test
    void afterARefusalAnotherPaymentIsAnotherSaleAndTheSameOneIsNot() throws Exception {
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        click(panel, "salesBack");
        edt(() -> { table(panel, "salesBasket").setValueAt("50", 0, SalesPanel.COLUMN_QUANTITY); return null; });
        UUID[] ids = new UUID[3];
        for (int i = 0; i < 3; i++) {
            click(panel, "salesCheckout");
            if (i > 0) {
                click(panel, "salesPay-momo");
                type(panel, "salesMomoReference", "MP-1");
            }
            click(panel, "salesConfirm");
            ids[i] = repository.lastSaleId;
        }
        assertNotEquals(ids[0], ids[1], "Cash, then Mobile Money");
        assertEquals(ids[1], ids[2], "The same payment for the same basket");
        assertEquals(1, sales.listSales(shop).size(), "Only the old sale");
    }

    // ----- Cancelling -----

    @Test
    void cancellingSaysTheRightThingForEachPaymentAndGivesTheDebtBack() throws Exception {
        for (var one : Map.of(new Payment.Momo("MP-9"), List.of("Send 28,000 FCFA back to the customer by Mobile Money.", "Send 28,000 FCFA back to the customer by Mobile Money."),
                new Payment.Credit(ngono.id()), List.of("The customer owes 28,000 FCFA less.", "The customer owes 28,000 FCFA less.")).entrySet()) {
            SalesPanel panel = soldAndOpened(one.getKey());
            click(panel, "receiptCancel");
            assertTrue(words(panel, "receiptCancelEffect").contains(one.getValue().getFirst()), words(panel, "receiptCancelEffect"));
            type(panel, "receiptCancelReason", "Wrong customer");
            click(panel, "receiptCancelConfirm");
            assertTrue(words(panel, "receiptCancelAnswer").endsWith(one.getValue().getLast()), words(panel, "receiptCancelAnswer"));
            assertEquals("Cancelled", label(panel, "receiptStatus"));
            assertEquals(12_000, customers.balance(shop, ngono.id()));
            assertEquals(10_000, stock.current(shop, cement.id()).quantityMilli());
        }
    }

    @Test
    void aDebtAlreadyPaidBackCannotBeCancelledAndThePageSaysWhy() throws Exception {
        SalesPanel panel = soldAndOpened(new Payment.Credit(ngono.id()));
        customers.recordRepayment(UUID.randomUUID(), shop, ngono.id(), 30_000, PaymentMethod.CASH, null, device, owner.id());
        click(panel, "receiptCancel");
        type(panel, "receiptCancelReason", "Wrong customer");
        click(panel, "receiptCancelConfirm");

        assertEquals("This sale cannot be cancelled: the customer has already paid back part of this debt. Nothing was changed.", words(panel, "receiptCancelProblem"));
        assertEquals("Credit", label(panel, "receiptPayment"));
        assertEquals("On credit", label(panel, "receiptStatus"));
        assertEquals(10_000, customers.balance(shop, ngono.id()));
        assertEquals(9_000, stock.current(shop, cement.id()).quantityMilli());
    }

    // ----- People and languages -----

    @Test
    void aCashierSellsOnCreditAndAddsACustomer() throws Exception {
        StaffMember jean = new SqliteStaffDirectory(database).addCashier(shop, owner.id(), "Jean", "7391");
        repository = new FlakySaleRepository(new SqliteSaleRepository(database, jean.id()));
        sales = new SaleService(StaffPermissions.sales(repository, jean), new SqliteProductRepository(database));
        customers = customersFor(jean);
        SalesPanel panel = readyToPay(Locale.FRENCH);
        click(panel, "salesPay-credit");
        click(panel, "salesNewCustomer");
        type(panel, "salesNewCustomerName", "Restaurant Le Palmier");
        click(panel, "salesNewCustomerSave");
        assertEquals("Vendre à crédit", text(panel, "salesConfirm"));
        click(panel, "salesConfirm");

        Sale sold = newSale();
        assertEquals(PaymentMethod.CREDIT, sold.paymentMethod());
        assertEquals(jean.id(), sales.getSaleState(shop, sold.id()).orElseThrow().events().getFirst().performedBy());
    }

    @Test
    void withoutACustomerServiceThereIsNoCredit() throws Exception {
        customers = null;
        SalesPanel panel = readyToPay(Locale.ENGLISH);
        assertFalse(edt(() -> button(panel, "salesPay-credit").isVisible()));
        assertTrue(edt(() -> button(panel, "salesPay-momo").isVisible()));
    }

    @Test
    void everythingFitsInTheSmallestWindowInBothLanguages() throws Exception {
        for (Locale locale : List.of(Locale.FRENCH, Locale.ENGLISH)) {
            SalesPanel panel = readyToPay(locale);
            for (String way : List.of("cash", "momo", "credit", "new")) {
                if (way.equals("new")) click(panel, "salesNewCustomer");
                else click(panel, "salesPay-" + way);
                click(panel, way.equals("new") ? "salesNewCustomerSave" : way.equals("cash") ? "salesPay-cash" : "salesConfirm");      // with its problem shown
                edt(() -> {
                    panel.setSize(792, 553);                    // what the 960×600 window really leaves beside the menu
                    layoutTree(panel);
                    for (String name : List.of("salesPay-cash", "salesPay-momo", "salesPay-credit", "salesBack", "salesConfirm", "salesNewCustomer", "salesNewCustomerSave", "salesNewCustomerCancel")) {
                        AbstractButton one = button(panel, name);
                        if (!shown(panel, one)) continue;
                        Rectangle where = SwingUtilities.convertRectangle(one.getParent(), one.getBounds(), panel);
                        assertTrue(new Rectangle(panel.getSize()).contains(where), locale + " " + way + ": " + name + " is outside " + where);
                        assertTrue(one.getWidth() >= one.getPreferredSize().width || name.startsWith("salesPay-"), locale + " " + way + ": « " + one.getText() + " » is cut");
                    }
                    if (way.equals("credit")) assertTrue(((javax.swing.JViewport) table(panel, "salesCustomers").getParent()).getHeight() >= 54, "One whole customer is visible");
                    return null;
                });
            }
        }
    }

    @Test
    void theReceiptHeadingIsNeverCutInHalfByTheQuestionUnderIt() throws Exception {
        SalesPanel panel = soldAndOpened(new Payment.Credit(ngono.id()));
        edt(() -> { panel.setSize(792, 553); layoutTree(panel); return null; });
        assertTrue(edt(() -> shown(panel, find(panel, JLabel.class, "receiptLinesHeading"))), "There is room without a question");
        click(panel, "receiptCancel");
        edt(() -> {
            layoutTree(panel);
            JLabel heading = find(panel, JLabel.class, "receiptLinesHeading");
            assertTrue(!heading.isVisible() || heading.getParent().getHeight() >= heading.getPreferredSize().height, "Heading cut at " + heading.getParent().getHeight());
            assertEquals(javax.swing.SwingConstants.TOP, find(panel, JLabel.class, "receiptDate").getVerticalAlignment(), "The date stays level with the payment");
            return null;
        });
    }

    @Test
    void theLongestWordOfTheStatusFilterIsNotCut() throws Exception {
        for (Locale locale : List.of(Locale.FRENCH, Locale.ENGLISH)) {
            SalesPanel panel = open(locale);
            edt(() -> {
                javax.swing.JComboBox<?> filter = find(panel, javax.swing.JComboBox.class, "historyStatus");
                int given = filter.getPreferredSize().width;
                filter.setPreferredSize(null);
                assertTrue(given >= filter.getPreferredSize().width, locale + ": " + given + " for " + filter.getPreferredSize().width);
                return null;
            });
        }
    }

    @Test
    void everyWordIsInFrenchAndInEnglishWithTheSamePlaceholders() {
        ResourceBundle french = Messages.load(Locale.FRENCH).bundle();
        ResourceBundle english = Messages.load(Locale.ENGLISH).bundle();
        List<String> keys = english.keySet().stream().filter(key -> key.startsWith("sales.pay.") || key.startsWith("sales.success") || key.startsWith("sales.receipt.payment")).sorted().toList();
        assertEquals(keys, french.keySet().stream().filter(key -> key.startsWith("sales.pay.") || key.startsWith("sales.success") || key.startsWith("sales.receipt.payment")).sorted().toList());
        assertTrue(keys.size() >= 30, String.valueOf(keys.size()));
        for (String key : keys) {
            assertEquals(new MessageFormat(english.getString(key)).getFormatsByArgumentIndex().length, new MessageFormat(french.getString(key)).getFormatsByArgumentIndex().length, key);
        }
    }

    // ----- Helpers -----

    private CustomerService customersFor(StaffMember member) { return new CustomerService(StaffPermissions.customers(new SqliteCustomerRepository(database), member)); }

    private SalesPanel open(Locale locale) throws Exception {
        SalesPanel panel = edt(() -> {
            FlatLightLaf.setup();
            CatalogStyle.installDefaults();
            SalesPanel created = new SalesPanel(sales, products, new ProductFamilyService(new SqliteProductFamilyRepository(database), products), stock, shop, device, store, Messages.load(locale).bundle());
            if (customers != null) created.offerCredit(customers);
            created.allowCancelling(owner.id(), new PendingCancellationStore(directory.resolve("pending-cancellation.properties")));
            created.setSize(792, 600);
            created.reload();
            return created;
        });
        settle(panel);
        return panel;
    }

    /** One bag of cement in the basket, and the question on screen. */
    private SalesPanel readyToPay(Locale locale) throws Exception {
        SalesPanel panel = open(locale);
        edt(() -> {
            field(panel, "salesSearch").setText("cement");
            button(panel, "salesAdd").doClick();
            return null;
        });
        click(panel, "salesCheckout");
        return panel;
    }

    private SalesPanel soldAndOpened(Payment payment) throws Exception {
        sales.makeSale(UUID.randomUUID(), shop, device, "NEW-" + payment.method().code(), List.of(new cm.sji.innova.core.sale.SaleItemRequest(cement.id(), 1_000)), payment);
        SalesPanel panel = open(Locale.ENGLISH);
        openNewestReceipt(panel);
        return panel;
    }

    private static void openNewestReceipt(SalesPanel panel) throws Exception {
        click(panel, "salesHistory");
        edt(() -> { table(panel, "historyTable").setRowSelectionInterval(0, 0); return null; });
        click(panel, "historyOpen");
    }

    private Sale newSale() throws Exception { return sales.listSales(shop).stream().filter(one -> !one.receiptNumber().equals("OLD-1")).findFirst().orElseThrow(); }

    private Payment paymentOfTheNewSale() throws Exception { return sales.getPayment(shop, newSale().id()).orElseThrow(); }

    private long stockMoves() throws Exception { return stock.history(shop, cement.id()).stream().filter(move -> move.quantityMilli() < 0).count(); }

    private static List<String> listed(SalesPanel panel) throws Exception {
        return edt(() -> java.util.stream.IntStream.range(0, table(panel, "salesCustomers").getRowCount())
                .mapToObj(row -> table(panel, "salesCustomers").getValueAt(row, 0) + " " + table(panel, "salesCustomers").getValueAt(row, 1)).toList());
    }

    private static void select(SalesPanel panel, String customer) throws Exception {
        edt(() -> {
            JTable list = table(panel, "salesCustomers");
            for (int row = 0; row < list.getRowCount(); row++) if (customer.equals(list.getValueAt(row, 0))) { list.setRowSelectionInterval(row, row); return null; }
            throw new AssertionError("Not listed: " + customer);
        });
    }

    private static void click(SalesPanel panel, String name) throws Exception {
        edt(() -> { assertTrue(button(panel, name).isEnabled(), name + " is disabled"); button(panel, name).doClick(); return null; });
        settle(panel);
    }

    private static void type(SalesPanel panel, String name, String text) throws Exception { edt(() -> { field(panel, name).setText(text); return null; }); }

    private static String words(SalesPanel panel, String name) throws Exception { return edt(() -> find(panel, JTextArea.class, name).getText()); }

    private static String label(SalesPanel panel, String name) throws Exception { return edt(() -> find(panel, JLabel.class, name).getText()); }

    private static String text(SalesPanel panel, String name) throws Exception { return edt(() -> button(panel, name).getText()); }

    private static JTextField field(SalesPanel panel, String name) { return find(panel, JTextField.class, name); }

    private static JTable table(SalesPanel panel, String name) { return find(panel, JTable.class, name); }

    private static AbstractButton button(SalesPanel panel, String name) {
        AbstractButton button = find(panel, AbstractButton.class, name);
        assertNotNull(button, name);
        return button;
    }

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
        for (int pass = 0; pass < 4; pass++) {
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

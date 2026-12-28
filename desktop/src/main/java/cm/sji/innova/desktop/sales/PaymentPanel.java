package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.sale.Payment;
import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.sql.SQLException;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;

/**
 * C3: how the customer pays, asked before a sale is saved. It takes the place of the products, which are locked at
 * that moment, so the whole basket stays visible beside it. Its buttons are not where Encaisser was: the second
 * click of a double click confirms nothing (C3a).
 *
 * <p>Cash is chosen each time, so it needs no extra click. Mobile Money needs the operator's reference, which Cella
 * keeps but does not check. Credit needs a customer: their names and debts are read in the background, each time
 * credit is chosen, because a debt can change on another page. {@link SalesPanel} owns the two buttons and saves the
 * sale. All methods must be called on the Swing event thread.
 */
final class PaymentPanel extends JPanel {
    static final int LONGEST_REFERENCE = 100;
    private static final Logger LOG = Logger.getLogger(PaymentPanel.class.getName());
    private static final String LIST_CARD = "list";
    private static final String NEW_CARD = "new";

    /** Someone who can buy on credit, and what they owe now. */
    record Debtor(Customer customer, long debt) { }

    private final ResourceBundle messages;
    private final Locale locale;
    private final NumberFormat money;
    private final UUID shopId;
    private final JButton confirm;
    private CustomerService customers;          // without it, there is no credit

    private final Map<PaymentMethod, JToggleButton> ways = new EnumMap<>(PaymentMethod.class);
    private final CardLayout wayCards = new CardLayout();
    private final JPanel wayArea = CatalogStyle.panel(wayCards);
    private final JTextArea question = named(words(17), "salesQuestion");
    private final JTextField reference = named(new JTextField(), "salesMomoReference");
    private final JTextArea problem = named(words(14), "salesPaymentProblem");
    private final FeedbackStrip problemStrip = CatalogStyle.feedback(problem, FeedbackStrip.Tone.ERROR);

    private final CardLayout creditCards = new CardLayout();
    private final JPanel creditArea = CatalogStyle.panel(creditCards);
    private final JTextField search = named(new JTextField(), "salesCustomerSearch");
    private final JButton newCustomer;
    private final CustomersModel model;
    private final JTable table;
    private final JTextArea debt = named(words(14), "salesCustomerDebt");
    private final FeedbackStrip debtStrip = CatalogStyle.feedback(debt, FeedbackStrip.Tone.INFO);
    private final JTextField newName = named(new JTextField(), "salesNewCustomerName");
    private final JTextField newPhone = named(new JTextField(), "salesNewCustomerPhone");
    private final JButton saveNew;
    private final JButton cancelNew;

    private PaymentMethod way = PaymentMethod.CASH;
    private long total;
    private List<Debtor> all = List.of();
    private List<Debtor> visible = List.of();
    private UUID selected;                      // the customer who buys on credit
    private boolean locked;
    private boolean loading;
    private boolean loadFailed;
    private boolean fillingTable;
    private long generation;                    // only the newest read may update the list
    private int activeWorkers;

    PaymentPanel(ResourceBundle messages, UUID shopId, JButton back, JButton confirm) {
        super(new BorderLayout());
        this.messages = Objects.requireNonNull(messages, "messages");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.confirm = Objects.requireNonNull(confirm, "confirm");
        this.locale = "fr".equals(messages.getLocale().getLanguage()) ? Locale.FRANCE : Locale.ENGLISH;
        this.money = NumberFormat.getIntegerInstance(locale);
        model = new CustomersModel();
        table = named(new JTable(model), "salesCustomers");
        newCustomer = named(CatalogStyle.button(t("sales.pay.credit.new"), false), "salesNewCustomer");
        saveNew = named(CatalogStyle.button(t("sales.pay.new.save"), true), "salesNewCustomerSave");
        cancelNew = named(CatalogStyle.button(t("sales.pay.new.cancel"), false), "salesNewCustomerCancel");

        JPanel top = CatalogStyle.panel(new BorderLayout(0, 12));
        top.add(CatalogStyle.label(t("sales.confirm.title"), 20, true), BorderLayout.NORTH);
        top.add(buildWays(), BorderLayout.CENTER);
        wayArea.add(above(question), PaymentMethod.CASH.code());
        wayArea.add(buildMomo(), PaymentMethod.MOMO.code());
        wayArea.add(buildCredit(), PaymentMethod.CREDIT.code());
        JPanel buttons = CatalogStyle.panel(new BorderLayout(10, 0));
        buttons.add(Objects.requireNonNull(back, "back"), BorderLayout.WEST);
        buttons.add(confirm, BorderLayout.CENTER);
        JPanel bottom = CatalogStyle.panel(new BorderLayout(0, 10));
        bottom.add(problemStrip, BorderLayout.NORTH);
        bottom.add(buttons, BorderLayout.CENTER);

        JPanel card = CatalogStyle.surface(new BorderLayout(0, 14));
        card.add(top, BorderLayout.NORTH);
        card.add(wayArea, BorderLayout.CENTER);
        card.add(bottom, BorderLayout.SOUTH);
        setOpaque(false);
        add(card, BorderLayout.CENTER);
        connect();
    }

    /** Adds the choice "credit". Its customers are read when it is chosen. */
    void offerCredit(CustomerService customers) {
        this.customers = Objects.requireNonNull(customers, "customers");
        ways.get(PaymentMethod.CREDIT).setVisible(true);
    }

    /** Starts again for this total: cash, with nothing left from the sale before. */
    void ask(long amount) {
        total = amount;
        question.setText(t("sales.confirm.question", money.format(amount)));
        reference.setText("");
        search.setText("");
        selected = null;
        choose(PaymentMethod.CASH);
    }

    /** The payment, or empty if something is missing: the page then says what. */
    Optional<Payment> chosen() {
        problem.setText("");
        switch (way) {
            case CASH -> { return Optional.of(new Payment.Cash()); }
            case MOMO -> {
                String typed = reference.getText().strip();
                if (!typed.isEmpty() && typed.length() <= LONGEST_REFERENCE) return Optional.of(new Payment.Momo(typed));
                say(typed.isEmpty() ? t("sales.pay.momo.required") : t("sales.pay.momo.long", LONGEST_REFERENCE));
                reference.requestFocusInWindow();
            }
            case CREDIT -> {
                if (selected != null) return Optional.of(new Payment.Credit(selected));
                say(t("sales.pay.credit.choose"));
                (newName.isShowing() ? newName : search).requestFocusInWindow();
            }
        }
        return Optional.empty();
    }

    /** While the sale is being saved, nothing here can change. */
    void setLocked(boolean locked) {
        this.locked = locked;
        update();
    }

    /** For tests: true while customers are read or added. */
    boolean isBusy() { return activeWorkers > 0; }

    private void choose(PaymentMethod chosen) {
        way = chosen;
        ways.get(chosen).setSelected(true);
        problem.setText("");
        wayCards.show(wayArea, chosen.code());
        creditCards.show(creditArea, LIST_CARD);
        confirm.setText(t(switch (chosen) {
            case CASH -> "sales.confirm.yes";
            case MOMO -> "sales.pay.momo.confirm";
            case CREDIT -> "sales.pay.credit.confirm";
        }));
        if (chosen == PaymentMethod.CREDIT) load(selected);
        update();
        switch (chosen) {
            case CASH -> confirm.requestFocusInWindow();
            case MOMO -> reference.requestFocusInWindow();
            case CREDIT -> search.requestFocusInWindow();
        }
    }

    // ----- Customers -----

    /** Reads the customers and their debts again, then selects this one if they are still there. */
    private void load(UUID toSelect) {
        long request = ++generation;
        loading = true;
        loadFailed = false;
        CustomerService service = customers;
        activeWorkers++;
        new SwingWorker<List<Debtor>, Void>() {
            @Override protected List<Debtor> doInBackground() throws SQLException {
                List<Debtor> read = new ArrayList<>();
                for (Customer customer : service.list(shopId)) read.add(new Debtor(customer, service.balance(shopId, customer.id())));
                return read;
            }

            @Override protected void done() {
                activeWorkers--;
                if (request != generation) return;
                loading = false;
                try {
                    all = List.copyOf(get());
                    if (selected == null) selected = toSelect;      // a click meanwhile counts
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failed(interrupted);
                } catch (ExecutionException failure) {
                    failed(failure);
                }
                filter();
            }

            private void failed(Exception failure) {
                LOG.log(Level.WARNING, "Could not read the customers", failure);
                loadFailed = true;
                all = List.of();
                selected = null;                // a debt that cannot be read is not shown as zero
            }
        }.execute();
    }

    private void filter() {
        String wanted = SalesPanel.fold(search.getText()).strip();
        String number = wanted.matches("[0-9 ]+") ? digits(wanted) : "";
        visible = all.stream().filter(one -> SalesPanel.fold(one.customer().name() + " " + Objects.toString(one.customer().phone(), "")).contains(wanted)
                || !number.isEmpty() && digits(one.customer().phone()).contains(number)).toList();
        fillingTable = true;
        model.fireTableDataChanged();
        int row = rowOf(selected);
        if (row >= 0) {
            table.setRowSelectionInterval(row, row);
            table.scrollRectToVisible(table.getCellRect(row, 0, true));
        } else {
            selected = null;                    // never sell to someone who is not on screen
        }
        fillingTable = false;
        update();
    }

    private int rowOf(UUID customerId) {
        for (int row = 0; row < visible.size(); row++) if (visible.get(row).customer().id().equals(customerId)) return row;
        return -1;
    }

    private void openNew() {
        newName.setText(rowOf(selected) < 0 ? search.getText().strip() : "");       // the name that was not found
        newPhone.setText("");
        selected = null;
        table.clearSelection();
        problem.setText("");
        creditCards.show(creditArea, NEW_CARD);
        update();
        newName.requestFocusInWindow();
    }

    private void closeNew() {
        problem.setText("");
        creditCards.show(creditArea, LIST_CARD);
        update();
        search.requestFocusInWindow();
    }

    private void addNew() {
        if (locked || isBusy()) return;                                             // a second click
        String name = newName.getText().strip();
        String phone = newPhone.getText().strip();
        problem.setText("");
        if (name.isEmpty()) {
            say(t("sales.pay.new.required"));
            newName.requestFocusInWindow();
            return;
        }
        if (all.stream().map(Debtor::customer).anyMatch(one -> SalesPanel.fold(one.name()).equals(SalesPanel.fold(name))
                && (phone.isEmpty() || digits(phone).equals(digits(one.phone()))))) {
            say(t("sales.pay.new.exists"));                                         // two half debts would be wrong
            return;
        }
        CustomerService service = customers;
        activeWorkers++;
        update();
        new SwingWorker<Customer, Void>() {
            @Override protected Customer doInBackground() throws SQLException {
                return service.create(shopId, name, phone.isEmpty() ? null : phone);
            }

            @Override protected void done() {
                activeWorkers--;
                creditCards.show(creditArea, LIST_CARD);
                search.setText("");
                try {
                    load(get().id());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    notAdded(interrupted);
                } catch (ExecutionException failure) {
                    notAdded(failure);
                }
                update();
            }

            private void notAdded(Exception failure) {
                LOG.log(Level.WARNING, "Could not add the customer", failure);
                say(t("sales.pay.new.failed"));
                load(null);                                                         // the list says if it was saved
            }
        }.execute();
    }

    // ----- What is shown -----

    /** The one place that decides what can be clicked, and what the page says about the customer. */
    private void update() {
        boolean free = !locked && !isBusy();
        for (JToggleButton button : ways.values()) button.setEnabled(!locked);
        for (JComponent part : new JComponent[] {reference, search, table}) part.setEnabled(!locked);
        newCustomer.setEnabled(free && !loadFailed);
        for (JComponent part : new JComponent[] {newName, newPhone, saveNew, cancelNew}) part.setEnabled(free);
        int row = rowOf(selected);
        if (loadFailed) tell(FeedbackStrip.Tone.ERROR, t("sales.pay.credit.loadError"));
        else if (loading && all.isEmpty()) tell(FeedbackStrip.Tone.INFO, t("sales.pay.credit.loading"));
        else if (all.isEmpty()) tell(FeedbackStrip.Tone.INFO, t("sales.pay.credit.none"));
        else if (visible.isEmpty()) tell(FeedbackStrip.Tone.INFO, t("sales.pay.credit.noMatch"));
        else if (row < 0) tell(FeedbackStrip.Tone.INFO, t("sales.pay.credit.choose"));
        else {
            Debtor one = visible.get(row);
            tell(FeedbackStrip.Tone.INFO, t("sales.pay.credit.after", one.customer().name(), money.format(one.debt()), money.format(one.debt() + total)));
        }
        revalidate();
        repaint();
    }

    private void tell(FeedbackStrip.Tone tone, String text) {
        debtStrip.setTone(tone);
        debt.setText(text);
        SwingUtilities.invokeLater(debt::revalidate);       // wrapped text only knows its height once it has a width
    }

    /** 677 12 34 56 and 677123456 are the same phone. */
    private static String digits(String phone) { return phone == null ? "" : phone.replaceAll("[^0-9]", ""); }

    private void say(String text) {
        problem.setText(text);
        SwingUtilities.invokeLater(problem::revalidate);
        revalidate();
    }

    private JComponent buildWays() {
        JPanel row = CatalogStyle.panel(new GridBagLayout());
        ButtonGroup group = new ButtonGroup();
        for (PaymentMethod method : PaymentMethod.values()) {
            JToggleButton button = named(new JToggleButton(t("sales.receipt.payment." + method.code())), "salesPay-" + method.code());
            button.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            button.setPreferredSize(new Dimension(80, 44));
            button.setMargin(new Insets(2, 4, 2, 4));
            button.putClientProperty("JButton.buttonType", "roundRect");
            button.putClientProperty("FlatLaf.style", "background:#ffffff;foreground:#22392f;selectedBackground:#e3efe6;selectedForeground:#1f5340;borderColor:#c9d3c5");
            button.setVisible(method != PaymentMethod.CREDIT);
            group.add(button);
            ways.put(method, button);
            GridBagConstraints place = new GridBagConstraints();
            place.fill = GridBagConstraints.BOTH;
            place.weightx = method == PaymentMethod.MOMO ? 1.5 : 1;                 // the longest word
            place.insets = new Insets(0, method == PaymentMethod.CASH ? 0 : 8, 0, 0);
            row.add(button, place);
        }
        return row;
    }

    private JComponent buildMomo() {
        JTextArea note = words(14);
        note.setForeground(CatalogStyle.MUTED);
        note.setText(t("sales.pay.momo.note"));
        JPanel momo = CatalogStyle.panel(new BorderLayout(0, 8));
        momo.add(field("sales.pay.momo.reference", reference), BorderLayout.NORTH);
        momo.add(note, BorderLayout.CENTER);
        return momo;
    }

    private JComponent buildCredit() {
        CatalogStyle.searchField(search, t("sales.pay.credit.search"));
        search.getAccessibleContext().setAccessibleName(t("sales.pay.credit.search"));
        search.setPreferredSize(new Dimension(150, 40));
        JPanel find = CatalogStyle.panel(new BorderLayout(8, 0));
        find.add(search, BorderLayout.CENTER);
        find.add(newCustomer, BorderLayout.EAST);

        table.setRowHeight(54);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.getAccessibleContext().setAccessibleName(t("sales.pay.credit.customer"));
        table.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);     // Tab leaves the list
        table.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        JComponent scroll = CatalogStyle.tableScroll(table);
        CatalogStyle.alignColumns(table, 1);
        table.getColumnModel().getColumn(0).setCellRenderer(CatalogStyle.twoLineRenderer(row -> Objects.toString(visible.get(row).customer().phone(), "")));
        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        table.getColumnModel().getColumn(1).setPreferredWidth(110);
        JPanel list = CatalogStyle.panel(new BorderLayout(0, 8));
        list.add(find, BorderLayout.NORTH);
        list.add(scroll, BorderLayout.CENTER);
        list.add(debtStrip, BorderLayout.SOUTH);

        JPanel fields = CatalogStyle.panel(new BorderLayout(0, 10));
        fields.add(field("sales.pay.new.name", newName), BorderLayout.NORTH);
        fields.add(field("sales.pay.new.phone", newPhone), BorderLayout.CENTER);
        JPanel buttons = CatalogStyle.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(saveNew);
        buttons.add(javax.swing.Box.createHorizontalStrut(10));
        buttons.add(cancelNew);
        fields.add(buttons, BorderLayout.SOUTH);

        creditArea.add(list, LIST_CARD);
        creditArea.add(above(fields), NEW_CARD);
        return creditArea;
    }

    private JPanel field(String key, JTextField box) {
        JLabel caption = CatalogStyle.label(t(key), 14, false);
        caption.setLabelFor(box);
        box.getAccessibleContext().setAccessibleName(t(key));
        box.setPreferredSize(new Dimension(200, 40));
        JPanel field = CatalogStyle.panel(new BorderLayout(0, 6));
        field.add(caption, BorderLayout.NORTH);
        field.add(box, BorderLayout.CENTER);
        return field;
    }

    private void connect() {
        ways.forEach((method, button) -> button.addActionListener(event -> choose(method)));
        reference.addActionListener(event -> confirm.requestFocusInWindow());       // Enter does not save a sale by itself
        newCustomer.addActionListener(event -> openNew());
        cancelNew.addActionListener(event -> closeNew());
        saveNew.addActionListener(event -> addNew());
        newName.addActionListener(event -> newPhone.requestFocusInWindow());
        newPhone.addActionListener(event -> addNew());
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { filter(); }
            @Override public void removeUpdate(DocumentEvent event) { filter(); }
            @Override public void changedUpdate(DocumentEvent event) { filter(); }
        });
        table.getSelectionModel().addListSelectionListener(event -> {
            int row = table.getSelectedRow();
            if (fillingTable || event.getValueIsAdjusting() || row < 0 || row >= visible.size()) return;
            selected = visible.get(row).customer().id();
            problem.setText("");
            update();
        });
    }

    /** Keeps a part at the top of its card, at its own height. */
    private static JPanel above(JComponent part) {
        JPanel holder = CatalogStyle.panel(new BorderLayout());
        holder.add(part, BorderLayout.NORTH);
        return holder;
    }

    private static JTextArea words(int size) {
        JTextArea area = new JTextArea(1, 20);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder());
        area.setForeground(CatalogStyle.INK);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
        return area;
    }

    private static <T extends JComponent> T named(T component, String name) {
        component.setName(name);
        return component;
    }

    private String t(String key, Object... arguments) {
        String pattern = messages.getString(key);
        return arguments.length == 0 ? pattern : new MessageFormat(pattern, locale).format(arguments);
    }

    private final class CustomersModel extends AbstractTableModel {
        @Override public int getRowCount() { return visible.size(); }
        @Override public int getColumnCount() { return 2; }
        @Override public String getColumnName(int column) { return t(column == 0 ? "sales.pay.credit.customer" : "sales.pay.credit.debt"); }
        @Override public Object getValueAt(int row, int column) {
            return column == 0 ? visible.get(row).customer().name() : money.format(visible.get(row).debt());
        }
    }
}

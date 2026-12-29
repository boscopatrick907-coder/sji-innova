package cm.sji.innova.desktop.customers;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.customer.CustomerHistoryEntry;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import cm.sji.innova.desktop.shell.Messages;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/** Customer balances, account history, and customer details for the signed-in shop. */
public final class CustomersPanel extends JPanel {
    private enum View { LIST, DETAIL, CREATE, EDIT }
    private static final String FORM_PAGE = "customer-form";

    private record CustomerRow(Customer customer, long balance) { }
    private record CustomerListSnapshot(List<CustomerRow> rows, long totalOwed) { }
    private record CustomerSnapshot(Customer customer, long balance, List<CustomerHistoryEntry> history) { }

    private final CustomerService customers;
    private final UUID shopId;
    private final UUID deviceId;
    private final UUID performedBy;
    private final PendingRepaymentStore pendingRepaymentStore;
    private final boolean canEdit;
    private final Messages messages;
    private final Locale locale;
    private final NumberFormat money;
    private final JPanel pages = new JPanel(new CardLayout());
    private final CompletableFuture<Void> initialLoad = new CompletableFuture<>();
    private CompletableFuture<Void> listLoad = initialLoad;
    private CompletableFuture<Void> detailLoad = CompletableFuture.completedFuture(null);
    private CompletableFuture<Void> formSave = CompletableFuture.completedFuture(null);
    private long listLoadSequence;
    private long detailLoadSequence;
    private List<CustomerRow> customerRows = List.of();
    private List<CustomerRow> visibleRows = List.of();
    private Customer selectedCustomer;
    private Customer editingCustomer;
    private View view = View.LIST;
    private boolean hasLoadedCustomers;
    private boolean saving;

    private JTextField searchField;
    private JTable customerTable;
    private DefaultTableModel customerModel;
    private JPanel customerRowsHost;
    private CardLayout customerRowsCards;
    private JLabel customerEmptyLabel;
    private JLabel totalOwed;
    private JLabel listMessage;
    private FeedbackStrip listFeedback;
    private JButton listRetry;
    private JButton addButton;
    private JButton openButton;
    private JButton resumePendingRepaymentButton;

    private JLabel detailName;
    private JLabel detailPhone;
    private JLabel detailBalance;
    private JTable historyTable;
    private DefaultTableModel historyModel;
    private JPanel historyHost;
    private CardLayout historyCards;
    private JLabel historyEmptyLabel;
    private JLabel detailMessage;
    private FeedbackStrip detailFeedback;
    private JButton historyRetry;
    private JButton editButton;
    private JButton backToListButton;
    private CustomerRepaymentPanel repaymentPanel;
    private boolean showingPendingNotice;

    private JTextField nameField;
    private JTextField phoneField;
    private JLabel formMessage;
    private JLabel formTitleLabel;
    private FeedbackStrip formFeedback;
    private JButton saveButton;
    private JButton cancelButton;

    public CustomersPanel(CustomerService customers, UUID shopId, boolean canEdit, Messages messages) {
        this(customers, shopId, canEdit, null, null, null, messages);
    }

    public CustomersPanel(CustomerService customers, UUID shopId, boolean canEdit, UUID deviceId,
                          UUID performedBy, PendingRepaymentStore pendingRepaymentStore, Messages messages) {
        super(new BorderLayout());
        this.customers = Objects.requireNonNull(customers, "customers");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.deviceId = deviceId;
        this.performedBy = performedBy;
        this.pendingRepaymentStore = pendingRepaymentStore;
        this.canEdit = canEdit;
        this.messages = Objects.requireNonNull(messages, "messages");
        this.locale = messages.locale();
        this.money = NumberFormat.getIntegerInstance(locale);
        money.setGroupingUsed(true);
        setBackground(CatalogStyle.PAPER);
        pages.setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(22, 24, 24, 24));

        pages.add(buildListPage(), View.LIST.name());
        pages.add(buildDetailPage(), View.DETAIL.name());
        pages.add(buildFormPage(), FORM_PAGE);
        add(pages, BorderLayout.CENTER);
        showView(View.LIST);
        loadCustomers(true);
    }

    private JPanel buildListPage() {
        JPanel page = CatalogStyle.panel(new BorderLayout(0, 14));
        JPanel heading = CatalogStyle.panel(new BorderLayout(14, 0));
        heading.add(CatalogStyle.label(text("customers.title"), 28, true), BorderLayout.CENTER);
        addButton = CatalogStyle.button(text("customers.add"), true);
        addButton.setName("addCustomer");
        addButton.getAccessibleContext().setAccessibleName(text("customers.add"));
        addButton.addActionListener(event -> beginCreate());
        JPanel headingActions = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        resumePendingRepaymentButton = CatalogStyle.button(text("customers.repayment.resume"), false);
        resumePendingRepaymentButton.setName("resumePendingRepayment");
        resumePendingRepaymentButton.setVisible(false);
        resumePendingRepaymentButton.addActionListener(event -> openPendingRepaymentCustomer());
        headingActions.add(resumePendingRepaymentButton);
        headingActions.add(addButton);
        heading.add(headingActions, BorderLayout.EAST);
        page.add(heading, BorderLayout.NORTH);

        JPanel content = CatalogStyle.panel(new BorderLayout(0, 12));
        JPanel totalCard = CatalogStyle.surface(new BorderLayout(16, 0));
        JLabel totalCaption = CatalogStyle.label(text("customers.totalOwed"), 16, true);
        totalOwed = CatalogStyle.amountLabel(24);
        totalOwed.setName("totalOwed");
        totalOwed.getAccessibleContext().setAccessibleName(text("customers.totalOwed"));
        totalCard.add(totalCaption, BorderLayout.WEST);
        totalCard.add(totalOwed, BorderLayout.CENTER);
        content.add(totalCard, BorderLayout.NORTH);

        JPanel tableArea = CatalogStyle.panel(new BorderLayout(0, 9));
        JPanel searchRow = CatalogStyle.panel(new BorderLayout(12, 0));
        searchField = new JTextField();
        searchField.setName("customerSearch");
        searchField.getAccessibleContext().setAccessibleName(text("customers.search"));
        CatalogStyle.searchField(searchField, text("customers.search"));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { applySearch(); }
            @Override public void removeUpdate(DocumentEvent event) { applySearch(); }
            @Override public void changedUpdate(DocumentEvent event) { applySearch(); }
        });
        searchRow.add(searchField, BorderLayout.CENTER);
        JPanel actions = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        listRetry = CatalogStyle.button(text("customers.retry"), false);
        listRetry.setName("retryCustomers");
        listRetry.setVisible(false);
        listRetry.addActionListener(event -> loadCustomers(false));
        openButton = CatalogStyle.button(text("customers.open"), false);
        openButton.setName("openCustomer");
        openButton.setEnabled(false);
        openButton.addActionListener(event -> openSelectedCustomer());
        actions.add(listRetry);
        actions.add(openButton);
        searchRow.add(actions, BorderLayout.EAST);
        tableArea.add(searchRow, BorderLayout.NORTH);

        customerModel = new DefaultTableModel(new Object[0][3], new String[] {
                text("customers.column.name"), text("customers.column.phone"), text("customers.column.debt")
        }) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        customerTable = new JTable(customerModel);
        customerTable.setName("customersTable");
        customerTable.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        customerTable.setRowHeight(40);
        customerTable.getAccessibleContext().setAccessibleName(text("customers.openHint"));
        customerTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) openButton.setEnabled(customerTable.getSelectedRow() >= 0);
        });
        customerTable.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "openCustomer");
        customerTable.getActionMap().put("openCustomer", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { openSelectedCustomer(); }
        });
        customerTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && customerTable.rowAtPoint(event.getPoint()) >= 0) {
                    openSelectedCustomer();
                }
            }
        });
        CatalogStyle.alignColumns(customerTable, 2);
        JScrollPane tableScroll = CatalogStyle.tableScroll(customerTable);
        customerRowsCards = new CardLayout();
        customerRowsHost = new JPanel(customerRowsCards);
        customerRowsHost.setOpaque(false);
        customerRowsHost.add(tableScroll, "table");
        customerEmptyLabel = CatalogStyle.label("", 14, false);
        customerEmptyLabel.setHorizontalAlignment(SwingConstants.CENTER);
        customerEmptyLabel.setName("customerListState");
        JPanel empty = CatalogStyle.panel(new BorderLayout());
        empty.setBorder(BorderFactory.createEmptyBorder(22, 12, 22, 12));
        empty.add(customerEmptyLabel, BorderLayout.CENTER);
        customerRowsHost.add(empty, "empty");
        JPanel tableCard = CatalogStyle.surface(new BorderLayout(0, 10));
        tableCard.add(CatalogStyle.label(text("customers.listHeading"), 18, true), BorderLayout.NORTH);
        tableCard.add(customerRowsHost, BorderLayout.CENTER);
        tableArea.add(tableCard, BorderLayout.CENTER);
        content.add(tableArea, BorderLayout.CENTER);

        listMessage = new JLabel(" ");
        listFeedback = CatalogStyle.feedback(listMessage, FeedbackStrip.Tone.INFO);
        listFeedback.setName("customerListFeedback");
        listFeedback.setVisible(false);
        content.add(listFeedback, BorderLayout.SOUTH);
        page.add(content, BorderLayout.CENTER);
        return page;
    }

    private JPanel buildDetailPage() {
        JPanel page = CatalogStyle.panel(new BorderLayout(0, 14));
        JPanel heading = CatalogStyle.panel(new BorderLayout(12, 0));
        backToListButton = CatalogStyle.arrowButton(text("customers.back"), false, true);
        backToListButton.setName("customersBack");
        backToListButton.addActionListener(event -> returnToList());
        heading.add(backToListButton, BorderLayout.WEST);
        JPanel titleBox = CatalogStyle.panel(new BorderLayout(0, 4));
        detailName = CatalogStyle.label("", 25, true);
        detailName.setName("customerDetailName");
        detailPhone = CatalogStyle.label("", 14, false);
        detailPhone.setForeground(CatalogStyle.MUTED);
        detailPhone.setName("customerDetailPhone");
        titleBox.add(detailName, BorderLayout.NORTH);
        titleBox.add(detailPhone, BorderLayout.CENTER);
        heading.add(titleBox, BorderLayout.CENTER);
        editButton = CatalogStyle.button(text("customers.edit"), false);
        editButton.setName("editCustomer");
        editButton.setVisible(canEdit);
        editButton.addActionListener(event -> beginEdit());
        heading.add(editButton, BorderLayout.EAST);
        page.add(heading, BorderLayout.NORTH);

        JPanel body = CatalogStyle.panel(new BorderLayout(0, 12));
        JPanel balanceCard = CatalogStyle.surface(new BorderLayout(12, 0));
        balanceCard.add(CatalogStyle.label(text("customers.debt"), 16, true), BorderLayout.WEST);
        detailBalance = CatalogStyle.amountLabel(24);
        detailBalance.setName("customerDetailBalance");
        detailBalance.getAccessibleContext().setAccessibleName(text("customers.debt"));
        balanceCard.add(detailBalance, BorderLayout.CENTER);
        body.add(balanceCard, BorderLayout.NORTH);

        repaymentPanel = new CustomerRepaymentPanel(customers, shopId, deviceId, performedBy,
                pendingRepaymentStore, messages, this::refreshAfterRepayment,
                this::pendingRepaymentChanged, this::repaymentRecoveryBlockedChanged);
        JPanel detailSections = CatalogStyle.panel(new BorderLayout(0, 10));

        historyModel = new DefaultTableModel(new Object[0][5], new String[] {
                text("customers.history.column.date"), text("customers.history.column.activity"),
                text("customers.history.column.reference"), text("customers.history.column.amount"),
                text("customers.history.column.status")
        }) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        historyTable = new JTable(historyModel);
        historyTable.setName("customerHistoryTable");
        historyTable.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        historyTable.setRowHeight(40);
        historyTable.getAccessibleContext().setAccessibleName(text("customers.history.title"));
        CatalogStyle.alignColumns(historyTable, 3);
        historyTable.getColumnModel().getColumn(4).setCellRenderer((table, value, selected, focus, row, column) -> {
            String status = value == null ? "" : value.toString();
            if (status.isBlank()) {
                JLabel blank = new JLabel(" ");
                blank.setOpaque(true);
                blank.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
                return blank;
            }
            return CatalogStyle.badgeCell(table, status, CatalogStyle.BadgeTone.UNKNOWN,
                    selected, row, column, false);
        });
        JScrollPane historyScroll = CatalogStyle.tableScroll(historyTable);
        historyCards = new CardLayout();
        historyHost = new JPanel(historyCards);
        historyHost.setOpaque(false);
        historyHost.add(historyScroll, "table");
        historyEmptyLabel = CatalogStyle.label("", 14, false);
        historyEmptyLabel.setHorizontalAlignment(SwingConstants.CENTER);
        historyEmptyLabel.setName("customerHistoryState");
        JPanel historyEmpty = CatalogStyle.panel(new BorderLayout());
        historyEmpty.setBorder(BorderFactory.createEmptyBorder(22, 12, 22, 12));
        historyEmpty.add(historyEmptyLabel, BorderLayout.CENTER);
        historyHost.add(historyEmpty, "empty");
        JPanel historyCard = CatalogStyle.surface(new BorderLayout(0, 10));
        historyCard.add(CatalogStyle.label(text("customers.history.title"), 18, true), BorderLayout.NORTH);
        JPanel historyContent = CatalogStyle.panel(new BorderLayout(0, 8));
        historyContent.add(historyHost, BorderLayout.CENTER);
        detailMessage = new JLabel(" ");
        detailFeedback = CatalogStyle.feedback(detailMessage, FeedbackStrip.Tone.INFO);
        detailFeedback.setName("customerHistoryFeedback");
        detailFeedback.setVisible(false);
        historyRetry = CatalogStyle.button(text("customers.retry"), false);
        historyRetry.setName("retryCustomerHistory");
        historyRetry.setVisible(false);
        historyRetry.addActionListener(event -> {
            if (selectedCustomer != null) loadCustomerDetail(selectedCustomer.id());
        });
        JPanel historyFooter = CatalogStyle.panel(new BorderLayout(8, 0));
        historyFooter.add(detailFeedback, BorderLayout.CENTER);
        historyFooter.add(historyRetry, BorderLayout.EAST);
        historyContent.add(historyFooter, BorderLayout.SOUTH);
        historyCard.add(historyContent, BorderLayout.CENTER);
        detailSections.add(repaymentPanel, BorderLayout.NORTH);
        detailSections.add(historyCard, BorderLayout.CENTER);
        body.add(CatalogStyle.scrollContent(detailSections, 360), BorderLayout.CENTER);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JPanel buildFormPage() {
        JPanel page = CatalogStyle.panel(new BorderLayout(0, 14));
        JButton back = CatalogStyle.arrowButton(text("customers.back"), false, true);
        back.setName("customerFormBack");
        back.addActionListener(event -> cancelForm());
        JPanel backRow = CatalogStyle.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        backRow.add(back);
        page.add(backRow, BorderLayout.NORTH);

        JPanel form = CatalogStyle.surface(new GridBagLayout());
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.weightx = 1;
        row.fill = GridBagConstraints.HORIZONTAL;
        row.insets = new Insets(0, 0, 12, 0);
        formTitleLabel = CatalogStyle.label("", 22, true);
        formTitleLabel.setName("customerFormTitle");
        form.add(formTitleLabel, row);
        nameField = new JTextField();
        nameField.setName("customerName");
        phoneField = new JTextField();
        phoneField.setName("customerPhone");
        addFormField(form, row, text("customers.nameRequired"), nameField, 1);
        addFormField(form, row, text("customers.phoneOptional"), phoneField, 2);

        formMessage = new JLabel(" ");
        formMessage.setName("customerFormStatus");
        formFeedback = CatalogStyle.feedback(formMessage, FeedbackStrip.Tone.ERROR);
        formFeedback.setName("customerFormFeedback");
        formFeedback.setVisible(false);
        row.gridy = 3;
        row.insets = new Insets(0, 0, 12, 0);
        form.add(formFeedback, row);

        JPanel actions = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        cancelButton = CatalogStyle.button(text("customers.cancel"), false);
        cancelButton.setName("cancelCustomerForm");
        cancelButton.addActionListener(event -> cancelForm());
        saveButton = CatalogStyle.button(text("customers.save"), true);
        saveButton.setName("saveCustomer");
        saveButton.addActionListener(event -> saveCustomer());
        actions.add(cancelButton);
        actions.add(saveButton);
        row.gridy = 4;
        row.insets = new Insets(2, 0, 0, 0);
        form.add(actions, row);
        JPanel top = CatalogStyle.panel(new BorderLayout());
        top.add(CatalogStyle.widthLimited(form, 720), BorderLayout.NORTH);
        page.add(CatalogStyle.scrollContent(top, 300), BorderLayout.CENTER);
        return page;
    }

    private void addFormField(JPanel form, GridBagConstraints row, String label, JTextField field, int y) {
        JLabel caption = CatalogStyle.label(label, 14, true);
        caption.setLabelFor(field);
        field.getAccessibleContext().setAccessibleName(label);
        JPanel pair = CatalogStyle.panel(new BorderLayout(0, 6));
        pair.add(caption, BorderLayout.NORTH);
        pair.add(field, BorderLayout.CENTER);
        row.gridy = y;
        row.insets = new Insets(0, 0, 12, 0);
        form.add(pair, row);
    }

    private void loadCustomers(boolean firstLoad) {
        long sequence = ++listLoadSequence;
        CompletableFuture<Void> completion = firstLoad ? initialLoad : new CompletableFuture<>();
        listLoad = completion;
        hasLoadedCustomers = false;
        addButton.setEnabled(false);
        totalOwed.setText(text("customers.totalLoading"));
        listRetry.setVisible(false);
        setListMessage(text("customers.loading"), FeedbackStrip.Tone.INFO);
        showCustomerState(text("customers.loading"));
        new SwingWorker<CustomerListSnapshot, Void>() {
            @Override protected CustomerListSnapshot doInBackground() throws SQLException {
                List<CustomerRow> loaded = new ArrayList<>();
                long total = 0;
                for (Customer customer : customers.list(shopId)) {
                    long balance = customers.balance(shopId, customer.id());
                    total = Math.addExact(total, balance);
                    loaded.add(new CustomerRow(customer, balance));
                }
                loaded.sort(Comparator.comparingLong(CustomerRow::balance).reversed()
                        .thenComparing(row -> row.customer().name(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(row -> row.customer().id()));
                return new CustomerListSnapshot(List.copyOf(loaded), total);
            }

            @Override protected void done() {
                if (sequence != listLoadSequence) {
                    completion.complete(null);
                    return;
                }
                try {
                    CustomerListSnapshot snapshot = get();
                    customerRows = snapshot.rows();
                    hasLoadedCustomers = true;
                    addButton.setEnabled(true);
                    renderCustomers(snapshot.totalOwed());
                    setListMessage("", FeedbackStrip.Tone.INFO);
                    listRetry.setVisible(false);
                    completion.complete(null);
                    if (repaymentPanel != null) pendingRepaymentChanged(repaymentPanel.pendingRequest());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failListLoad(interrupted, completion);
                } catch (ExecutionException failure) {
                    failListLoad(rootCause(failure), completion);
                }
            }
        }.execute();
    }

    private void failListLoad(Throwable failure, CompletableFuture<Void> completion) {
        hasLoadedCustomers = false;
        totalOwed.setText(text("customers.totalUnavailable"));
        showCustomerState(text("customers.loadError"));
        setListMessage(text("customers.loadError"), FeedbackStrip.Tone.ERROR);
        listRetry.setVisible(true);
        completion.completeExceptionally(failure);
    }

    private void renderCustomers(long total) {
        totalOwed.setText(formatMoney(total));
        applySearch();
    }

    private void applySearch() {
        if (customerModel == null) return;
        String query = searchField.getText().strip().toLowerCase(Locale.ROOT);
        customerModel.setRowCount(0);
        visibleRows = customerRows.stream()
                .filter(row -> query.isEmpty()
                        || row.customer().name().toLowerCase(Locale.ROOT).contains(query)
                        || (row.customer().phone() != null
                            && row.customer().phone().toLowerCase(Locale.ROOT).contains(query)))
                .toList();
        for (CustomerRow row : visibleRows) {
            customerModel.addRow(new Object[] { row.customer().name(),
                    row.customer().phone() == null ? text("customers.noPhone") : row.customer().phone(),
                    formatMoney(row.balance()) });
        }
        openButton.setEnabled(false);
        if (!hasLoadedCustomers || visibleRows.isEmpty()) {
            String state = !hasLoadedCustomers ? text("customers.loading")
                    : query.isEmpty() ? text("customers.empty") : text("customers.noMatches");
            showCustomerState(state);
        } else {
            customerRowsCards.show(customerRowsHost, "table");
        }
    }

    private void showCustomerState(String message) {
        customerEmptyLabel.setText(message);
        customerRowsCards.show(customerRowsHost, "empty");
    }

    private void openSelectedCustomer() {
        int selected = customerTable.getSelectedRow();
        if (selected >= 0 && selected < visibleRows.size()) openCustomer(visibleRows.get(selected).customer());
    }

    private void openCustomer(Customer customer) {
        selectedCustomer = customer;
        view = View.DETAIL;
        detailName.setText(customer.name());
        detailPhone.setText(customer.phone() == null ? text("customers.noPhone") : customer.phone());
        if (editButton != null) editButton.setVisible(canEdit);
        ((CardLayout) pages.getLayout()).show(pages, View.DETAIL.name());
        loadCustomerDetail(customer.id());
    }

    private void loadCustomerDetail(UUID customerId) {
        loadCustomerDetail(customerId, false);
    }

    private void loadCustomerDetail(UUID customerId, boolean showSavedFeedback) {
        long sequence = ++detailLoadSequence;
        CompletableFuture<Void> completion = new CompletableFuture<>();
        detailLoad = completion;
        detailBalance.setText(text("customers.totalLoading"));
        historyRetry.setVisible(false);
        setDetailMessage(text("customers.history.loading"), FeedbackStrip.Tone.INFO);
        showHistoryState(text("customers.history.loading"));
        new SwingWorker<CustomerSnapshot, Void>() {
            @Override protected CustomerSnapshot doInBackground() throws SQLException {
                Customer current = customers.find(shopId, customerId)
                        .orElseThrow(() -> new IllegalStateException("Customer no longer exists in this shop"));
                long balance = customers.balance(shopId, customerId);
                List<CustomerHistoryEntry> history = customers.history(shopId, customerId);
                return new CustomerSnapshot(current, balance, history);
            }

            @Override protected void done() {
                if (sequence != detailLoadSequence || view != View.DETAIL
                        || selectedCustomer == null || !selectedCustomer.id().equals(customerId)) {
                    completion.complete(null);
                    return;
                }
                try {
                    CustomerSnapshot snapshot = get();
                    selectedCustomer = snapshot.customer();
                    detailName.setText(snapshot.customer().name());
                    detailPhone.setText(snapshot.customer().phone() == null
                            ? text("customers.noPhone") : snapshot.customer().phone());
                    detailBalance.setText(formatMoney(snapshot.balance()));
                    renderHistory(snapshot.history());
                    setDetailMessage(showSavedFeedback ? text("customers.saved") : "",
                            showSavedFeedback ? FeedbackStrip.Tone.SUCCESS : FeedbackStrip.Tone.INFO);
                    repaymentPanel.showCustomer(snapshot.customer(), snapshot.balance());
                    completion.complete(null);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failDetailLoad(interrupted, completion);
                } catch (ExecutionException failure) {
                    failDetailLoad(rootCause(failure), completion);
                }
            }
        }.execute();
    }

    private void renderHistory(List<CustomerHistoryEntry> history) {
        historyModel.setRowCount(0);
        if (history.isEmpty()) {
            showHistoryState(text("customers.history.empty"));
            return;
        }
        for (CustomerHistoryEntry entry : history) {
            String activity = entry.kind() == CustomerHistoryEntry.Kind.CREDIT_SALE
                    ? text("customers.history.creditSale")
                    : text(entry.method() == PaymentMethod.MOMO
                            ? "customers.history.repaymentMomo" : "customers.history.repaymentCash");
            String reference = entry.kind() == CustomerHistoryEntry.Kind.CREDIT_SALE
                    ? entry.receiptNumber() : entry.reference();
            historyModel.addRow(new Object[] {
                    CatalogStyle.localDateTime(entry.createdAt(), locale), activity,
                    reference == null ? "" : reference,
                    (entry.kind() == CustomerHistoryEntry.Kind.REPAYMENT ? "−" : "+") + formatMoney(entry.amount()),
                    entry.cancelled() ? text("customers.history.cancelled") : ""
            });
        }
        historyCards.show(historyHost, "table");
    }

    private void failDetailLoad(Throwable failure, CompletableFuture<Void> completion) {
        showHistoryState(text("customers.history.loadError"));
        setDetailMessage(text("customers.history.loadError"), FeedbackStrip.Tone.ERROR);
        historyRetry.setVisible(true);
        completion.completeExceptionally(failure);
    }

    private void showHistoryState(String message) {
        historyEmptyLabel.setText(message);
        historyCards.show(historyHost, "empty");
    }

    private void beginCreate() {
        editingCustomer = null;
        nameField.setText("");
        phoneField.setText("");
        setFormMessage("", FeedbackStrip.Tone.ERROR);
        setFormBusy(false);
        formTitleLabel.setText(text("customers.addTitle"));
        view = View.CREATE;
        ((CardLayout) pages.getLayout()).show(pages, FORM_PAGE);
        nameField.requestFocusInWindow();
    }

    private void beginEdit() {
        if (!canEdit || selectedCustomer == null || repaymentPanel != null && repaymentPanel.hasOpenWork()) return;
        editingCustomer = selectedCustomer;
        nameField.setText(editingCustomer.name());
        phoneField.setText(editingCustomer.phone() == null ? "" : editingCustomer.phone());
        setFormMessage("", FeedbackStrip.Tone.ERROR);
        setFormBusy(false);
        formTitleLabel.setText(text("customers.editTitle"));
        view = View.EDIT;
        ((CardLayout) pages.getLayout()).show(pages, FORM_PAGE);
        nameField.requestFocusInWindow();
    }

    private void cancelForm() {
        if (saving) return;
        if (view == View.EDIT && selectedCustomer != null) {
            view = View.DETAIL;
            ((CardLayout) pages.getLayout()).show(pages, View.DETAIL.name());
        } else {
            view = View.LIST;
            ((CardLayout) pages.getLayout()).show(pages, View.LIST.name());
        }
        editingCustomer = null;
    }

    private void saveCustomer() {
        if (saving) return;
        String name = nameField.getText().strip();
        String phone = phoneField.getText().strip();
        if (name.isEmpty()) {
            setFormMessage(text("customers.error.nameRequired"), FeedbackStrip.Tone.ERROR);
            nameField.requestFocusInWindow();
            return;
        }
        Customer original = editingCustomer;
        String optionalPhone = phone.isEmpty() ? null : phone;
        saving = true;
        setFormBusy(true);
        setFormMessage(text("customers.saving"), FeedbackStrip.Tone.INFO);
        CompletableFuture<Void> completion = new CompletableFuture<>();
        formSave = completion;
        new SwingWorker<Customer, Void>() {
            @Override protected Customer doInBackground() throws SQLException {
                return original == null
                        ? customers.create(shopId, name, optionalPhone)
                        : customers.edit(original, name, optionalPhone);
            }

            @Override protected void done() {
                saving = false;
                setFormBusy(false);
                try {
                    Customer saved = get();
                    // Invalidate any list read that started before this write.
                    listLoadSequence++;
                    editingCustomer = null;
                    if (original == null) {
                        List<CustomerRow> updated = new ArrayList<>(customerRows);
                        updated.add(new CustomerRow(saved, 0));
                        updated.sort(customerOrder());
                        customerRows = List.copyOf(updated);
                        hasLoadedCustomers = true;
                        long total = 0;
                        for (CustomerRow row : customerRows) total = Math.addExact(total, row.balance());
                        renderCustomers(total);
                        view = View.LIST;
                        ((CardLayout) pages.getLayout()).show(pages, View.LIST.name());
                        setListMessage(text("customers.saved"), FeedbackStrip.Tone.SUCCESS);
                        completion.complete(null);
                    } else {
                        replaceCustomer(saved);
                        selectedCustomer = saved;
                        view = View.DETAIL;
                        ((CardLayout) pages.getLayout()).show(pages, View.DETAIL.name());
                        loadCustomerDetail(saved.id(), true);
                        completion.complete(null);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failSave(interrupted, completion);
                } catch (ExecutionException failure) {
                    failSave(rootCause(failure), completion);
                }
            }
        }.execute();
    }

    private Comparator<CustomerRow> customerOrder() {
        return Comparator.comparingLong(CustomerRow::balance).reversed()
                .thenComparing(row -> row.customer().name(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(row -> row.customer().id());
    }

    private void replaceCustomer(Customer saved) {
        List<CustomerRow> updated = new ArrayList<>();
        boolean replaced = false;
        for (CustomerRow row : customerRows) {
            if (row.customer().id().equals(saved.id())) {
                updated.add(new CustomerRow(saved, row.balance()));
                replaced = true;
            } else updated.add(row);
        }
        if (!replaced) updated.add(new CustomerRow(saved, 0));
        updated.sort(customerOrder());
        customerRows = List.copyOf(updated);
        long total = 0;
        for (CustomerRow row : customerRows) total = Math.addExact(total, row.balance());
        renderCustomers(total);
    }

    private void failSave(Throwable failure, CompletableFuture<Void> completion) {
        setFormMessage(failure instanceof IllegalArgumentException
                ? text("customers.error.invalid") : text("customers.error.save"), FeedbackStrip.Tone.ERROR);
        completion.completeExceptionally(failure);
    }

    private void returnToList() {
        if (saving || repaymentPanel != null && repaymentPanel.hasOpenWork()) return;
        if (repaymentPanel != null) repaymentPanel.clearReviewIfUnconfirmed();
        selectedCustomer = null;
        view = View.LIST;
        ((CardLayout) pages.getLayout()).show(pages, View.LIST.name());
        loadCustomers(false);
    }

    /** Reload the visible customer data when the user returns to this screen. */
    public void reloadIfBrowsing() {
        if (view == View.LIST) loadCustomers(false);
        else if (view == View.DETAIL && selectedCustomer != null) loadCustomerDetail(selectedCustomer.id());
    }

    public CompletionStage<Void> initialLoadCompletion() { return initialLoad; }
    CompletionStage<Void> loadCompletion() { return listLoad; }
    CompletionStage<Void> detailLoadCompletion() { return detailLoad; }
    CompletionStage<Void> saveCompletion() { return formSave; }
    public boolean hasOpenWork() {
        return saving || view == View.CREATE || view == View.EDIT
                || repaymentPanel != null && repaymentPanel.hasOpenWork();
    }
    JTextField searchField() { return searchField; }
    JLabel totalOwedLabel() { return totalOwed; }
    JLabel customerListStateLabel() { return customerEmptyLabel; }
    JLabel listStatusLabel() { return listMessage; }
    JLabel formStatusLabel() { return formMessage; }
    JLabel detailStatusLabel() { return detailMessage; }
    JLabel customerNameLabel() { return detailName; }
    JLabel customerBalanceLabel() { return detailBalance; }
    JTextField customerNameField() { return nameField; }
    JTextField customerPhoneField() { return phoneField; }
    JButton backToListButton() { return backToListButton; }
    JTable customerTable() { return customerTable; }
    JTable historyTable() { return historyTable; }
    JButton addButton() { return addButton; }
    JButton saveButton() { return saveButton; }
    JButton editCustomerButton() { return editButton; }
    JButton resumePendingRepaymentButton() { return resumePendingRepaymentButton; }
    CustomerRepaymentPanel repaymentPanel() { return repaymentPanel; }

    private void refreshAfterRepayment() {
        loadCustomers(false);
        if (view == View.DETAIL && selectedCustomer != null) loadCustomerDetail(selectedCustomer.id());
    }

    private void pendingRepaymentChanged(PendingRepayment pending) {
        if (resumePendingRepaymentButton == null) return;
        resumePendingRepaymentButton.setVisible(pending != null);
        resumePendingRepaymentButton.setEnabled(pending != null && hasLoadedCustomers);
        if (pending != null && hasLoadedCustomers && view == View.LIST) {
            showingPendingNotice = true;
            setListMessage(text("customers.repayment.pendingInList"), FeedbackStrip.Tone.WARNING);
        } else if (repaymentPanel != null && repaymentPanel.isRecoveryBlocked() && hasLoadedCustomers && view == View.LIST) {
            showingPendingNotice = true;
            setListMessage(text("customers.repayment.recoveryError"), FeedbackStrip.Tone.ERROR);
        } else if (pending == null && showingPendingNotice) {
            showingPendingNotice = false;
            setListMessage("", FeedbackStrip.Tone.INFO);
        }
    }

    private void repaymentRecoveryBlockedChanged(boolean blocked) {
        if (blocked && hasLoadedCustomers && view == View.LIST) {
            showingPendingNotice = true;
            setListMessage(text("customers.repayment.recoveryError"), FeedbackStrip.Tone.ERROR);
        } else if (!blocked && repaymentPanel != null && repaymentPanel.pendingRequest() == null && showingPendingNotice) {
            showingPendingNotice = false;
            setListMessage("", FeedbackStrip.Tone.INFO);
        }
    }

    private void openPendingRepaymentCustomer() {
        PendingRepayment pending = repaymentPanel.pendingRequest();
        if (pending == null) return;
        customerRows.stream().map(CustomerRow::customer)
                .filter(customer -> customer.id().equals(pending.customerId()))
                .findFirst().ifPresentOrElse(this::openCustomer,
                        () -> setListMessage(text("customers.repayment.customerMissing"), FeedbackStrip.Tone.ERROR));
    }

    private void setListMessage(String value, FeedbackStrip.Tone tone) {
        listMessage.setText(value == null || value.isBlank() ? " " : value);
        listFeedback.setTone(tone);
        listFeedback.setVisible(value != null && !value.isBlank());
    }

    private void setDetailMessage(String value, FeedbackStrip.Tone tone) {
        detailMessage.setText(value == null || value.isBlank() ? " " : value);
        detailFeedback.setTone(tone);
        detailFeedback.setVisible(value != null && !value.isBlank());
    }

    private void setFormMessage(String value, FeedbackStrip.Tone tone) {
        formMessage.setText(value == null || value.isBlank() ? " " : value);
        formFeedback.setTone(tone);
        formFeedback.setVisible(value != null && !value.isBlank());
    }

    private void setFormBusy(boolean busy) {
        nameField.setEnabled(!busy);
        phoneField.setEnabled(!busy);
        saveButton.setEnabled(!busy);
        cancelButton.setEnabled(!busy);
    }

    private String formatMoney(long amount) { return money.format(amount) + " FCFA"; }
    private String text(String key) { return messages.get(key); }

    private void showView(View next) {
        view = next;
        ((CardLayout) pages.getLayout()).show(pages,
                next == View.CREATE || next == View.EDIT ? FORM_PAGE : next.name());
    }

    private static Throwable rootCause(ExecutionException failure) {
        return failure.getCause() == null ? failure : failure.getCause();
    }
}

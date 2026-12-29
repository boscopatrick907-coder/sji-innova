package cm.sji.innova.desktop.suppliers;

import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.supplier.Purchase;
import cm.sji.innova.core.supplier.Supplier;
import cm.sji.innova.core.supplier.SupplierService;
import cm.sji.innova.core.supplier.SupplierSummary;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import cm.sji.innova.desktop.sales.Quantities;
import cm.sji.innova.desktop.shell.Messages;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

/** The owner's suppliers, and what was bought from each of them. A purchase adds its products to the stock. */
public final class SuppliersPanel extends JPanel {
    private static final Logger LOG = Logger.getLogger(SuppliersPanel.class.getName());

    private enum View { LIST, DETAIL, SUPPLIER_FORM, PURCHASE }

    private final SupplierService suppliers;
    private final UUID shopId;
    private final Messages messages;
    private final NumberFormat money;
    private final CardLayout cards = new CardLayout();
    private final JPanel pages = new JPanel(cards);
    private final PurchaseForm purchaseForm;
    private View view = View.LIST;
    private CompletableFuture<Void> work = CompletableFuture.completedFuture(null);
    private long reading;

    private List<SupplierSummary> found = List.of();
    private DefaultTableModel supplierModel;
    private JTable supplierTable;
    private JButton open;
    private final Notice listNotice = new Notice("suppliersMessage");

    private Supplier selected;
    private final JLabel detailName = CatalogStyle.label("", 25, true);
    private final JLabel detailPhone = CatalogStyle.label("", 14, false);
    private DefaultTableModel purchaseModel;
    private final Notice detailNotice = new Notice("supplierMessage");

    private Supplier editing;
    private boolean saving;
    private final JLabel formTitle = CatalogStyle.label("", 22, true);
    private final JTextField name = new JTextField();
    private final JTextField phone = new JTextField();
    private JButton save;
    private final Notice formNotice = new Notice("supplierFormMessage");

    public SuppliersPanel(SupplierService suppliers, ProductService products, UUID shopId, UUID deviceId, Messages messages) {
        super(new BorderLayout());
        this.suppliers = Objects.requireNonNull(suppliers, "suppliers");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.messages = Objects.requireNonNull(messages, "messages");
        money = NumberFormat.getIntegerInstance(messages.locale());
        purchaseForm = new PurchaseForm(suppliers, products, shopId, deviceId, messages,
                () -> openSupplier(selected, messages.get("suppliers.purchase.saved")), () -> show(View.DETAIL));
        setBackground(CatalogStyle.PAPER);
        setBorder(BorderFactory.createEmptyBorder(22, 24, 24, 24));
        pages.setOpaque(false);
        pages.add(listPage(), View.LIST.name());
        pages.add(detailPage(), View.DETAIL.name());
        pages.add(formPage(), View.SUPPLIER_FORM.name());
        pages.add(purchaseForm, View.PURCHASE.name());
        add(pages, BorderLayout.CENTER);
        loadList("");
    }

    // ----- The list -----

    private JPanel listPage() {
        JPanel page = CatalogStyle.panel(new BorderLayout(0, 14));
        JPanel heading = CatalogStyle.panel(new BorderLayout(14, 0));
        heading.add(CatalogStyle.label(messages.get("suppliers.title"), 28, true), BorderLayout.CENTER);
        JPanel buttons = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        open = button("suppliers.open", "openSupplier", false);
        open.setEnabled(false);
        open.addActionListener(event -> openSelected());
        JButton add = button("suppliers.add", "addSupplier", true);
        add.addActionListener(event -> openForm(null));
        buttons.add(open);
        buttons.add(add);
        heading.add(buttons, BorderLayout.EAST);
        page.add(heading, BorderLayout.NORTH);

        supplierModel = readOnly("suppliers.column.name", "suppliers.column.phone", "suppliers.column.last", "suppliers.column.bought");
        supplierTable = table(supplierModel, "suppliersTable", "suppliers.title");
        supplierTable.getSelectionModel().addListSelectionListener(event -> open.setEnabled(supplierTable.getSelectedRow() >= 0));
        supplierTable.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "openSupplier");
        supplierTable.getActionMap().put("openSupplier", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { openSelected(); }
        });
        supplierTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && supplierTable.rowAtPoint(event.getPoint()) >= 0) openSelected();
            }
        });
        page.add(CatalogStyle.tableCard(messages.get("suppliers.list"), supplierTable, messages.get("suppliers.empty")), BorderLayout.CENTER);
        CatalogStyle.alignColumns(supplierTable, 3);
        page.add(listNotice.strip, BorderLayout.SOUTH);
        return page;
    }

    private void loadList(String success) {
        long current = ++reading;
        work = Background.run(() -> suppliers.list(shopId), read -> {
            if (current != reading) return;
            found = read;
            supplierModel.setRowCount(0);
            for (SupplierSummary one : read) {
                supplierModel.addRow(new Object[] {one.supplier().name(), phone(one.supplier()),
                        one.lastPurchase() == null ? "—" : CatalogStyle.localDateTime(one.lastPurchase(), messages.locale()),
                        money.format(one.totalBought())});
            }
            listNotice.say(success, FeedbackStrip.Tone.SUCCESS);
        }, failure -> {
            LOG.log(Level.WARNING, "The suppliers could not be read", failure);
            if (current == reading) listNotice.say(messages.get("suppliers.error.load"), FeedbackStrip.Tone.ERROR);
        });
    }

    private void openSelected() {
        int row = supplierTable.getSelectedRow();
        if (row >= 0 && row < found.size()) openSupplier(found.get(row).supplier(), "");
    }

    // ----- One supplier -----

    private JPanel detailPage() {
        JPanel page = CatalogStyle.panel(new BorderLayout(0, 14));
        JPanel heading = CatalogStyle.panel(new BorderLayout(12, 0));
        JButton back = CatalogStyle.arrowButton(messages.get("suppliers.back"), false, true);
        back.setName("suppliersBack");
        back.addActionListener(event -> { show(View.LIST); loadList(""); });
        heading.add(back, BorderLayout.WEST);
        detailName.setName("supplierName");
        detailPhone.setForeground(CatalogStyle.MUTED);
        JPanel who = CatalogStyle.panel(new BorderLayout(0, 4));
        who.add(detailName, BorderLayout.NORTH);
        who.add(detailPhone, BorderLayout.CENTER);
        heading.add(who, BorderLayout.CENTER);
        JPanel buttons = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton edit = button("suppliers.edit", "editSupplier", false);
        edit.addActionListener(event -> openForm(selected));
        JButton buy = button("suppliers.purchase.new", "newPurchase", true);
        buy.addActionListener(event -> { purchaseForm.open(selected); show(View.PURCHASE); });
        buttons.add(edit);
        buttons.add(buy);
        heading.add(buttons, BorderLayout.EAST);
        page.add(heading, BorderLayout.NORTH);

        purchaseModel = readOnly("suppliers.column.date", "suppliers.purchase.reference", "suppliers.purchase.product",
                "suppliers.purchase.quantity", "suppliers.purchase.cost", "suppliers.column.amount");
        JTable purchases = table(purchaseModel, "supplierPurchases", "suppliers.purchases");
        page.add(CatalogStyle.tableCard(messages.get("suppliers.purchases"), purchases, messages.get("suppliers.purchases.empty")),
                BorderLayout.CENTER);
        CatalogStyle.alignColumns(purchases, 3, 4, 5);
        int[] widths = {130, 110, 220, 90, 130, 120};
        for (int i = 0; i < widths.length; i++) purchases.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        page.add(detailNotice.strip, BorderLayout.SOUTH);
        return page;
    }

    private void openSupplier(Supplier supplier, String success) {
        selected = supplier;
        detailName.setText(supplier.name());
        detailPhone.setText(phone(supplier));
        purchaseModel.setRowCount(0);
        detailNotice.say("", FeedbackStrip.Tone.INFO);
        show(View.DETAIL);
        long current = ++reading;
        work = Background.run(() -> suppliers.purchases(shopId, supplier.id()), read -> {
            if (current != reading) return;
            for (Purchase purchase : read) {
                for (Purchase.Item item : purchase.items()) {
                    purchaseModel.addRow(new Object[] {CatalogStyle.localDateTime(purchase.createdAt(), messages.locale()),
                            purchase.reference() == null ? "—" : purchase.reference(), item.productName(),
                            quantity(item.quantityMilli(), item.unit(), messages), money.format(item.unitCost()),
                            money.format(item.subtotal())});
                }
            }
            detailNotice.say(success, FeedbackStrip.Tone.SUCCESS);
        }, failure -> {
            LOG.log(Level.WARNING, "The purchases could not be read", failure);
            if (current == reading) detailNotice.say(messages.get("suppliers.error.load"), FeedbackStrip.Tone.ERROR);
        });
    }

    // ----- Adding or editing a supplier -----

    private JPanel formPage() {
        JPanel form = CatalogStyle.surface(new GridBagLayout());
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.weightx = 1;
        row.fill = GridBagConstraints.HORIZONTAL;
        row.insets = new Insets(0, 0, 12, 0);
        formTitle.setName("supplierFormTitle");
        form.add(formTitle, row);
        name.setName("supplierNameField");
        phone.setName("supplierPhoneField");
        form.add(captioned("customers.nameRequired", name), row);
        form.add(captioned("customers.phoneOptional", phone), row);
        form.add(formNotice.strip, row);
        JPanel buttons = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = button("customers.cancel", "cancelSupplier", false);
        cancel.addActionListener(event -> { if (!saving) show(editing == null ? View.LIST : View.DETAIL); });
        save = button("suppliers.save", "saveSupplier", true);
        save.addActionListener(event -> saveSupplier());
        name.addActionListener(event -> phone.requestFocusInWindow());
        phone.addActionListener(event -> saveSupplier());
        buttons.add(cancel);
        buttons.add(save);
        row.insets = new Insets(2, 0, 0, 0);
        form.add(buttons, row);
        JPanel top = CatalogStyle.panel(new BorderLayout());
        top.add(CatalogStyle.widthLimited(form, 720), BorderLayout.NORTH);
        return top;
    }

    private void openForm(Supplier supplier) {
        editing = supplier;
        formTitle.setText(messages.get(supplier == null ? "suppliers.add" : "suppliers.edit"));
        name.setText(supplier == null ? "" : supplier.name());
        phone.setText(supplier == null || supplier.phone() == null ? "" : supplier.phone());
        formNotice.say("", FeedbackStrip.Tone.INFO);
        show(View.SUPPLIER_FORM);
        name.requestFocusInWindow();
    }

    private void saveSupplier() {
        if (saving) return;
        if (name.getText().isBlank()) {
            formNotice.say(messages.get("suppliers.error.name"), FeedbackStrip.Tone.ERROR);
            name.requestFocusInWindow();
            return;
        }
        saving = true;
        save.setEnabled(false);
        Supplier original = editing;
        String typedName = name.getText();
        String typedPhone = phone.getText();
        work = Background.run(() -> original == null ? suppliers.create(shopId, typedName, typedPhone)
                : suppliers.edit(original, typedName, typedPhone), saved -> {
            saving = false;
            save.setEnabled(true);
            openSupplier(saved, messages.get("suppliers.saved"));
        }, failure -> {
            LOG.log(Level.WARNING, "The supplier could not be saved", failure);
            saving = false;
            save.setEnabled(true);
            formNotice.say(messages.get("suppliers.error.save"), FeedbackStrip.Tone.ERROR);
        });
    }

    // ----- Shared -----

    /** Reads again when the owner comes back to this page, unless something is being typed. */
    public void reloadIfBrowsing() {
        if (view == View.LIST) loadList("");
        else if (view == View.DETAIL) openSupplier(selected, "");
    }

    public boolean hasOpenWork() {
        return saving || purchaseForm.isSaving() || view == View.SUPPLIER_FORM || view == View.PURCHASE;
    }

    /** What is running in the background now; for tests. */
    CompletableFuture<Void> work() { return view == View.PURCHASE ? purchaseForm.work() : work; }

    private void show(View next) {
        view = next;
        cards.show(pages, next.name());
    }

    static String quantity(long milli, String unit, Messages messages) {
        String shown = "kg".equals(unit) ? "kg" : messages.get("unit." + unit).toLowerCase(messages.locale());
        return Quantities.format(milli, messages.locale()) + " " + shown;
    }

    private String phone(Supplier supplier) {
        return supplier.phone() == null ? messages.get("customers.noPhone") : supplier.phone();
    }

    private JButton button(String key, String buttonName, boolean primary) {
        JButton button = CatalogStyle.button(messages.get(key), primary);
        button.setName(buttonName);
        return button;
    }

    private DefaultTableModel readOnly(String... keys) {
        Object[] columns = new Object[keys.length];
        for (int i = 0; i < keys.length; i++) columns[i] = messages.get(keys[i]);
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    private JTable table(DefaultTableModel model, String tableName, String key) {
        JTable table = new JTable(model);
        table.setName(tableName);
        table.setRowHeight(40);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getAccessibleContext().setAccessibleName(messages.get(key));
        return table;
    }

    private JPanel captioned(String key, JTextField field) {
        JLabel caption = CatalogStyle.label(messages.get(key), 14, true);
        caption.setLabelFor(field);
        field.getAccessibleContext().setAccessibleName(messages.get(key));
        JPanel pair = CatalogStyle.panel(new BorderLayout(0, 6));
        pair.add(caption, BorderLayout.NORTH);
        pair.add(field, BorderLayout.CENTER);
        return pair;
    }

    /** One message under a page; it takes no room when there is nothing to say. */
    private static final class Notice {
        private final JLabel text = new JLabel(" ");
        private final FeedbackStrip strip = CatalogStyle.feedback(text, FeedbackStrip.Tone.INFO);

        Notice(String name) {
            text.setName(name);
            strip.setVisible(false);
        }

        void say(String message, FeedbackStrip.Tone tone) {
            text.setText(message.isBlank() ? " " : message);
            strip.setTone(tone);
            strip.setVisible(!message.isBlank());
        }
    }
}

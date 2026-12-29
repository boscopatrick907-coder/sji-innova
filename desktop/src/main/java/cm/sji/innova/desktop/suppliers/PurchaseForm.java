package cm.sji.innova.desktop.suppliers;

import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.supplier.PurchaseLine;
import cm.sji.innova.core.supplier.Supplier;
import cm.sji.innova.core.supplier.SupplierService;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import cm.sji.innova.desktop.sales.Quantities;
import cm.sji.innova.desktop.shell.Messages;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

/** What a supplier delivered: products, quantities and buying prices. Nothing is saved before the last button. */
final class PurchaseForm extends JPanel {
    private static final Logger LOG = Logger.getLogger(PurchaseForm.class.getName());
    private static final int LONGEST_PRICE = 12;

    private record Line(Product product, PurchaseLine bought) { }

    private final SupplierService suppliers;
    private final ProductService products;
    private final UUID shopId;
    private final UUID deviceId;
    private final Messages messages;
    private final NumberFormat money;
    private final Runnable onSaved;

    private final JLabel title = CatalogStyle.label("", 22, true);
    private final JTextField reference = field("purchaseReference", 9);
    private final JComboBox<Product> product = new JComboBox<>();
    private final JTextField quantity = field("purchaseQuantity", 7);
    private final JTextField cost = field("purchaseCost", 9);
    private final JButton add;
    private final JButton remove;
    private final JButton cancel;
    private final JButton save;
    private final DefaultTableModel model;
    private final JTable table;
    private final JLabel total = CatalogStyle.amountLabel(24);
    private final JLabel message = new JLabel(" ");
    private final FeedbackStrip feedback = CatalogStyle.feedback(message, FeedbackStrip.Tone.ERROR);

    private final List<Line> lines = new ArrayList<>();
    private Supplier supplier;
    /** Kept until the purchase is saved: trying again can then never save it, or add the stock, twice. */
    private UUID operationId;
    private boolean saving;
    private long opening;
    private CompletableFuture<Void> work = CompletableFuture.completedFuture(null);

    PurchaseForm(SupplierService suppliers, ProductService products, UUID shopId, UUID deviceId, Messages messages,
                 Runnable onSaved, Runnable onCancel) {
        super(new BorderLayout(0, 14));
        this.suppliers = suppliers;
        this.products = products;
        this.shopId = shopId;
        this.deviceId = deviceId;
        this.messages = messages;
        this.onSaved = onSaved;
        money = NumberFormat.getIntegerInstance(messages.locale());
        setOpaque(false);

        add = button("suppliers.purchase.add", "addPurchaseLine", false);
        remove = button("suppliers.purchase.remove", "removePurchaseLine", false);
        cancel = button("customers.cancel", "cancelPurchase", false);
        save = button("suppliers.purchase.save", "savePurchase", true);
        add.addActionListener(event -> addLine());
        quantity.addActionListener(event -> addLine());
        cost.addActionListener(event -> addLine());
        remove.addActionListener(event -> removeLine());
        cancel.addActionListener(event -> { if (!saving) onCancel.run(); });
        save.addActionListener(event -> save());

        title.setName("purchaseTitle");
        JPanel heading = CatalogStyle.panel(new BorderLayout());
        heading.add(title, BorderLayout.CENTER);
        add(heading, BorderLayout.NORTH);

        product.setName("purchaseProduct");
        product.setPreferredSize(new java.awt.Dimension(200, product.getPreferredSize().height));
        product.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focus) {
                String shown = value instanceof Product p ? p.name() + "  (" + p.reference() + ")" : " ";
                return super.getListCellRendererComponent(list, shown, index, selected, focus);
            }
        });
        product.addActionListener(event -> suggestCost());

        JPanel entry = CatalogStyle.surface(new GridBagLayout());
        GridBagConstraints at = new GridBagConstraints();
        at.fill = GridBagConstraints.HORIZONTAL;
        at.anchor = GridBagConstraints.SOUTH;
        at.insets = new Insets(0, 0, 0, 10);
        at.weightx = 0.3;
        entry.add(captioned("suppliers.purchase.reference", reference), at);
        at.weightx = 0.4;
        entry.add(captioned("suppliers.purchase.product", product), at);
        at.weightx = 0.12;
        entry.add(captioned("suppliers.purchase.quantity", quantity), at);
        at.weightx = 0.18;
        entry.add(captioned("suppliers.purchase.cost", cost), at);
        at.weightx = 0;
        at.insets = new Insets(0, 0, 0, 0);
        entry.add(add, at);

        model = new DefaultTableModel(new Object[0][4], new String[] {messages.get("suppliers.purchase.product"),
                messages.get("suppliers.purchase.quantity"), messages.get("suppliers.purchase.cost"),
                messages.get("suppliers.column.amount")}) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        table = new JTable(model);
        table.setName("purchaseLines");
        table.setRowHeight(40);
        table.getAccessibleContext().setAccessibleName(messages.get("suppliers.purchase.lines"));
        table.getSelectionModel().addListSelectionListener(event -> showButtons());

        JPanel body = CatalogStyle.panel(new BorderLayout(0, 12));
        body.add(entry, BorderLayout.NORTH);
        JPanel card = CatalogStyle.tableCard(messages.get("suppliers.purchase.lines"), table,
                messages.get("suppliers.purchase.empty"));
        CatalogStyle.alignColumns(table, 1, 2, 3);
        body.add(card, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        total.setName("purchaseTotal");
        total.getAccessibleContext().setAccessibleName(messages.get("suppliers.purchase.total"));
        feedback.setName("purchaseFeedback");
        message.setName("purchaseMessage");
        JPanel sum = CatalogStyle.panel(new BorderLayout(12, 0));     // the amount shrinks to the room it is given
        sum.add(CatalogStyle.label(messages.get("suppliers.purchase.total"), 16, true), BorderLayout.WEST);
        sum.add(total, BorderLayout.CENTER);
        JPanel buttons = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(remove);
        buttons.add(cancel);
        buttons.add(save);
        JPanel last = CatalogStyle.panel(new BorderLayout());
        last.add(sum, BorderLayout.CENTER);
        last.add(buttons, BorderLayout.EAST);
        JPanel footer = CatalogStyle.panel(new BorderLayout(0, 10));
        footer.add(feedback, BorderLayout.NORTH);
        footer.add(last, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);
    }

    /** Starts an empty purchase from this supplier, and reads the products that can be bought. */
    void open(Supplier from) {
        supplier = from;
        operationId = UUID.randomUUID();
        long current = ++opening;
        lines.clear();
        reference.setText("");
        quantity.setText("");
        cost.setText("");
        product.removeAllItems();
        title.setText(messages.get("suppliers.purchase.title", from.name()));
        say("", FeedbackStrip.Tone.INFO);
        showLines();
        work = Background.run(() -> products.list(shopId), found -> {
            if (current != opening) return;
            found.stream().sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).forEach(product::addItem);
            if (found.isEmpty()) say(messages.get("suppliers.purchase.noProducts"), FeedbackStrip.Tone.INFO);
            showButtons();
        }, failure -> {
            LOG.log(Level.WARNING, "The products could not be read for a purchase", failure);
            if (current == opening) say(messages.get("suppliers.purchase.productsError"), FeedbackStrip.Tone.ERROR);
        });
    }

    private void suggestCost() {
        if (product.getSelectedItem() instanceof Product chosen) {
            cost.setText(chosen.costPrice() == null ? "" : String.valueOf(chosen.costPrice()));
        }
    }

    private void addLine() {
        if (saving || !(product.getSelectedItem() instanceof Product chosen)) return;
        long milli;
        try {
            milli = Quantities.parseMilli(quantity.getText(), chosen.unit());
        } catch (Quantities.InvalidQuantityException invalid) {
            refuse(Quantities.isWholeUnit(chosen.unit()) ? "suppliers.error.wholeQuantity" : "suppliers.error.quantity", quantity);
            return;
        }
        String typed = cost.getText().replaceAll("[\\s\\u00A0\\u202F]", "");
        if (!typed.matches("[0-9]{1," + LONGEST_PRICE + "}")) {
            refuse("suppliers.error.cost", cost);
            return;
        }
        Line line = new Line(chosen, new PurchaseLine(chosen.id(), milli, Long.parseLong(typed)));
        try {
            line.bought().subtotal();
            lines.add(line);
            sum();
        } catch (IllegalArgumentException | ArithmeticException tooLarge) {
            lines.remove(line);
            refuse("suppliers.error.quantity", quantity);
            return;
        }
        quantity.setText("");
        say("", FeedbackStrip.Tone.INFO);
        showLines();
        product.requestFocusInWindow();
    }

    private void removeLine() {
        int row = table.getSelectedRow();
        if (saving || row < 0) return;
        lines.remove(row);
        showLines();
    }

    private long sum() {
        long sum = 0;
        for (Line line : lines) sum = Math.addExact(sum, line.bought().subtotal());
        return sum;
    }

    private void showLines() {
        model.setRowCount(0);
        for (Line line : lines) {
            model.addRow(new Object[] {line.product().name(),
                    SuppliersPanel.quantity(line.bought().quantityMilli(), line.product().unit(), messages),
                    money.format(line.bought().unitCost()), money.format(line.bought().subtotal())});
        }
        total.setText(money.format(sum()) + " FCFA");
        showButtons();
    }

    private void showButtons() {
        for (JComponent input : List.of(reference, product, quantity, cost, cancel)) input.setEnabled(!saving);
        add.setEnabled(!saving && product.getItemCount() > 0);
        remove.setEnabled(!saving && table.getSelectedRow() >= 0);
        save.setEnabled(!saving && !lines.isEmpty());
    }

    private void save() {
        if (saving || lines.isEmpty()) return;
        // A line typed but not added would be forgotten without a word.
        if (!quantity.getText().isBlank()) {
            refuse("suppliers.error.lineNotAdded", quantity);
            return;
        }
        saving = true;
        showButtons();
        say(messages.get("suppliers.purchase.saving"), FeedbackStrip.Tone.INFO);
        UUID operation = operationId;
        UUID from = supplier.id();
        String invoice = reference.getText();
        List<PurchaseLine> bought = lines.stream().map(Line::bought).toList();
        work = Background.run(() -> suppliers.buy(operation, shopId, from, deviceId, invoice, bought), saved -> {
            saving = false;
            showButtons();
            onSaved.run();
        }, failure -> {
            LOG.log(Level.WARNING, "A purchase could not be saved", failure);
            saving = false;
            showButtons();
            say(messages.get(failure instanceof IllegalArgumentException
                    ? "suppliers.error.purchaseRefused" : "suppliers.error.purchaseSave"), FeedbackStrip.Tone.ERROR);
        });
    }

    boolean isSaving() { return saving; }
    CompletableFuture<Void> work() { return work; }

    private void refuse(String key, JTextField field) {
        say(messages.get(key), FeedbackStrip.Tone.ERROR);
        field.requestFocusInWindow();
    }

    private void say(String text, FeedbackStrip.Tone tone) {
        message.setText(text.isBlank() ? " " : text);
        feedback.setTone(tone);
        feedback.setVisible(!text.isBlank());
    }

    private JButton button(String key, String name, boolean primary) {
        JButton button = CatalogStyle.button(messages.get(key), primary);
        button.setName(name);
        return button;
    }

    private static JTextField field(String name, int columns) {
        JTextField field = new JTextField(columns);
        field.setName(name);
        return field;
    }

    private JPanel captioned(String key, JComponent input) {
        JLabel caption = CatalogStyle.label(messages.get(key), 13, true);
        caption.setLabelFor(input);
        input.getAccessibleContext().setAccessibleName(messages.get(key));
        JPanel pair = CatalogStyle.panel(new BorderLayout(0, 6));
        pair.add(caption, BorderLayout.NORTH);
        pair.add(input, BorderLayout.CENTER);
        return pair;
    }
}

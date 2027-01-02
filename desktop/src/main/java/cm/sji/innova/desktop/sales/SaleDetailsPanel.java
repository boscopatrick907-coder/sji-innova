package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleItem;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import cm.sji.innova.desktop.receipt.ReceiptPage;
import cm.sji.innova.desktop.receipt.ReceiptPrinter;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.print.PrinterException;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;

/**
 * One saved sale, exactly as it was recorded, shown inside the sales history.
 *
 * <p>Every value comes from the saved sale and its events: names, references, quantities, prices and
 * totals are never looked up in today's catalogue or calculated again, and a saved sale holds no buying
 * price. A saved sale is never edited. The owner can cancel it, with {@link CancelSalePanel} (C1); a
 * cashier's page has no such button. All methods must be called on the Swing event thread.
 */
final class SaleDetailsPanel extends JPanel {
    private static final Logger LOG = Logger.getLogger(SaleDetailsPanel.class.getName());
    static final int COLUMN_PRODUCT = 0;
    static final int COLUMN_REFERENCE = 1;
    static final int COLUMN_QUANTITY = 2;
    static final int COLUMN_UNIT_PRICE = 3;
    static final int COLUMN_LINE_TOTAL = 4;

    private final ResourceBundle messages;
    private final Locale locale;
    private final Locale dateLocale;
    private final NumberFormat money;

    private final LinesModel model;
    private final JTable lines;
    private final JButton back;
    private final JButton print;
    private final JLabel title = named(CatalogStyle.label(" ", 28, true), "receiptTitle");
    private final JLabel date = named(CatalogStyle.label(" ", 16, true), "receiptDate");
    private final JLabel payment = named(CatalogStyle.label(" ", 16, true), "receiptPayment");
    private final JLabel paymentDetail = named(CatalogStyle.label(" ", 13, false), "receiptPaymentDetail");
    private final JLabel status = named(CatalogStyle.label(" ", 16, true), "receiptStatus");
    private final JLabel linesHeading = named(CatalogStyle.label(" ", 18, true), "receiptLinesHeading");
    private final JLabel total = named(CatalogStyle.amountLabel(), "receiptTotal");
    private final JTextArea cancelled = named(new JTextArea(1, 30), "receiptCancelled");
    private final JTextArea answer = named(new JTextArea(1, 30), "receiptCancelAnswer");
    private final FeedbackStrip answerStrip = CatalogStyle.feedback(answer, FeedbackStrip.Tone.SUCCESS);
    private final JPanel body = CatalogStyle.panel(new BorderLayout(0, 10));
    private CancelSalePanel cancelSale;         // only the owner's page has one

    private List<SaleItem> items = List.of();
    private SaleState shown;
    private ReceiptPrinter printer = ReceiptPrinter.SYSTEM;
    private boolean printing;

    SaleDetailsPanel(ResourceBundle messages, Runnable onBack) {
        super(new BorderLayout(0, 10));
        this.messages = Objects.requireNonNull(messages, "messages");
        Objects.requireNonNull(onBack, "onBack");
        boolean french = "fr".equals(messages.getLocale().getLanguage());
        this.locale = french ? Locale.FRANCE : Locale.ENGLISH;
        this.dateLocale = french ? Locale.FRANCE : Locale.UK;   // day first, like the history list
        this.money = NumberFormat.getIntegerInstance(locale);

        model = new LinesModel();
        lines = named(new JTable(model), "receiptLines");
        back = named(CatalogStyle.arrowButton(t("sales.receipt.back"), false, true), "receiptBack");
        back.addActionListener(event -> onBack.run());
        print = named(CatalogStyle.button(t("sales.receipt.print"), false), "receiptPrint");
        print.addActionListener(event -> printReceipt());
        // Escape closes an open question first; otherwise it also goes back, from anywhere on this page.
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "back");
        getActionMap().put("back", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                if (!isBusy() && (cancelSale == null || !cancelSale.closeQuestion())) onBack.run();
            }
        });

        setOpaque(false);
        add(buildHeader(), BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
    }

    /**
     * For the owner only: adds the button that cancels a sale. {@code onSending} runs when a request leaves, and
     * {@code onAnswered} after every answer.
     */
    void allowCancelling(SaleCancellation cancellation, Runnable onSending, Consumer<SaleCancellation.Outcome> onAnswered) {
        if (cancelSale != null) throw new IllegalStateException("Already allowed");
        cancelSale = new CancelSalePanel(messages, cancellation, this::quantityText, () -> {
            back.setEnabled(false);
            print.setEnabled(false);
            answer.setText("");
            onSending.run();
        }, outcome -> {
            back.setEnabled(true);
            print.setEnabled(!printing);
            switch (outcome) {
                case SaleCancellation.Outcome.Cancelled done -> answered(done.sale(), FeedbackStrip.Tone.SUCCESS,
                        t(CancelSalePanel.forPayment("sales.cancel.done", done.sale().sale()), money.format(done.sale().sale().totalAmount())));
                case SaleCancellation.Outcome.AlreadyCancelled earlier ->
                        answered(earlier.sale(), FeedbackStrip.Tone.INFO, t("sales.cancel.already"));
                case SaleCancellation.Outcome.Kept kept ->
                        answered(kept.sale(), FeedbackStrip.Tone.INFO, t("sales.cancel.kept"));
                case SaleCancellation.Outcome.NotCancelled failed -> { }        // the question says why
                case SaleCancellation.Outcome.Uncertain unknown -> { }
            }
            onAnswered.accept(outcome);
        });
        body.add(cancelSale, BorderLayout.SOUTH);
        if (shown != null) cancelSale.show(shown);
    }

    private void answered(SaleState sale, FeedbackStrip.Tone tone, String text) {
        show(sale);
        say(tone, text);
        back.requestFocusInWindow();
    }

    private void say(FeedbackStrip.Tone tone, String text) {
        answerStrip.setTone(tone);
        answer.setText(text);
        SwingUtilities.invokeLater(answer::revalidate);
    }

    void usePrinter(ReceiptPrinter other) { printer = Objects.requireNonNull(other, "other"); }

    /** Prints the saved sale on the page. The sale is never changed, so a printer that fails can lose nothing. */
    private void printReceipt() {
        if (printing || shown == null || isBusy()) return;
        SaleState sale = shown;
        String detail = paymentDetail.getText().strip();
        if (detail.equals(t("sales.receipt.payment.unreadable"))) detail = "";
        answer.setText("");
        printing = true;            // also while the print window is open: a second click opens nothing
        print.setEnabled(false);
        Optional<ReceiptPrinter.Job> job;
        try {
            job = printer.ask(ReceiptPage.of(sale, detail), sale.sale().receiptNumber());
        } catch (PrinterException | RuntimeException failure) {
            printed(sale, failure);
            return;
        }
        if (job.isEmpty()) {
            printingEnded();
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                job.get().send();
                return null;
            }

            @Override protected void done() {
                try {
                    get();
                    printed(sale, null);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    printed(sale, interrupted);
                } catch (ExecutionException failure) {
                    printed(sale, failure.getCause());
                }
            }
        }.execute();
    }

    private void printed(SaleState sale, Throwable failure) {
        printingEnded();
        if (failure != null) LOG.log(Level.WARNING, "Could not print a receipt", failure);
        if (!shown.sale().id().equals(sale.sale().id())) return;    // another receipt is open now
        if (failure == null) {
            say(FeedbackStrip.Tone.SUCCESS, t("sales.receipt.print.done"));
        } else {
            say(FeedbackStrip.Tone.WARNING, t(failure instanceof ReceiptPrinter.NoPrinterException
                    ? "sales.receipt.print.none" : "sales.receipt.print.failed"));
        }
    }

    private void printingEnded() {
        printing = false;
        print.setEnabled(!isBusy());
    }

    /** C2: the cancellation found waiting on the disk, for this sale or another one, or null. */
    void showWaiting(SaleCancellation.Request request) { cancelSale.showWaiting(request); }

    /** The cancellation waiting on the disk, as far as this page knows, or null. */
    SaleCancellation.Request waiting() { return cancelSale == null ? null : cancelSale.waiting(); }

    /** Shows one saved sale. Calling it again with a newer read of the same sale updates the page. */
    void show(SaleState state) {
        boolean same = shown != null && shown.sale().id().equals(state.sale().id());
        shown = Objects.requireNonNull(state, "state");
        if (!same) {
            answer.setText("");
            setPaymentDetail("");
        }
        if (cancelSale != null) cancelSale.show(state);
        Sale sale = state.sale();
        items = sale.items();
        title.setText(t("sales.receipt.title", sale.receiptNumber()));
        date.setText(CatalogStyle.localDateTime(sale.createdAt(), dateLocale));
        payment.setText(paymentText(sale.paymentMethod()));
        status.setText(t(statusKey(state)));
        linesHeading.setText(t("sales.receipt.lines", items.size()));
        total.setText(money.format(sale.totalAmount()) + " FCFA");
        cancelled.setText(state.voidEvent()
                .map(event -> t("sales.receipt.voided",
                        CatalogStyle.localDateTime(event.createdAt(), dateLocale), event.reason()))
                .orElse(""));
        model.fireTableDataChanged();
        lines.clearSelection();     // nothing to choose on a receipt; arrows still move through the lines
        // Wrapped text only knows its height once it has a width, so lay it out a second time.
        SwingUtilities.invokeLater(() -> { cancelled.revalidate(); answer.revalidate(); });
        revalidate();
        repaint();
    }

    /** The history and the receipt use the same word. A sale on credit is never called paid. */
    static String statusKey(SaleState state) {
        if (state.voided()) return "sales.history.voided";
        return state.sale().paymentMethod() == PaymentMethod.CREDIT ? "sales.history.credit" : "sales.history.paid";
    }

    /** The customer or the Mobile Money reference, once it is read, if this sale is still on the page. */
    void showPaymentDetail(UUID saleId, String detail) {
        if (shown != null && shown.sale().id().equals(saleId)) setPaymentDetail(detail);
    }

    private void setPaymentDetail(String detail) {
        paymentDetail.setText(detail.isEmpty() ? " " : detail);
        paymentDetail.setToolTipText(detail.isEmpty() ? null : detail);
        paymentDetail.setVisible(!detail.isEmpty());
    }

    /** The sale on the page, or null before the first one is opened. */
    SaleState shown() { return shown; }

    void focusBack() { back.requestFocusInWindow(); }

    /** True while a cancellation is on its way. */
    boolean isBusy() { return cancelSale != null && cancelSale.isBusy(); }

    /** True while leaving would lose a cancellation being written or sent. */
    boolean hasOpenWork() { return cancelSale != null && cancelSale.hasOpenWork(); }

    private JComponent buildHeader() {
        JPanel backRow = CatalogStyle.panel(new BorderLayout());
        backRow.add(back, BorderLayout.WEST);
        backRow.add(print, BorderLayout.EAST);
        JLabel subtitle = CatalogStyle.label(t("sales.receipt.subtitle"), 14, false);
        subtitle.setForeground(CatalogStyle.MUTED);
        JPanel titles = CatalogStyle.panel(new BorderLayout(0, 6));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.CENTER);
        JPanel header = CatalogStyle.panel(new BorderLayout(12, 8));
        header.add(backRow, BorderLayout.NORTH);
        header.add(titles, BorderLayout.CENTER);
        return header;
    }

    private JComponent buildBody() {
        for (JTextArea words : List.of(cancelled, answer)) {
            words.setEditable(false);
            words.setFocusable(false);
            words.setOpaque(false);
            words.setLineWrap(true);
            words.setWrapStyleWord(true);
        }

        JPanel facts = CatalogStyle.panel(new GridLayout(1, 3, 16, 0));
        facts.add(fact("sales.receipt.date", date));
        JComponent paid = fact("sales.receipt.payment", payment);
        paymentDetail.setForeground(CatalogStyle.MUTED);
        paymentDetail.setVisible(false);
        paid.add(paymentDetail, BorderLayout.SOUTH);
        facts.add(paid);
        facts.add(fact("sales.receipt.status", status));

        JComponent list = buildLines();
        // In the smallest window an open question can leave no room for a single line: then the list is hidden
        // instead of showing a header with nothing under it. The question names what goes back into stock.
        // The second line under "Paiement" (C3) can take the room of the heading too: it is never cut in half.
        JPanel itemsArea = new JPanel(new BorderLayout(0, 8)) {
            @Override public void doLayout() {
                int left = getHeight() - linesHeading.getPreferredSize().height - 8 - lines.getTableHeader().getPreferredSize().height;
                list.setVisible(left >= lines.getRowHeight());
                linesHeading.setVisible(getHeight() >= linesHeading.getPreferredSize().height);
                super.doLayout();
            }
        };
        itemsArea.setOpaque(false);
        itemsArea.add(linesHeading, BorderLayout.NORTH);
        itemsArea.add(list, BorderLayout.CENTER);

        JLabel totalCaption = CatalogStyle.label(t("sales.receipt.total"), 16, false);
        totalCaption.setForeground(CatalogStyle.MUTED);
        totalCaption.setLabelFor(total);
        total.getAccessibleContext().setAccessibleName(t("sales.receipt.total"));
        JPanel totalRow = CatalogStyle.panel(new BorderLayout(12, 0));
        totalRow.add(totalCaption, BorderLayout.WEST);
        totalRow.add(total, BorderLayout.CENTER);

        JPanel card = CatalogStyle.surface(new BorderLayout(0, 14));
        card.add(facts, BorderLayout.NORTH);
        card.add(itemsArea, BorderLayout.CENTER);
        card.add(totalRow, BorderLayout.SOUTH);

        JPanel notices = CatalogStyle.panel(new BorderLayout(0, 8));
        notices.add(answerStrip, BorderLayout.NORTH);
        notices.add(CatalogStyle.feedback(cancelled, FeedbackStrip.Tone.WARNING), BorderLayout.CENTER);
        body.add(notices, BorderLayout.NORTH);
        body.add(card, BorderLayout.CENTER);
        return body;
    }

    /** A small caption above its value, such as "Paiement" above "Espèces". */
    private JComponent fact(String captionKey, JLabel value) {
        JLabel caption = CatalogStyle.label(t(captionKey), 12, false);
        caption.setForeground(CatalogStyle.MUTED);
        caption.setLabelFor(value);
        value.setVerticalAlignment(SwingConstants.TOP);
        value.getAccessibleContext().setAccessibleName(t(captionKey));
        JPanel fact = CatalogStyle.panel(new BorderLayout(0, 4));
        fact.add(caption, BorderLayout.NORTH);
        fact.add(value, BorderLayout.CENTER);
        return fact;
    }

    private JComponent buildLines() {
        lines.setRowHeight(40);
        lines.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        lines.setFillsViewportHeight(true);
        lines.getAccessibleContext().setAccessibleName(t("sales.receipt.linesName"));
        // Tab leaves the table instead of walking through its cells.
        lines.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        lines.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        JComponent list = CatalogStyle.tableScroll(lines);
        CatalogStyle.alignColumns(lines, COLUMN_QUANTITY, COLUMN_UNIT_PRICE, COLUMN_LINE_TOTAL);
        lines.getColumnModel().getColumn(COLUMN_PRODUCT).setPreferredWidth(260);
        lines.getColumnModel().getColumn(COLUMN_REFERENCE).setPreferredWidth(100);
        lines.getColumnModel().getColumn(COLUMN_QUANTITY).setPreferredWidth(120);
        lines.getColumnModel().getColumn(COLUMN_UNIT_PRICE).setPreferredWidth(140);
        lines.getColumnModel().getColumn(COLUMN_LINE_TOTAL).setPreferredWidth(120);
        return list;
    }

    private String paymentText(PaymentMethod method) {
        String key = "sales.receipt.payment." + method.code();
        return messages.containsKey(key) ? messages.getString(key) : method.code();
    }

    /** "0,5 kg", "2 sacs", "1 pièce": the saved quantity in the saved unit, never rounded. */
    private String quantityText(SaleItem item) {
        String unit = unitName(item.unit());
        boolean plural = !"kg".equals(item.unit()) && item.quantityMilli() != Quantities.ONE;
        return Quantities.format(item.quantityMilli(), locale) + " " + unit + (plural ? "s" : "");
    }

    /** Same unit words as the basket. An old sale with an unknown unit shows the saved word as it is. */
    private String unitName(String unit) {
        if ("kg".equals(unit)) return "kg";
        String key = "unit." + unit;
        return messages.containsKey(key) ? messages.getString(key).toLowerCase(locale) : unit;
    }

    private static <T extends JComponent> T named(T component, String name) {
        component.setName(name);
        return component;
    }

    private String t(String key, Object... arguments) {
        String pattern = messages.getString(key);
        return arguments.length == 0 ? pattern : new MessageFormat(pattern, locale).format(arguments);
    }

    /** The saved lines, in the order they were sold. */
    private final class LinesModel extends AbstractTableModel {
        private final String[] columns = {t("sales.column.product"), t("catalog.reference"),
            t("sales.column.quantity"), t("sales.column.unitPrice"), t("sales.column.lineTotal")};

        @Override public int getRowCount() { return items.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }

        @Override public Object getValueAt(int row, int column) {
            SaleItem item = items.get(row);
            return switch (column) {
                case COLUMN_PRODUCT -> item.productName();
                case COLUMN_REFERENCE -> item.productReference();
                case COLUMN_QUANTITY -> quantityText(item);
                case COLUMN_UNIT_PRICE -> money.format(item.unitPrice()) + " / " + unitName(item.unit());
                default -> money.format(item.subtotal());
            };
        }
    }
}

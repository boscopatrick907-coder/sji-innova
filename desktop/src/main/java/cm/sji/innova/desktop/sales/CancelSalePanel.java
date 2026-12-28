package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleItem;
import cm.sji.innova.core.sale.SaleState;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import cm.sji.innova.desktop.sales.SaleCancellation.Outcome;
import cm.sji.innova.desktop.sales.SaleCancellation.Request;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;

/**
 * C1: the bottom of a receipt, where the owner can cancel a sale. The question is asked on the page, not in a
 * window: it says what will happen and needs a reason. The work runs in the background, and nothing can be
 * clicked meanwhile. A cashier's receipt does not contain this panel.
 *
 * <p>C2: a cancellation without a certain answer waits on the disk, also after a restart. Its receipt then opens on
 * WAITING: the owner sends exactly the same request again, or keeps the sale. Nothing is ever sent by itself. All
 * methods must be called on the Swing event thread.
 */
final class CancelSalePanel extends JPanel {
    private static final Logger LOG = Logger.getLogger(CancelSalePanel.class.getName());
    /** The receipt already lists every line, so the question names only the first ones. */
    private static final int NAMED_ITEMS = 3;

    private enum Step { HIDDEN, OFFERED, ASKING, SENDING, WAITING }

    private final ResourceBundle messages;
    private final Locale locale;
    private final NumberFormat money;
    private final SaleCancellation cancellation;
    private final Function<SaleItem, String> quantity;
    private final Runnable onSending;
    private final Consumer<Outcome> onAnswered;

    private final JButton offer;
    private final JButton confirm;
    private final JButton close;
    private final JLabel title = named(CatalogStyle.label(" ", 16, true), "receiptCancelTitle");
    private final JTextArea effect = named(wrapped(), "receiptCancelEffect");
    private final JTextField reason = named(new JTextField(), "receiptCancelReason");
    private final JTextArea problem = named(wrapped(), "receiptCancelProblem");
    private final FeedbackStrip problemStrip = CatalogStyle.feedback(problem, FeedbackStrip.Tone.ERROR);
    private final JPanel offerRow;
    private final JPanel question;

    private Step step = Step.HIDDEN;
    private SaleState sale;
    private UUID operationId;   // chosen when the question opens; every retry uses the same one
    private Request waiting;    // the request on the disk, for this sale or another one, or null
    private boolean unsure;     // true if the database could not say what happened to it

    /**
     * {@code cancellation} is used in the background; {@code quantity} writes one line's quantity, such as "2 bags".
     * {@code onSending} runs when the page is locked, and {@code onAnswered} after every answer.
     */
    CancelSalePanel(ResourceBundle messages, SaleCancellation cancellation, Function<SaleItem, String> quantity,
                    Runnable onSending, Consumer<Outcome> onAnswered) {
        super(new BorderLayout());
        this.messages = Objects.requireNonNull(messages, "messages");
        this.cancellation = Objects.requireNonNull(cancellation, "cancellation");
        this.quantity = Objects.requireNonNull(quantity, "quantity");
        this.onSending = Objects.requireNonNull(onSending, "onSending");
        this.onAnswered = Objects.requireNonNull(onAnswered, "onAnswered");
        this.locale = "fr".equals(messages.getLocale().getLanguage()) ? Locale.FRANCE : Locale.ENGLISH;
        this.money = NumberFormat.getIntegerInstance(locale);

        offer = named(CatalogStyle.button(t("sales.cancel.open"), false), "receiptCancel");
        confirm = named(CatalogStyle.button(t("sales.cancel.confirm"), true), "receiptCancelConfirm");
        close = named(CatalogStyle.arrowButton(t("sales.cancel.back"), false, true), "receiptCancelBack");
        offer.addActionListener(event -> ask());
        confirm.addActionListener(event -> confirmed());
        close.addActionListener(event -> closed());
        reason.addActionListener(event -> confirm.requestFocusInWindow());   // Enter does not cancel a sale by itself

        setOpaque(false);
        offerRow = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        offerRow.add(offer);
        question = buildQuestion();
        add(offerRow, BorderLayout.NORTH);
        add(question, BorderLayout.CENTER);
        update();
    }

    /** The sale on the page, or a newer read of it. A half-typed reason is kept for the same sale. */
    void show(SaleState state) {
        boolean same = sale != null && sale.sale().id().equals(state.sale().id());
        sale = Objects.requireNonNull(state, "state");
        if (step == Step.SENDING && same) return;       // the answer on its way decides
        boolean cancellable = !state.voided();
        boolean waitsHere = waiting != null && waiting.sale().sale().id().equals(state.sale().id());
        if (!same || step == Step.WAITING) {
            reason.setText("");
            problem.setText("");
        }
        if (!cancellable) step = Step.HIDDEN;
        else if (waitsHere) askAboutWaiting();
        else if (!same || step == Step.HIDDEN || step == Step.WAITING) step = Step.OFFERED;
        update();
    }

    /** C2: the request found on the disk, checked with the database, or null if none waits. */
    void showWaiting(Request found) {
        waiting = found;
        unsure = false;
        if (sale != null) show(sale);
    }

    /** The request waiting on the disk, as far as this page knows, or null. */
    Request waiting() { return waiting; }

    private void askAboutWaiting() {
        step = Step.WAITING;
        describe();
        reason.setText(waiting.details().reason());
        say(FeedbackStrip.Tone.WARNING, t(!cancellation.isMine(waiting) ? "sales.cancel.waiting.other"
                : unsure ? "sales.cancel.error.uncertain" : "sales.cancel.waiting"));
    }

    boolean isBusy() { return step == Step.SENDING; }

    /** The words for this sale: cash is given back, Mobile Money is sent back, and a debt gets smaller. */
    static String forPayment(String key, Sale sale) {
        return switch (sale.paymentMethod()) {
            case CASH -> key;
            case MOMO -> key + ".momo";
            case CREDIT -> key + ".credit";
        };
    }

    /** True while leaving would lose a question or an answer. A waiting request is not lost: it is on the disk. */
    boolean hasOpenWork() { return step == Step.ASKING || step == Step.SENDING; }

    /** Closes the question if it is open, and says whether it was. Not while a cancellation is on its way. */
    boolean closeQuestion() {
        if (step != Step.ASKING) return false;
        step = Step.OFFERED;
        problem.setText("");
        update();
        offer.requestFocusInWindow();
        return true;
    }

    /** The second button: closes the question, or keeps the sale whose cancellation is waiting. */
    private void closed() {
        if (step != Step.WAITING) {
            closeQuestion();
            return;
        }
        Request request = waiting;
        run(request, "sales.cancel.checking", () -> cancellation.giveUp(request));
    }

    private void ask() {
        if (step != Step.OFFERED) return;
        step = Step.ASKING;
        operationId = UUID.randomUUID();
        describe();
        problem.setText("");
        update();
        reason.requestFocusInWindow();
    }

    private void describe() {
        title.setText(t("sales.cancel.title", sale.sale().receiptNumber()));
        effect.setText(t(forPayment("sales.cancel.effect", sale.sale()), itemsText(sale.sale().items()), money.format(sale.sale().totalAmount())));
    }

    private void confirmed() {
        if (step == Step.WAITING) {
            if (cancellation.isMine(waiting)) send(waiting);        // exactly the same request
            return;
        }
        if (step != Step.ASKING) return;                // a second click while the first is on its way
        String why = reason.getText().strip();
        if (why.isEmpty() || why.length() > SaleCancellation.LONGEST_REASON) {
            say(FeedbackStrip.Tone.ERROR, why.isEmpty() ? t("sales.cancel.error.reason")
                    : t("sales.cancel.error.reasonLong", SaleCancellation.LONGEST_REASON));
            reason.requestFocusInWindow();
            return;
        }
        send(cancellation.request(operationId, sale, why));
    }

    /** "Basmati (2 bags), Soap (3 pieces)", and for a long receipt how many more lines there are. */
    private String itemsText(List<SaleItem> items) {
        String named = String.join(", ", items.stream().limit(NAMED_ITEMS)
                .map(item -> item.productName() + " (" + quantity.apply(item) + ")").toList());
        return items.size() <= NAMED_ITEMS ? named : t("sales.cancel.more", named, items.size() - NAMED_ITEMS);
    }

    private void send(Request request) { run(request, "sales.cancel.running", () -> cancellation.send(request)); }

    private void run(Request request, String runningKey, Supplier<Outcome> work) {
        step = Step.SENDING;
        say(FeedbackStrip.Tone.INFO, t(runningKey));
        update();
        onSending.run();
        new SwingWorker<Outcome, Void>() {
            @Override protected Outcome doInBackground() { return work.get(); }

            @Override protected void done() {
                Outcome outcome;
                try {
                    outcome = get();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    outcome = new Outcome.Uncertain(interrupted);
                } catch (ExecutionException failure) {
                    outcome = new Outcome.Uncertain(failure);
                }
                answered(request, outcome);
            }
        }.execute();
    }

    private void answered(Request request, Outcome outcome) {
        problem.setText("");
        switch (outcome) {
            case Outcome.NotCancelled failed -> {
                LOG.log(Level.WARNING, "A sale was not cancelled", failed.cause());
                boolean wasWaiting = request.equals(waiting);
                if (failed.why().sent()) waiting = null;            // the answer is certain: nothing waits any more
                step = wasWaiting && waiting != null ? Step.WAITING : Step.ASKING;
                operationId = request.details().operationId();      // the next try is the same operation
                say(FeedbackStrip.Tone.ERROR, t(switch (failed.why()) {
                    case OWNER_ONLY -> "sales.cancel.error.ownerOnly";
                    case REFUSED -> "sales.cancel.error.refused";
                    case REPAID -> "sales.cancel.error.repaid";
                    case NOT_SAVED -> "sales.cancel.error.notSaved";
                    case NOT_KEPT -> "sales.cancel.error.notKept";
                    case ANOTHER_WAITING -> "sales.cancel.error.anotherWaiting";
                    case BUSY -> "sales.cancel.error.busy";
                }));
            }
            case Outcome.Uncertain unknown -> {
                LOG.log(Level.WARNING, "No certain answer for a cancelled sale", unknown.cause());
                waiting = request;
                unsure = true;
                askAboutWaiting();
            }
            case Outcome.Cancelled done -> settled();
            case Outcome.AlreadyCancelled earlier -> settled();
            case Outcome.Kept kept -> settled();
        }
        update();
        onAnswered.accept(outcome);                     // shows the sale as it is now, here too
    }

    private void settled() {
        waiting = null;
        reason.setText("");
        step = Step.OFFERED;
    }

    private JPanel buildQuestion() {
        JLabel caption = CatalogStyle.label(t("sales.cancel.reason"), 14, false);
        caption.setLabelFor(reason);
        reason.getAccessibleContext().setAccessibleName(t("sales.cancel.reason"));
        JPanel reasonRow = CatalogStyle.panel(new BorderLayout(12, 0));
        reasonRow.add(caption, BorderLayout.WEST);
        reasonRow.add(reason, BorderLayout.CENTER);

        JPanel words = CatalogStyle.panel(new BorderLayout(0, 6));
        words.add(title, BorderLayout.NORTH);
        words.add(effect, BorderLayout.CENTER);

        JPanel buttons = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.add(close);
        buttons.add(Box.createHorizontalStrut(12));
        buttons.add(confirm);

        JPanel below = CatalogStyle.panel(null);
        below.setLayout(new BoxLayout(below, BoxLayout.Y_AXIS));
        for (JComponent part : new JComponent[] {reasonRow, spaced(problemStrip), spaced(buttons)}) {
            part.setAlignmentX(LEFT_ALIGNMENT);
            below.add(part);
        }
        JPanel card = CatalogStyle.surface(new BorderLayout(0, 10));
        card.add(words, BorderLayout.NORTH);
        card.add(below, BorderLayout.CENTER);
        return card;
    }

    private static JPanel spaced(JComponent child) {
        JPanel row = CatalogStyle.panel(new BorderLayout());
        row.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        row.add(child, BorderLayout.CENTER);
        return row;
    }

    /** The one place that decides what is shown and what can be clicked. */
    private void update() {
        boolean open = step == Step.ASKING || step == Step.SENDING || step == Step.WAITING;
        boolean canClick = step == Step.ASKING || step == Step.WAITING;
        offerRow.setVisible(step == Step.OFFERED);
        question.setVisible(open);
        reason.setEnabled(step == Step.ASKING);         // a waiting request must be repeated as it was
        confirm.setEnabled(canClick);
        close.setEnabled(canClick);
        if (canClick) {
            confirm.setText(t(step == Step.WAITING ? "sales.cancel.retry" : "sales.cancel.confirm"));
            confirm.setVisible(step == Step.ASKING || cancellation.isMine(waiting));
            close.setText(t(step == Step.WAITING ? "sales.cancel.keep" : "sales.cancel.back"));
        }
        setVisible(step != Step.HIDDEN);
        revalidate();
        repaint();
    }

    private void say(FeedbackStrip.Tone tone, String text) {
        problemStrip.setTone(tone);
        problem.setText(text);
        revalidate();
    }

    private static JTextArea wrapped() {
        JTextArea area = new JTextArea(1, 30);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder());      // starts under the title, not beside it
        area.setForeground(CatalogStyle.INK);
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
}

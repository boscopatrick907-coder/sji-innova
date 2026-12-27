package cm.sji.innova.desktop.sales;

import cm.sji.innova.core.sale.PaymentMethod;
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
 * clicked meanwhile. A cashier's receipt does not contain this panel. All methods must be called on the Swing
 * event thread.
 */
final class CancelSalePanel extends JPanel {
    private static final Logger LOG = Logger.getLogger(CancelSalePanel.class.getName());
    /** The receipt already lists every line, so the question names only the first ones. */
    private static final int NAMED_ITEMS = 3;

    private enum Step { HIDDEN, OFFERED, ASKING, SENDING, UNCERTAIN }

    private final ResourceBundle messages;
    private final Locale locale;
    private final NumberFormat money;
    private final Function<Request, Outcome> cancel;
    private final Function<SaleItem, String> quantity;
    private final Consumer<Outcome> onCancelled;
    private final Runnable onLeftUncertain;
    private final Consumer<Boolean> onBusy;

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
    private Request sent;       // kept only while its outcome is uncertain, to send exactly the same again

    /**
     * {@code cancel} runs in the background; {@code quantity} writes one line's quantity, such as "2 bags".
     * {@code onCancelled} gets {@link Outcome.Cancelled} or {@link Outcome.AlreadyCancelled};
     * {@code onLeftUncertain} runs when the person leaves an uncertain answer.
     */
    CancelSalePanel(ResourceBundle messages, Function<Request, Outcome> cancel, Function<SaleItem, String> quantity,
                    Consumer<Outcome> onCancelled, Runnable onLeftUncertain, Consumer<Boolean> onBusy) {
        super(new BorderLayout());
        this.messages = Objects.requireNonNull(messages, "messages");
        this.cancel = Objects.requireNonNull(cancel, "cancel");
        this.quantity = Objects.requireNonNull(quantity, "quantity");
        this.onCancelled = Objects.requireNonNull(onCancelled, "onCancelled");
        this.onLeftUncertain = Objects.requireNonNull(onLeftUncertain, "onLeftUncertain");
        this.onBusy = Objects.requireNonNull(onBusy, "onBusy");
        this.locale = "fr".equals(messages.getLocale().getLanguage()) ? Locale.FRANCE : Locale.ENGLISH;
        this.money = NumberFormat.getIntegerInstance(locale);

        offer = named(CatalogStyle.button(t("sales.cancel.open"), false), "receiptCancel");
        confirm = named(CatalogStyle.button(t("sales.cancel.confirm"), true), "receiptCancelConfirm");
        close = named(CatalogStyle.arrowButton(t("sales.cancel.back"), false, true), "receiptCancelBack");
        offer.addActionListener(event -> ask());
        confirm.addActionListener(event -> confirmed());
        close.addActionListener(event -> closeQuestion());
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
        if (!same) {
            reason.setText("");
            problem.setText("");
            sent = null;
        }
        boolean cancellable = !state.voided() && state.sale().paymentMethod() == PaymentMethod.CASH;
        if (!cancellable) step = Step.HIDDEN;
        else if (!same || step == Step.HIDDEN) step = Step.OFFERED;
        update();
    }

    boolean isBusy() { return step == Step.SENDING; }

    /** True while leaving would lose a question or an answer. */
    boolean hasOpenWork() { return step == Step.ASKING || step == Step.SENDING || step == Step.UNCERTAIN; }

    /** Closes the question if it is open, and says whether it was. Not while a cancellation is on its way. */
    boolean closeQuestion() {
        if (step != Step.ASKING && step != Step.UNCERTAIN) return false;
        boolean uncertain = step == Step.UNCERTAIN;
        step = Step.OFFERED;
        sent = null;
        problem.setText("");
        update();
        offer.requestFocusInWindow();
        if (uncertain) onLeftUncertain.run();           // reading the sale again tells what really happened
        return true;
    }

    private void ask() {
        if (step != Step.OFFERED) return;
        step = Step.ASKING;
        operationId = UUID.randomUUID();
        title.setText(t("sales.cancel.title", sale.sale().receiptNumber()));
        effect.setText(t("sales.cancel.effect", itemsText(sale.sale().items()), money.format(sale.sale().totalAmount())));
        problem.setText("");
        update();
        reason.requestFocusInWindow();
    }

    private void confirmed() {
        if (step == Step.UNCERTAIN) {
            send(sent);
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
        send(new Request(operationId, sale, why));
    }

    /** "Basmati (2 bags), Soap (3 pieces)", and for a long receipt how many more lines there are. */
    private String itemsText(List<SaleItem> items) {
        String named = String.join(", ", items.stream().limit(NAMED_ITEMS)
                .map(item -> item.productName() + " (" + quantity.apply(item) + ")").toList());
        return items.size() <= NAMED_ITEMS ? named : t("sales.cancel.more", named, items.size() - NAMED_ITEMS);
    }

    private void send(Request request) {
        step = Step.SENDING;
        say(FeedbackStrip.Tone.INFO, t("sales.cancel.running"));
        update();
        onBusy.accept(true);
        new SwingWorker<Outcome, Void>() {
            @Override protected Outcome doInBackground() { return cancel.apply(request); }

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
        sent = null;
        step = Step.ASKING;
        problem.setText("");
        switch (outcome) {
            case Outcome.Cancelled done -> finished(done);
            case Outcome.AlreadyCancelled earlier -> finished(earlier);
            case Outcome.NotCancelled failed -> {
                LOG.log(Level.WARNING, "A sale was not cancelled", failed.cause());
                say(FeedbackStrip.Tone.ERROR, t(switch (failed.why()) {
                    case OWNER_ONLY -> "sales.cancel.error.ownerOnly";
                    case REFUSED -> "sales.cancel.error.refused";
                    case NOT_SAVED -> "sales.cancel.error.notSaved";
                }));
            }
            case Outcome.Uncertain unknown -> {
                LOG.log(Level.WARNING, "No certain answer for a cancelled sale", unknown.cause());
                step = Step.UNCERTAIN;
                sent = request;
                say(FeedbackStrip.Tone.WARNING, t("sales.cancel.error.uncertain"));
            }
        }
        update();
        onBusy.accept(false);
    }

    private void finished(Outcome outcome) {
        reason.setText("");
        onCancelled.accept(outcome);                    // shows the cancelled sale here too, which hides the question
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
        boolean open = step == Step.ASKING || step == Step.SENDING || step == Step.UNCERTAIN;
        offerRow.setVisible(step == Step.OFFERED);
        question.setVisible(open);
        reason.setEnabled(step == Step.ASKING);         // an uncertain request must be repeated as it was
        confirm.setEnabled(step == Step.ASKING || step == Step.UNCERTAIN);
        confirm.setText(t(step == Step.UNCERTAIN ? "sales.cancel.retry" : "sales.cancel.confirm"));
        close.setEnabled(step == Step.ASKING || step == Step.UNCERTAIN);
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

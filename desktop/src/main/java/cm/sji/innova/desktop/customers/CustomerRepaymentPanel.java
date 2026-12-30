package cm.sji.innova.desktop.customers;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.customer.RepaymentResult;
import cm.sji.innova.core.sale.PaymentMethod;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import cm.sji.innova.desktop.shell.Messages;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;

/** Repayment entry and durable retry controls embedded in a customer's detail page. */
final class CustomerRepaymentPanel extends JPanel {
    private enum ResultKind { CONFIRMED, CONFIRMED_CLEANUP_PENDING, REFUSED, REFUSED_CLEANUP_PENDING, CONFLICT }
    private record Submission(ResultKind kind, RepaymentResult result, PendingRepayment existing) { }

    private final CustomerService customers;
    private final UUID shopId;
    private final UUID deviceId;
    private final UUID performedBy;
    private final PendingRepaymentStore store;
    private final Messages messages;
    private final NumberFormat money;
    private final Runnable onSaved;
    private final Consumer<PendingRepayment> onPendingChanged;
    private final Consumer<Boolean> onRecoveryBlockedChanged;
    private final boolean enabled;

    private final JTextField amountField = new JTextField(10);
    private final JComboBox<PaymentMethod> methodChoice = new JComboBox<>(new PaymentMethod[] {
            PaymentMethod.CASH, PaymentMethod.MOMO
    });
    private final JTextField referenceField = new JTextField(18);
    private JLabel referenceLabel;
    private final JLabel statusLabel = new JLabel(" ");
    private final FeedbackStrip feedback;
    private final JPanel confirmation = CatalogStyle.surface(new GridBagLayout());
    private final JLabel beforeValue = CatalogStyle.label("", 14, true);
    private final JLabel amountValue = CatalogStyle.label("", 14, true);
    private final JLabel afterValue = CatalogStyle.label("", 14, true);
    private final JLabel methodValue = CatalogStyle.label("", 14, true);
    private final JButton reviewButton;
    private final JButton confirmButton;
    private final JButton cancelReviewButton;
    private final JButton retryButton;
    private final JButton retryLoadButton;

    private Customer customer;
    private UUID shownCustomerId;
    private PendingRepayment pending;
    private PendingRepayment review;
    private boolean busy;
    private boolean recoveryLoaded;
    private boolean recoveryBlocked;
    private CompletableFuture<Void> recoveryCompletion = CompletableFuture.completedFuture(null);
    private CompletableFuture<Void> operationCompletion = CompletableFuture.completedFuture(null);

    CustomerRepaymentPanel(CustomerService customers, UUID shopId, UUID deviceId, UUID performedBy,
                           PendingRepaymentStore store, Messages messages, Runnable onSaved,
                           Consumer<PendingRepayment> onPendingChanged,
                           Consumer<Boolean> onRecoveryBlockedChanged) {
        super(new BorderLayout(0, 7));
        this.customers = Objects.requireNonNull(customers, "customers");
        this.shopId = Objects.requireNonNull(shopId, "shopId");
        this.deviceId = deviceId;
        this.performedBy = performedBy;
        this.store = store;
        this.messages = Objects.requireNonNull(messages, "messages");
        this.onSaved = Objects.requireNonNull(onSaved, "onSaved");
        this.onPendingChanged = Objects.requireNonNull(onPendingChanged, "onPendingChanged");
        this.onRecoveryBlockedChanged = Objects.requireNonNull(onRecoveryBlockedChanged, "onRecoveryBlockedChanged");
        this.enabled = deviceId != null && performedBy != null && store != null;
        this.money = NumberFormat.getIntegerInstance(messages.locale());
        this.money.setGroupingUsed(true);
        this.feedback = CatalogStyle.feedback(statusLabel, FeedbackStrip.Tone.INFO);
        this.reviewButton = CatalogStyle.button(messages.get("customers.repayment.review"), true);
        this.confirmButton = CatalogStyle.button(messages.get("customers.repayment.confirm"), true);
        this.cancelReviewButton = CatalogStyle.button(messages.get("customers.repayment.cancel"), false);
        this.retryButton = CatalogStyle.button(messages.get("customers.repayment.retry"), true);
        this.retryLoadButton = CatalogStyle.button(messages.get("customers.repayment.refreshPending"), false);

        setName("customerRepaymentPanel");
        setOpaque(false);
        setVisible(enabled);
        if (!enabled) return;

        add(CatalogStyle.label(messages.get("customers.repayment.title"), 17, true), BorderLayout.NORTH);
        add(buildControls(), BorderLayout.CENTER);
        JPanel bottom = CatalogStyle.panel(new BorderLayout(8, 5));
        feedback.setName("customerRepaymentFeedback");
        feedback.setVisible(false);
        bottom.add(feedback, BorderLayout.CENTER);
        confirmation.setName("repaymentConfirmation");
        confirmation.setVisible(false);
        confirmation.setBorder(javax.swing.BorderFactory.createEmptyBorder(9, 12, 9, 12));
        bottom.add(confirmation, BorderLayout.NORTH);
        JPanel actions = CatalogStyle.panel(new FlowLayout(FlowLayout.RIGHT, 7, 0));
        confirmButton.setName("confirmRepayment");
        cancelReviewButton.setName("cancelRepaymentReview");
        retryButton.setName("retryRepayment");
        retryLoadButton.setName("refreshPendingRepayment");
        actions.add(cancelReviewButton);
        actions.add(confirmButton);
        actions.add(retryButton);
        actions.add(retryLoadButton);
        bottom.add(actions, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);

        reviewButton.addActionListener(event -> reviewRepayment());
        confirmButton.addActionListener(event -> confirmRepayment());
        cancelReviewButton.addActionListener(event -> cancelReview());
        retryButton.addActionListener(event -> submitPending());
        retryLoadButton.addActionListener(event -> loadPending());
        methodChoice.addActionListener(event -> updateControls());
        buildConfirmationRows();
        updateControls();
        loadPending();
    }

    private JPanel buildControls() {
        JPanel controls = CatalogStyle.panel(new GridBagLayout());
        amountField.setName("repaymentAmount");
        amountField.getAccessibleContext().setAccessibleName(messages.get("customers.repayment.amount"));
        referenceField.setName("repaymentReference");
        referenceField.getAccessibleContext().setAccessibleName(messages.get("customers.repayment.reference"));
        methodChoice.setName("repaymentMethod");
        methodChoice.getAccessibleContext().setAccessibleName(messages.get("customers.repayment.method"));
        methodChoice.setRenderer((list, value, index, selected, focus) -> {
            JLabel label = new JLabel(value == PaymentMethod.MOMO
                    ? messages.get("customers.repayment.method.momo")
                    : messages.get("customers.repayment.method.cash"));
            if (selected) {
                label.setOpaque(true);
                label.setBackground(list.getSelectionBackground());
                label.setForeground(list.getSelectionForeground());
            }
            return label;
        });
        GridBagConstraints cell = new GridBagConstraints();
        cell.insets = new Insets(2, 0, 2, 8);
        cell.gridy = 0;
        cell.gridx = 0;
        cell.anchor = GridBagConstraints.WEST;
        JLabel amountLabel = CatalogStyle.label(messages.get("customers.repayment.amount"), 13, true);
        amountLabel.setLabelFor(amountField);
        controls.add(amountLabel, cell);
        cell.gridx = 1;
        cell.weightx = 0.5;
        cell.fill = GridBagConstraints.HORIZONTAL;
        controls.add(amountField, cell);
        cell.gridx = 2;
        cell.weightx = 0;
        cell.fill = GridBagConstraints.NONE;
        JLabel methodLabel = CatalogStyle.label(messages.get("customers.repayment.method"), 13, true);
        methodLabel.setLabelFor(methodChoice);
        controls.add(methodLabel, cell);
        cell.gridx = 3;
        cell.weightx = 0.5;
        cell.fill = GridBagConstraints.HORIZONTAL;
        controls.add(methodChoice, cell);
        cell.gridx = 4;
        cell.weightx = 0;
        cell.fill = GridBagConstraints.NONE;
        controls.add(reviewButton, cell);

        cell.gridy = 1;
        cell.gridx = 0;
        cell.weightx = 0;
        cell.fill = GridBagConstraints.NONE;
        referenceLabel = CatalogStyle.label(messages.get("customers.repayment.reference"), 13, true);
        referenceLabel.setLabelFor(referenceField);
        controls.add(referenceLabel, cell);
        cell.gridx = 1;
        cell.gridwidth = 4;
        cell.weightx = 1;
        cell.fill = GridBagConstraints.HORIZONTAL;
        controls.add(referenceField, cell);
        return controls;
    }

    private void buildConfirmationRows() {
        for (JLabel value : new JLabel[] {beforeValue, amountValue, afterValue, methodValue}) {
            value.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 0, 8));
        }
        GridBagConstraints cell = new GridBagConstraints();
        cell.gridx = 0;
        cell.gridy = 0;
        cell.anchor = GridBagConstraints.WEST;
        cell.insets = new Insets(2, 0, 2, 18);
        confirmation.add(CatalogStyle.label(messages.get("customers.repayment.currentDebt"), 13, false), cell);
        cell.gridx = 1;
        beforeValue.setName("repaymentBefore");
        confirmation.add(beforeValue, cell);
        cell.gridx = 2;
        confirmation.add(CatalogStyle.label(messages.get("customers.repayment.amount"), 13, false), cell);
        cell.gridx = 3;
        amountValue.setName("repaymentAmountSummary");
        confirmation.add(amountValue, cell);
        cell.gridx = 0;
        cell.gridy = 1;
        confirmation.add(CatalogStyle.label(messages.get("customers.repayment.projectedDebt"), 13, false), cell);
        cell.gridx = 1;
        afterValue.setName("repaymentAfter");
        confirmation.add(afterValue, cell);
        cell.gridx = 2;
        confirmation.add(CatalogStyle.label(messages.get("customers.repayment.method"), 13, false), cell);
        cell.gridx = 3;
        methodValue.setName("repaymentMethodSummary");
        confirmation.add(methodValue, cell);
    }

    void showCustomer(Customer customer, long currentDebt) {
        Objects.requireNonNull(customer, "customer");
        boolean customerChanged = !customer.id().equals(shownCustomerId);
        this.customer = customer;
        this.shownCustomerId = customer.id();
        if (customerChanged && !busy && review != null && !review.customerId().equals(customer.id())) {
            review = null;
            confirmation.setVisible(false);
        }
        if (pending != null && customerChanged) {
            showPendingSummary();
        } else if (recoveryBlocked) {
            confirmation.setVisible(false);
            setMessage(text("customers.repayment.recoveryError"), FeedbackStrip.Tone.ERROR);
        } else if (customerChanged && review == null) {
            setMessage("", FeedbackStrip.Tone.INFO);
        }
        updateControls();
    }

    void clearReviewIfUnconfirmed() {
        if (busy || pending != null || review == null) return;
        review = null;
        confirmation.setVisible(false);
        setMessage("", FeedbackStrip.Tone.INFO);
        updateControls();
    }

    private void loadPending() {
        if (!enabled || busy) return;
        recoveryLoaded = false;
        recoveryBlocked = false;
        updateControls();
        recoveryCompletion = new CompletableFuture<>();
        new SwingWorker<Optional<PendingRepayment>, Void>() {
            @Override protected Optional<PendingRepayment> doInBackground() throws IOException {
                return store.load();
            }

            @Override protected void done() {
                try {
                    pending = get().orElse(null);
                    recoveryLoaded = true;
                    recoveryBlocked = false;
                    if (pending == null && review == null) setMessage("", FeedbackStrip.Tone.INFO);
                    else if (pending != null) showPendingSummary();
                    onRecoveryBlockedChanged.accept(false);
                    onPendingChanged.accept(pending);
                    updateControls();
                    recoveryCompletion.complete(null);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    failRecovery(interrupted);
                } catch (ExecutionException failure) {
                    failRecovery(rootCause(failure));
                }
            }
        }.execute();
    }

    private void failRecovery(Throwable failure) {
        recoveryLoaded = true;
        recoveryBlocked = true;
        confirmation.setVisible(false);
        setMessage(text("customers.repayment.recoveryError"), FeedbackStrip.Tone.ERROR);
        retryLoadButton.setVisible(true);
        updateControls();
        recoveryCompletion.completeExceptionally(failure);
        onPendingChanged.accept(null);
        onRecoveryBlockedChanged.accept(true);
    }

    private void reviewRepayment() {
        if (!canStartNewOperation()) return;
        long amount;
        try {
            String raw = amountField.getText().strip();
            if (raw.isEmpty() || !raw.matches("[0-9]+")) throw new NumberFormatException();
            amount = Long.parseLong(raw);
            if (amount <= 0) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            setMessage(text("customers.repayment.error.amount"), FeedbackStrip.Tone.ERROR);
            amountField.requestFocusInWindow();
            return;
        }
        PaymentMethod method = (PaymentMethod) methodChoice.getSelectedItem();
        String reference = method == PaymentMethod.MOMO ? referenceField.getText().strip() : null;
        if (method == PaymentMethod.MOMO && (reference == null || reference.isEmpty())) {
            setMessage(text("customers.repayment.error.reference"), FeedbackStrip.Tone.ERROR);
            referenceField.requestFocusInWindow();
            return;
        }
        reviewButton.setEnabled(false);
        setMessage(text("customers.repayment.checking"), FeedbackStrip.Tone.INFO);
        CompletableFuture<Void> completion = new CompletableFuture<>();
        operationCompletion = completion;
        UUID customerId = customer.id();
        long requestedAmount = amount;
        PaymentMethod requestedMethod = method;
        String requestedReference = reference;
        new SwingWorker<Long, Void>() {
            @Override protected Long doInBackground() throws SQLException {
                return customers.balance(shopId, customerId);
            }

            @Override protected void done() {
                reviewButton.setEnabled(true);
                try {
                    long debtBefore = get();
                    if (!customer.id().equals(customerId)) {
                        // Another customer was opened meanwhile: never show this request on their page.
                        setMessage("", FeedbackStrip.Tone.INFO);
                    } else if (requestedAmount > debtBefore) {
                        setMessage(text("customers.repayment.error.overDebt"), FeedbackStrip.Tone.ERROR);
                        onSaved.run();
                    } else {
                        review = new PendingRepayment(UUID.randomUUID(), shopId, customerId, requestedAmount,
                                requestedMethod, requestedReference, deviceId, performedBy, debtBefore);
                        showRequest(review);
                        setMessage("", FeedbackStrip.Tone.INFO);
                    }
                    updateControls();
                    completion.complete(null);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    setMessage(text("customers.repayment.error.review"), FeedbackStrip.Tone.ERROR);
                    completion.completeExceptionally(interrupted);
                } catch (ExecutionException failure) {
                    setMessage(text("customers.repayment.error.review"), FeedbackStrip.Tone.ERROR);
                    completion.completeExceptionally(rootCause(failure));
                }
            }
        }.execute();
    }

    private void confirmRepayment() {
        if (review == null || busy) return;
        pending = review;
        review = null;
        onPendingChanged.accept(pending);
        showPendingSummary();
        submitPending();
    }

    private void cancelReview() {
        if (busy) return;
        review = null;
        confirmation.setVisible(false);
        setMessage("", FeedbackStrip.Tone.INFO);
        updateControls();
    }

    private boolean canStartNewOperation() {
        return enabled && recoveryLoaded && !recoveryBlocked && pending == null && review == null
                && !busy && customer != null;
    }

    private void submitPending() {
        if (pending == null || busy || !recoveryLoaded || recoveryBlocked || !contextMatches(pending)) return;
        PendingRepayment request = pending;
        busy = true;
        setMessage(text("customers.repayment.saving"), FeedbackStrip.Tone.INFO);
        updateControls();
        CompletableFuture<Void> completion = new CompletableFuture<>();
        operationCompletion = completion;
        new SwingWorker<Submission, Void>() {
            @Override protected Submission doInBackground() throws Exception {
                try (PendingRepaymentFileLease ignored = PendingRepaymentFileLease.acquire(store.file())) {
                    try {
                        store.save(request);
                    } catch (FilePendingRepaymentStore.ConflictException conflict) {
                        return new Submission(ResultKind.CONFLICT, null, store.load().orElse(null));
                    }
                    RepaymentResult result;
                    try {
                        result = customers.recordRepayment(request.operationId(), request.shopId(), request.customerId(),
                                request.amount(), request.method(), request.momoReference(), request.deviceId(), request.performedBy());
                    } catch (IllegalArgumentException rejected) {
                        if (!isKnownOverpayment(rejected)) throw rejected;
                        try {
                            store.clear(request.operationId());
                            return new Submission(ResultKind.REFUSED, null, null);
                        } catch (IOException cleanupFailure) {
                            return new Submission(ResultKind.REFUSED_CLEANUP_PENDING, null, null);
                        }
                    }
                    try {
                        store.clear(request.operationId());
                        return new Submission(ResultKind.CONFIRMED, result, null);
                    } catch (IOException cleanupFailure) {
                        return new Submission(ResultKind.CONFIRMED_CLEANUP_PENDING, result, null);
                    }
                }
            }

            @Override protected void done() {
                busy = false;
                try {
                    Submission result = get();
                    switch (result.kind()) {
                        case CONFIRMED -> {
                            pending = null;
                            clearReviewFields();
                            setMessage(result.result().replayed()
                                    ? text("customers.repayment.replayed") : text("customers.repayment.success"),
                                    FeedbackStrip.Tone.SUCCESS);
                            onPendingChanged.accept(null);
                            onSaved.run();
                        }
                        case CONFIRMED_CLEANUP_PENDING -> {
                            pending = request;
                            showPendingSummary();
                            setMessage(text("customers.repayment.cleanupPending"), FeedbackStrip.Tone.WARNING);
                            onSaved.run();
                        }
                        case REFUSED -> {
                            pending = null;
                            review = null;
                            confirmation.setVisible(false);
                            setMessage(text("customers.repayment.error.overDebt"), FeedbackStrip.Tone.ERROR);
                            onPendingChanged.accept(null);
                            onSaved.run();
                        }
                        case REFUSED_CLEANUP_PENDING -> {
                            pending = request;
                            showPendingSummary();
                            setMessage(text("customers.repayment.error.overDebt"), FeedbackStrip.Tone.WARNING);
                        }
                        case CONFLICT -> {
                            pending = result.existing();
                            review = null;
                            if (pending == null) {
                                recoveryBlocked = true;
                                confirmation.setVisible(false);
                                setMessage(text("customers.repayment.recoveryError"), FeedbackStrip.Tone.ERROR);
                                onRecoveryBlockedChanged.accept(true);
                            } else {
                                showPendingSummary();
                                if (customer != null && customer.id().equals(pending.customerId())) {
                                    setMessage(text("customers.repayment.otherPending"), FeedbackStrip.Tone.WARNING);
                                }
                            }
                            onPendingChanged.accept(pending);
                        }
                    }
                    updateControls();
                    completion.complete(null);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    preserveUncertainRequest(request);
                    completion.completeExceptionally(interrupted);
                } catch (ExecutionException failure) {
                    preserveUncertainRequest(request);
                    completion.completeExceptionally(rootCause(failure));
                }
            }
        }.execute();
    }

    private void preserveUncertainRequest(PendingRepayment request) {
        pending = request;
        review = null;
        showPendingSummary();
        setMessage(text("customers.repayment.uncertain"), FeedbackStrip.Tone.WARNING);
        onPendingChanged.accept(pending);
        updateControls();
    }

    private void showPendingSummary() {
        if (pending == null) return;
        if (customer != null && !customer.id().equals(pending.customerId())) {
            confirmation.setVisible(false);
            setMessage(text("customers.repayment.otherPending"), FeedbackStrip.Tone.WARNING);
            return;
        }
        showRequest(pending);
        if (!contextMatches(pending)) {
            String reason = !pending.shopId().equals(shopId) || !pending.deviceId().equals(deviceId)
                    ? text("customers.repayment.pendingOtherDevice")
                    : text("customers.repayment.pendingOtherStaff");
            setMessage(reason, FeedbackStrip.Tone.WARNING);
        } else {
            setMessage(text("customers.repayment.pending"), FeedbackStrip.Tone.WARNING);
        }
    }

    private void showRequest(PendingRepayment request) {
        beforeValue.setText(formatMoney(request.debtBefore()));
        amountValue.setText(formatMoney(request.amount()));
        afterValue.setText(formatMoney(request.projectedDebtAfter()));
        methodValue.setText(methodText(request.method()) + (request.momoReference() == null
                ? "" : " — " + request.momoReference()));
        confirmation.setVisible(true);
    }

    private void clearReviewFields() {
        review = null;
        confirmation.setVisible(false);
        amountField.setText("");
        referenceField.setText("");
    }

    private boolean contextMatches(PendingRepayment request) {
        return shopId.equals(request.shopId()) && Objects.equals(deviceId, request.deviceId())
                && Objects.equals(performedBy, request.performedBy());
    }

    private boolean isKnownOverpayment(IllegalArgumentException failure) {
        String message = failure.getMessage();
        return message != null && message.startsWith("Repayment exceeds the customer's current debt of ");
    }

    private String methodText(PaymentMethod method) {
        return messages.get(method == PaymentMethod.MOMO
                ? "customers.repayment.method.momo" : "customers.repayment.method.cash");
    }

    private void updateControls() {
        if (!enabled) return;
        boolean hasCustomer = customer != null;
        boolean canEditRequest = hasCustomer && recoveryLoaded && !recoveryBlocked && pending == null && review == null && !busy;
        amountField.setEnabled(canEditRequest);
        methodChoice.setEnabled(canEditRequest);
        boolean momo = methodChoice.getSelectedItem() == PaymentMethod.MOMO;
        boolean showReference = momo
                || pending != null && hasCustomer && customer.id().equals(pending.customerId())
                        && pending.momoReference() != null
                || review != null && review.momoReference() != null;
        referenceField.setVisible(showReference);
        if (referenceLabel != null) referenceLabel.setVisible(showReference);
        referenceField.setEnabled(canEditRequest && momo);
        reviewButton.setEnabled(canEditRequest);
        cancelReviewButton.setVisible(review != null && pending == null);
        cancelReviewButton.setEnabled(!busy);
        confirmButton.setVisible(review != null && pending == null);
        confirmButton.setEnabled(!busy);
        boolean retryMatches = pending != null && hasCustomer && customer.id().equals(pending.customerId())
                && contextMatches(pending);
        retryButton.setVisible(pending != null && hasCustomer && customer.id().equals(pending.customerId()));
        retryButton.setEnabled(retryMatches && !busy && recoveryLoaded && !recoveryBlocked);
        retryLoadButton.setVisible(recoveryBlocked);
        revalidate();
        repaint();
    }

    private void setMessage(String value, FeedbackStrip.Tone tone) {
        statusLabel.setText(value == null || value.isBlank() ? " " : value);
        feedback.setTone(tone);
        feedback.setVisible(value != null && !value.isBlank());
    }

    private String formatMoney(long amount) { return money.format(amount) + " FCFA"; }
    private String text(String key) { return messages.get(key); }
    private static Throwable rootCause(ExecutionException failure) {
        return failure.getCause() == null ? failure : failure.getCause();
    }

    boolean hasOpenWork() { return busy; }
    boolean isRecoveryBlocked() { return recoveryBlocked; }
    PendingRepayment pendingRequest() { return pending; }
    CompletionStage<Void> recoveryCompletion() { return recoveryCompletion; }
    CompletionStage<Void> operationCompletion() { return operationCompletion; }
    JTextField amountField() { return amountField; }
    JTextField referenceField() { return referenceField; }
    JLabel referenceLabel() { return referenceLabel; }
    JComboBox<PaymentMethod> methodChoice() { return methodChoice; }
    JButton reviewButton() { return reviewButton; }
    JButton confirmButton() { return confirmButton; }
    JButton cancelReviewButton() { return cancelReviewButton; }
    JButton retryButton() { return retryButton; }
    JButton retryLoadButton() { return retryLoadButton; }
    JPanel confirmationPanel() { return confirmation; }
    JLabel statusLabel() { return statusLabel; }
    JLabel beforeValue() { return beforeValue; }
    JLabel amountValue() { return amountValue; }
    JLabel afterValue() { return afterValue; }
    JLabel methodValue() { return methodValue; }
}

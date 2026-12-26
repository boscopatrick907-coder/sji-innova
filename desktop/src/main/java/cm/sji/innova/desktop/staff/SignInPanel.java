package cm.sji.innova.desktop.staff;

import cm.sji.innova.core.staff.SignInResult;
import cm.sji.innova.core.staff.StaffDirectory;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import java.awt.*;
import java.text.MessageFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.*;

/**
 * The page before the shop: the owner's account on first use, then name and PIN each time. PIN checks are
 * deliberately slow, so they run in the background. All methods must be called on the event thread.
 */
public final class SignInPanel extends JPanel {
    private static final Logger LOG = Logger.getLogger(SignInPanel.class.getName());

    private final StaffDirectory directory;
    private final UUID shopId;
    private final ResourceBundle messages;
    private final List<StaffMember> people;
    private final Consumer<StaffMember> onSignedIn;
    private final JPanel card = CatalogStyle.surface(new GridBagLayout());
    private final JTextArea feedback = new JTextArea();
    private FeedbackStrip feedbackStrip;
    private JButton submit;

    public SignInPanel(StaffDirectory directory, UUID shopId, ResourceBundle messages, List<StaffMember> people,
                       Consumer<StaffMember> onSignedIn) {
        super(new GridBagLayout());
        this.directory = directory;
        this.shopId = shopId;
        this.messages = messages;
        this.people = people;
        this.onSignedIn = onSignedIn;
        setBackground(CatalogStyle.PAPER);
        feedback.setName("signInFeedback");
        feedback.setEditable(false);
        feedback.setFocusable(false);
        feedback.setOpaque(false);
        feedback.setLineWrap(true);
        feedback.setWrapStyleWord(true);
        add(card, new GridBagConstraints());
        if (people.stream().noneMatch(StaffMember::isOwner)) showFirstOwner(); else showSignIn();
    }

    private String t(String key, Object... values) {
        String text = messages.getString(key);
        return values.length == 0 ? text : new MessageFormat(text, messages.getLocale()).format(values);
    }

    // ----- Pages -----

    private void showFirstOwner() {
        page(t("staff.first.title"), t("staff.first.hint"));
        JTextField name = field("staff.name", new JTextField(), "ownerName");
        JPasswordField pin = field("staff.pinNew", new JPasswordField(), "ownerPin");
        JPasswordField again = field("staff.pinAgain", new JPasswordField(), "ownerPinAgain");
        finish("staff.first.create", () -> {
            String chosen = chosenPin(pin, again);
            if (name.getText().isBlank()) say("staff.error.name");
            else if (chosen != null) run(() -> directory.createOwner(shopId, name.getText(), chosen), this::showCode, null);
        }, name, pin, again);
    }

    private void showSignIn() {
        page(t("staff.signIn.title"), t("staff.signIn.hint"));
        JComboBox<StaffMember> who = field("staff.name",
                new JComboBox<>(people.stream().filter(StaffMember::active).toArray(StaffMember[]::new)), "signInName");
        who.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, value instanceof StaffMember m ? m.name() : value, index, selected, focus);
            }
        });
        JPasswordField pin = field("staff.pin", new JPasswordField(), "signInPin");
        who.addActionListener(event -> pin.setText(""));
        finish("staff.signIn.action", () -> {
            String typed = new String(pin.getPassword());
            StaffMember member = (StaffMember) who.getSelectedItem();
            if (typed.isEmpty() || member == null) return;
            run(() -> directory.signIn(shopId, member.id(), typed), result -> {
                pin.setText("");
                switch (result) {
                    case SignInResult.SignedIn signedIn -> onSignedIn.accept(signedIn.member());
                    case SignInResult.WrongPin wrong -> say("staff.error.wrongPin", wrong.attemptsLeft());
                    case SignInResult.Locked locked -> say("staff.error.locked", (locked.secondsLeft() + 59) / 60);
                }
                pin.requestFocusInWindow();
            }, null);
        }, pin);
        link("staff.forgot", "forgotPin", this::showRecovery);
    }

    private void showRecovery() {
        page(t("staff.recover.title"), t("staff.recover.hint"));
        JTextField code = field("staff.recover.code", new JTextField(), "recoveryCode");
        JPasswordField pin = field("staff.pinNew", new JPasswordField(), "ownerPin");
        JPasswordField again = field("staff.pinAgain", new JPasswordField(), "ownerPinAgain");
        finish("staff.recover.action", () -> {
            String chosen = chosenPin(pin, again);
            if (chosen != null) run(() -> directory.recoverOwner(shopId, code.getText(), chosen), this::showCode, "staff.error.code");
        }, code, pin, again);
        link("staff.back", "backToSignIn", this::showSignIn);
    }

    private void showCode(StaffDirectory.OwnerAccess access) {
        page(t("staff.code.title"), t("staff.code.hint"));
        row(codeField(access.recoveryCode()), 18);
        finish("staff.code.done", () -> onSignedIn.accept(access.owner()));
    }

    /** Selectable, so it can be read out or copied, but never editable. */
    static JTextField codeField(String code) {
        JTextField shown = new JTextField(code);
        shown.setName("shownRecoveryCode");
        shown.setEditable(false);
        shown.setHorizontalAlignment(SwingConstants.CENTER);
        shown.setFont(new Font(Font.MONOSPACED, Font.BOLD, 24));
        return shown;
    }

    // ----- Building a page -----

    private void page(String title, String hint) {
        card.removeAll();
        JLabel brand = CatalogStyle.label("cella.", 34, false);
        brand.setFont(new Font(Font.SERIF, Font.PLAIN, 34));
        brand.setForeground(CatalogStyle.GREEN);
        row(brand, 14);
        row(CatalogStyle.label(title, 22, true), 6);
        JTextArea explanation = new JTextArea(hint);
        explanation.setEditable(false);
        explanation.setFocusable(false);
        explanation.setOpaque(false);
        explanation.setLineWrap(true);
        explanation.setWrapStyleWord(true);
        explanation.setForeground(CatalogStyle.MUTED);
        explanation.setSize(400, 1);      // gives the wrapped text its real height
        row(explanation, 18);
    }

    private void row(JComponent component, int gapBelow) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, gapBelow, 0);
        card.add(component, c);
    }

    private <T extends JComponent> T field(String label, T field, String name) {
        JLabel caption = CatalogStyle.label(t(label), 13, false);
        caption.setLabelFor(field);
        field.setName(name);
        field.getAccessibleContext().setAccessibleName(t(label));
        field.setPreferredSize(new Dimension(400, 38));
        row(caption, 5);
        row(field, 12);
        return field;
    }

    private void finish(String action, Runnable work, JTextField... enterSubmits) {
        submit = CatalogStyle.button(t(action), true);
        submit.setName("signInSubmit");
        submit.addActionListener(event -> work.run());
        for (JTextField field : enterSubmits) field.addActionListener(event -> submit.doClick());
        row(submit, 10);
        feedbackStrip = CatalogStyle.feedback(feedback, FeedbackStrip.Tone.ERROR);
        feedbackStrip.setVisible(false);
        feedback.setText("");
        feedback.setSize(340, 1);
        row(feedbackStrip, 0);
        card.revalidate();
        card.repaint();
        Component first = enterSubmits.length == 0 ? submit : enterSubmits[0];
        SwingUtilities.invokeLater(first::requestFocusInWindow);
    }

    private void link(String text, String name, Runnable open) {
        JButton link = new JButton(t(text));
        link.setName(name);
        link.setBorderPainted(false);
        link.setContentAreaFilled(false);
        link.setForeground(CatalogStyle.GREEN);
        link.addActionListener(event -> { if (submit.isEnabled()) open.run(); });
        row(link, 0);
    }

    // ----- Working -----

    private String chosenPin(JPasswordField pin, JPasswordField again) {
        String problem = pinProblem(pin, again);
        if (problem != null) { say(problem); return null; }
        return new String(pin.getPassword());
    }

    /** The message key of what is wrong with a new PIN typed twice, or null. */
    static String pinProblem(JPasswordField pin, JPasswordField again) {
        if (!StaffDirectory.acceptablePin(new String(pin.getPassword()))) return "staff.error.pinRule";
        return Arrays.equals(pin.getPassword(), again.getPassword()) ? null : "staff.error.pinMismatch";
    }

    private void say(String key, Object... values) {
        feedback.setText(t(key, values));
        feedbackStrip.setVisible(true);
        card.revalidate();
        card.repaint();
    }

    /** @param refusedKey what to say when the directory refuses the input, or null for the general message */
    private <T> void run(Callable<T> work, Consumer<T> then, String refusedKey) {
        if (!submit.isEnabled()) return;
        submit.setEnabled(false);
        feedbackStrip.setVisible(false);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return work.call(); }
            @Override protected void done() {
                submit.setEnabled(true);
                try {
                    then.accept(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException failure) {
                    boolean refused = refusedKey != null && failure.getCause() instanceof IllegalArgumentException;
                    if (!refused) LOG.log(Level.WARNING, "Sign-in step failed", failure.getCause());
                    say(refused ? refusedKey : "staff.error.failed");
                }
            }
        }.execute();
    }
}

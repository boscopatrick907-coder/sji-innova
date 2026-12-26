package cm.sji.innova.desktop.staff;

import cm.sji.innova.core.staff.StaffDirectory;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import java.awt.*;
import java.text.MessageFormat;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** The owner's page for the people who sign in. The staff directory checks the owner again on every change. */
public final class StaffPanel extends JPanel {
    private static final Logger LOG = Logger.getLogger(StaffPanel.class.getName());

    private final StaffDirectory directory;
    private final StaffMember owner;
    private final ResourceBundle messages;
    private final DefaultTableModel model;
    private final JTable table;
    private final JTextField name = new JTextField();
    private final JPasswordField pin = new JPasswordField(), again = new JPasswordField();
    private final JPasswordField newPin = new JPasswordField(), newAgain = new JPasswordField();
    private final JButton add, change, access, renew;
    private final JTextArea feedback = new JTextArea(" ");
    private final FeedbackStrip strip;
    private final JTextField code = SignInPanel.codeField("");
    private List<StaffMember> people = List.of();
    private boolean busy;

    public StaffPanel(StaffDirectory directory, StaffMember owner, ResourceBundle messages) {
        super(new BorderLayout(0, 18));
        this.directory = directory;
        this.owner = owner;
        this.messages = messages;
        setBackground(CatalogStyle.PAPER);
        setBorder(BorderFactory.createEmptyBorder(22, 30, 18, 30));
        JPanel titles = CatalogStyle.panel(new BorderLayout(0, 7));
        titles.add(CatalogStyle.label(t("staff.title"), 28, true), BorderLayout.NORTH);
        JLabel subtitle = CatalogStyle.label(t("staff.subtitle"), 13, false);
        subtitle.setForeground(CatalogStyle.MUTED);
        titles.add(subtitle, BorderLayout.CENTER);
        add(titles, BorderLayout.NORTH);

        model = new DefaultTableModel(new String[] {t("staff.name"), t("staff.role"), t("staff.status")}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        table = new JTable(model);
        table.setName("staffTable");
        table.setRowHeight(40);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        JPanel list = CatalogStyle.tableCard(t("staff.people"), table);
        list.setPreferredSize(new Dimension(600, 230));

        add = button("staff.add", "addCashier", true, this::addCashier);
        change = button("staff.changePin", "changePin", false, this::changePin);
        access = button("staff.deactivate", "toggleAccess", false, this::toggleAccess);
        renew = button("staff.renewCode", "renewCode", false, this::renewCode);
        code.setVisible(false);

        JPanel adding = form(t("staff.addTitle"));
        field(adding, "staff.name", name, "cashierName");
        field(adding, "staff.pinNew", pin, "cashierPin");
        field(adding, "staff.pinAgain", again, "cashierPinAgain");
        line(adding, add);
        JPanel managing = form(t("staff.selectedTitle"));
        field(managing, "staff.pinNew", newPin, "changedPin");
        field(managing, "staff.pinAgain", newAgain, "changedPinAgain");
        line(managing, change);
        line(managing, access);
        line(managing, renew);
        line(managing, code);

        for (JPanel form : List.of(adding, managing)) {     // both cards start at the top
            GridBagConstraints rest = new GridBagConstraints();
            rest.gridx = 0;
            rest.weighty = 1;
            form.add(Box.createGlue(), rest);
        }
        JPanel forms = CatalogStyle.panel(new GridLayout(1, 2, 16, 0));
        forms.add(adding);
        forms.add(managing);
        JPanel content = CatalogStyle.panel(new BorderLayout(0, 16));
        content.add(list, BorderLayout.NORTH);
        JPanel top = CatalogStyle.panel(new BorderLayout());
        top.add(forms, BorderLayout.NORTH);
        content.add(top, BorderLayout.CENTER);
        add(CatalogStyle.scrollContent(content, 600), BorderLayout.CENTER);

        feedback.setName("staffFeedback");
        feedback.setEditable(false);
        feedback.setFocusable(false);
        feedback.setOpaque(false);
        feedback.setLineWrap(true);
        feedback.setWrapStyleWord(true);
        strip = CatalogStyle.feedback(feedback, FeedbackStrip.Tone.INFO);
        strip.setVisible(false);
        add(strip, BorderLayout.SOUTH);
        updateButtons();
    }

    private String t(String key, Object... values) {
        String text = messages.getString(key);
        return values.length == 0 ? text : new MessageFormat(text, messages.getLocale()).format(values);
    }

    private JButton button(String text, String name, boolean primary, Runnable action) {
        JButton button = CatalogStyle.button(t(text), primary);
        button.setName(name);
        button.addActionListener(event -> action.run());
        return button;
    }

    private static JPanel form(String title) {
        JPanel form = CatalogStyle.surface(new GridBagLayout());
        line(form, CatalogStyle.label(title, 18, true));
        return form;
    }

    private static void line(JPanel form, JComponent component) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, component instanceof JLabel ? 5 : 10, 0);
        form.add(component, c);
    }

    private void field(JPanel form, String label, JTextField field, String name) {
        JLabel caption = CatalogStyle.label(t(label), 13, false);
        caption.setLabelFor(field);
        field.setName(name);
        field.getAccessibleContext().setAccessibleName(t(label));
        field.putClientProperty("JComponent.minimumHeight", 36);
        line(form, caption);
        line(form, field);
    }

    /** Reads the staff again. Called each time the page opens; it also takes a shown recovery code off screen. */
    public void reload() {
        code.setVisible(false);
        code.setText("");
        strip.setVisible(false);
        run(() -> null, ignored -> { });
    }

    public boolean hasOpenWork() { return busy; }

    private StaffMember selected() {
        int row = table.getSelectedRow();
        return row < 0 || row >= people.size() ? null : people.get(row);
    }

    private void updateButtons() {
        StaffMember member = selected();
        add.setEnabled(!busy);
        renew.setEnabled(!busy);
        change.setEnabled(!busy && member != null);
        access.setEnabled(!busy && member != null && !member.isOwner());
        access.setText(t(member == null || member.active() ? "staff.deactivate" : "staff.reactivate"));
    }

    private void addCashier() {
        String problem = name.getText().isBlank() ? "staff.error.name" : SignInPanel.pinProblem(pin, again);
        if (problem != null) { tell(FeedbackStrip.Tone.ERROR, t(problem)); return; }
        String who = name.getText().strip(), secret = new String(pin.getPassword());
        run(() -> directory.addCashier(owner.shopId(), owner.id(), who, secret), added -> {
            name.setText("");
            pin.setText("");
            again.setText("");
            tell(FeedbackStrip.Tone.SUCCESS, t("staff.added", who));
        });
    }

    private void changePin() {
        StaffMember member = selected();
        String problem = SignInPanel.pinProblem(newPin, newAgain);
        if (problem != null) { tell(FeedbackStrip.Tone.ERROR, t(problem)); return; }
        String secret = new String(newPin.getPassword());
        run(() -> { directory.changePin(owner.shopId(), owner.id(), member.id(), secret); return null; }, done -> {
            newPin.setText("");
            newAgain.setText("");
            tell(FeedbackStrip.Tone.SUCCESS, t("staff.pinChanged", member.name()));
        });
    }

    private void toggleAccess() {
        StaffMember member = selected();
        run(() -> { directory.setActive(owner.shopId(), owner.id(), member.id(), !member.active()); return null; },
                done -> tell(FeedbackStrip.Tone.SUCCESS, t(member.active() ? "staff.deactivated" : "staff.reactivated", member.name())));
    }

    private void renewCode() {
        run(() -> directory.newRecoveryCode(owner.shopId(), owner.id()), renewed -> {
            code.setText(renewed);
            code.setVisible(true);
            tell(FeedbackStrip.Tone.WARNING, t("staff.code.hint"));
        });
    }

    private void tell(FeedbackStrip.Tone tone, String text) {
        strip.setTone(tone);
        feedback.setText(text);
        strip.setVisible(true);
        revalidate();
        repaint();
    }

    private record Answer<T>(T value, List<StaffMember> people) { }

    private <T> void run(Callable<T> work, java.util.function.Consumer<T> then) {
        if (busy) return;
        busy = true;
        updateButtons();
        new SwingWorker<Answer<T>, Void>() {
            @Override protected Answer<T> doInBackground() throws Exception {
                T value = work.call();
                return new Answer<>(value, directory.list(owner.shopId()));
            }
            @Override protected void done() {
                busy = false;
                try {
                    Answer<T> answer = get();
                    show(answer.people());
                    then.accept(answer.value());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException failure) {
                    boolean nameTaken = failure.getCause() instanceof IllegalArgumentException;
                    if (!nameTaken) LOG.log(Level.WARNING, "Staff change failed", failure.getCause());
                    tell(FeedbackStrip.Tone.ERROR, t(nameTaken ? "staff.error.nameTaken" : "staff.error.failed"));
                }
                updateButtons();
            }
        }.execute();
    }

    private void show(List<StaffMember> latest) {
        int row = table.getSelectedRow();
        people = latest;
        model.setRowCount(0);
        for (StaffMember member : people) {
            model.addRow(new Object[] {member.name(), t(member.isOwner() ? "staff.owner" : "staff.cashier"),
                    t(member.active() ? "staff.active" : "staff.inactive")});
        }
        if (row >= 0 && row < people.size()) table.setRowSelectionInterval(row, row);
    }
}

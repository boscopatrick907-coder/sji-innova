package cm.sji.innova.desktop.sales;

import cm.sji.innova.desktop.catalog.CatalogStyle;
import java.awt.BorderLayout;
import java.awt.Font;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/**
 * C3a: the question asked before a sale is saved. It takes the place of the products, which are locked at that
 * moment, so the whole basket stays visible beside it. Its buttons are not where Encaisser was: the second click of
 * a double click confirms nothing. {@link SalesPanel} owns the buttons and decides when they can be used. All
 * methods must be called on the Swing event thread.
 */
final class PaymentPanel extends JPanel {
    private final JTextArea question = new JTextArea(2, 20);

    PaymentPanel(String title, JButton back, JButton confirm) {
        super(new BorderLayout());
        setOpaque(false);
        question.setName("salesQuestion");
        question.setEditable(false);
        question.setFocusable(false);
        question.setOpaque(false);
        question.setLineWrap(true);
        question.setWrapStyleWord(true);
        question.setBorder(BorderFactory.createEmptyBorder());
        question.setForeground(CatalogStyle.INK);
        question.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));

        JPanel buttons = CatalogStyle.panel(new BorderLayout(10, 0));
        buttons.add(Objects.requireNonNull(back, "back"), BorderLayout.WEST);
        buttons.add(Objects.requireNonNull(confirm, "confirm"), BorderLayout.CENTER);

        JPanel card = CatalogStyle.surface(new BorderLayout(0, 14));
        card.add(CatalogStyle.label(title, 20, true), BorderLayout.NORTH);
        card.add(question, BorderLayout.CENTER);
        card.add(buttons, BorderLayout.SOUTH);
        add(card, BorderLayout.CENTER);
    }

    void ask(String text) { question.setText(text); }
}

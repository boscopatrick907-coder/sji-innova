package cm.sji.innova.desktop.sales;

import cm.sji.innova.desktop.catalog.CatalogStyle;
import cm.sji.innova.desktop.catalog.FeedbackStrip;
import java.awt.BorderLayout;
import java.awt.GridBagLayout;
import java.util.Objects;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

/**
 * C2: one sentence and one button at the top of a page, about a cancellation left unfinished. The till and the
 * history each have one and show the same notice. It takes no room while there is nothing to say. All methods must
 * be called on the Swing event thread.
 */
final class NoticeBar extends JPanel {
    /** What to say. {@code button} and {@code action} are null together, for a notice with nothing to click. */
    record Notice(FeedbackStrip.Tone tone, String text, String button, Runnable action) {
        Notice {
            Objects.requireNonNull(tone, "tone");
            Objects.requireNonNull(text, "text");
            if ((button == null) != (action == null)) throw new IllegalArgumentException("A button needs its action");
        }
    }

    private final JTextArea text = new JTextArea(1, 30);
    private final JButton button = CatalogStyle.button(" ", false);
    private final JPanel buttonPlace = CatalogStyle.panel(new GridBagLayout());     // keeps the button its own size
    private final FeedbackStrip strip = CatalogStyle.feedback(text, FeedbackStrip.Tone.INFO);
    private Runnable action = () -> { };

    /** {@code name} starts the names of its text and its button, for tests. */
    NoticeBar(String name) {
        super(new BorderLayout());
        setOpaque(false);
        text.setName(name + "Text");
        text.setEditable(false);
        text.setFocusable(false);
        text.setOpaque(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        button.setName(name + "Button");
        button.addActionListener(event -> action.run());
        buttonPlace.add(button);
        strip.add(buttonPlace, BorderLayout.EAST);
        add(strip, BorderLayout.CENTER);
        show(null);
    }

    /** Shows this notice, or nothing if it is null. */
    void show(Notice notice) {
        setVisible(notice != null);
        text.setText(notice == null ? "" : notice.text());
        if (notice != null) {
            strip.setTone(notice.tone());
            buttonPlace.setVisible(notice.button() != null);
            button.setText(notice.button() == null ? " " : notice.button());
            action = notice.action() == null ? () -> { } : notice.action();
        }
        // Wrapped text only knows its height once it has a width, so lay it out a second time.
        SwingUtilities.invokeLater(text::revalidate);
        revalidate();
        repaint();
    }
}

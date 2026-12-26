package cm.sji.innova.desktop.staff;

import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import javax.swing.Icon;

/** The Staff entry's icon in the sidebar: one person, 20px, in the label's colour and line weight. */
public final class StaffIcon implements Icon {
    @Override public int getIconWidth() { return 20; }

    @Override public int getIconHeight() { return 20; }

    @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x, y);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(component.getForeground());
        g.setStroke(new BasicStroke(1.3f));
        g.draw(new Ellipse2D.Double(6.5, 2.5, 7, 7));
        g.draw(new Arc2D.Double(3, 12, 14, 12, 0, 180, Arc2D.CHORD));
        g.dispose();
    }
}

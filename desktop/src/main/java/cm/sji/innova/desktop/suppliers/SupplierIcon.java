package cm.sji.innova.desktop.suppliers;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import javax.swing.Icon;

/** The Suppliers entry's icon in the sidebar: a delivery van, 20px, in the label's colour and line weight. */
public final class SupplierIcon implements Icon {
    @Override public int getIconWidth() { return 20; }

    @Override public int getIconHeight() { return 20; }

    @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x, y);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(component.getForeground());
        g.setStroke(new BasicStroke(1.3f));
        g.drawRect(1, 4, 11, 10);
        g.drawPolyline(new int[] {12, 16, 19, 19, 12}, new int[] {7, 7, 10, 14, 14}, 5);
        g.draw(new Ellipse2D.Double(3, 13, 4, 4));
        g.draw(new Ellipse2D.Double(13, 13, 4, 4));
        g.dispose();
    }
}

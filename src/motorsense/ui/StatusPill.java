package motorsense.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Rounded semantic status pill component rendered with anti-aliased Graphics2D.
 */
public class StatusPill extends JLabel {
    private static final long serialVersionUID = 1L;

    private Color fillColor;
    private Color borderColor;
    private int cornerRadius = 14;

    public StatusPill(String text, Color textColor, Color fillColor, Color borderColor) {
        super(text, SwingConstants.CENTER);
        this.fillColor = fillColor;
        this.borderColor = borderColor;
        setForeground(textColor);
        setFont(Theme.FONT_BADGE);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
    }

    public void setColors(Color textColor, Color fillColor, Color borderColor) {
        setForeground(textColor);
        this.fillColor = fillColor;
        this.borderColor = borderColor;
        repaint();
    }

    public void setPillStyle(String text, Color textColor, Color fillColor, Color borderColor) {
        setText(text);
        setColors(textColor, fillColor, borderColor);
    }

    public void setLargeStyle(Font font, int cornerRadius, int padV, int padH) {
        setFont(font);
        this.cornerRadius = cornerRadius;
        setBorder(BorderFactory.createEmptyBorder(padV, padH, padV, padH));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();

            g2.setColor(fillColor);
            g2.fillRoundRect(0, 0, w - 1, h - 1, cornerRadius, cornerRadius);

            g2.setColor(borderColor);
            g2.drawRoundRect(0, 0, w - 1, h - 1, cornerRadius, cornerRadius);
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}

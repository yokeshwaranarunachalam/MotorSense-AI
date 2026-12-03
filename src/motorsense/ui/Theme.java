package motorsense.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.border.Border;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicToggleButtonUI;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Light-Mode Enterprise Design System constants, typography scale, and
 * high-contrast Linux-safe Swing button/panel factories for MOTORSENSE AI.
 */
public final class Theme {
    private Theme() {
    }

    // ---- Surface & Canvas Colors ----
    public static final Color BG_CANVAS = new Color(0xF4, 0xF6, 0xF9);
    public static final Color BG_SURFACE = new Color(0xFF, 0xFF, 0xFF);
    public static final Color BG_SUBTLE = new Color(0xF8, 0xFA, 0xFC);
    public static final Color BORDER = new Color(0xE2, 0xE8, 0xF0);
    public static final Color BORDER_STRONG = new Color(0xCB, 0xD5, 0xE1);
    public static final Color GRIDLINE = new Color(0xF1, 0xF5, 0xF9);

    // ---- Text Colors ----
    public static final Color TEXT_PRIMARY = new Color(0x0F, 0x17, 0x2A);
    public static final Color TEXT_BUTTON = new Color(0x1E, 0x29, 0x3B);
    public static final Color TEXT_HEADER = new Color(0x33, 0x41, 0x55);
    public static final Color TEXT_SECONDARY = new Color(0x64, 0x74, 0x8B);
    public static final Color TEXT_DISABLED = new Color(0x94, 0xA3, 0xB8);

    // ---- Brand Accent Colors ----
    public static final Color BRAND_BLUE = new Color(0x25, 0x63, 0xEB);
    public static final Color BRAND_BLUE_DARK = new Color(0x1D, 0x4E, 0xD8);
    public static final Color BRAND_BLUE_FILL = new Color(0xEF, 0xF6, 0xFF);
    public static final Color BRAND_BLUE_BORDER = new Color(0x93, 0xC5, 0xFD);
    public static final Color BRAND_BLUE_BADGE_BORDER = new Color(0xBF, 0xDB, 0xFE);
    public static final Color BRAND_BLUE_AREA = new Color(37, 99, 235, 28);

    // ---- Semantic Status Colors ----
    public static final Color NORMAL_TEXT = new Color(0x04, 0x78, 0x57);
    public static final Color NORMAL_FILL = new Color(0xEC, 0xFD, 0xF5);
    public static final Color NORMAL_BORDER = new Color(0xA7, 0xF3, 0xD0);

    public static final Color ABNORMAL_TEXT = new Color(0xB9, 0x1C, 0x1C);
    public static final Color ABNORMAL_FILL = new Color(0xFE, 0xF2, 0xF2);
    public static final Color ABNORMAL_BORDER = new Color(0xF8, 0x71, 0x71);

    public static final Color WARN_TEXT = new Color(0xB4, 0x53, 0x09);
    public static final Color WARN_FILL = new Color(0xFF, 0xFB, 0xEB);
    public static final Color WARN_BORDER = new Color(0xFD, 0xE6, 0x8A);

    public static final Color OFFLINE_TEXT = new Color(0x47, 0x55, 0x69);
    public static final Color OFFLINE_FILL = new Color(0xF1, 0xF5, 0xF9);
    public static final Color OFFLINE_BORDER = new Color(0xCB, 0xD5, 0xE1);

    // ---- Balanced Typography Hierarchy (+2pt to +3pt refined scale) ----
    public static final Font FONT_APP_TITLE = new Font("SansSerif", Font.BOLD, 22);
    public static final Font FONT_BADGE = new Font("SansSerif", Font.BOLD, 11);
    public static final Font FONT_SUBTITLE = new Font("SansSerif", Font.PLAIN, 13);
    public static final Font FONT_ACTION = new Font("SansSerif", Font.BOLD, 12).deriveFont(12.5f);
    public static final Font FONT_CARD_TITLE = new Font("SansSerif", Font.BOLD, 11).deriveFont(11.5f);
    public static final Font FONT_KPI_VALUE = new Font("SansSerif", Font.BOLD, 30);
    public static final Font FONT_KPI_SUBTITLE = new Font("SansSerif", Font.PLAIN, 12).deriveFont(12.5f);
    public static final Font FONT_HEALTH_PILL = new Font("SansSerif", Font.BOLD, 15);
    public static final Font FONT_CHART_TITLE = new Font("SansSerif", Font.BOLD, 12).deriveFont(12.5f);
    public static final Font FONT_CHART_AXIS = new Font("SansSerif", Font.PLAIN, 11).deriveFont(11.5f);
    public static final Font FONT_DS_READOUT = new Font("SansSerif", Font.BOLD, 14);
    public static final Font FONT_BODY = new Font("SansSerif", Font.PLAIN, 12);
    public static final Font FONT_BODY_BOLD = new Font("SansSerif", Font.BOLD, 12);
    public static final Font FONT_TABLE = new Font("SansSerif", Font.PLAIN, 12).deriveFont(12.5f);
    public static final Font FONT_TABLE_HEADER = new Font("SansSerif", Font.BOLD, 12).deriveFont(12.5f);
    public static final Font FONT_FOOTER = new Font("SansSerif", Font.PLAIN, 12);

    public static Border createCardBorder() {
        return createCardBorder(14);
    }

    public static Border createCardBorder(int padding) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1),
                BorderFactory.createEmptyBorder(padding, padding, padding, padding)
        );
    }

    public static JPanel createCardPanel() {
        return createCardPanel(14);
    }

    public static JPanel createCardPanel(int padding) {
        JPanel panel = new JPanel();
        panel.setBackground(BG_SURFACE);
        panel.setBorder(createCardBorder(padding));
        return panel;
    }

    public static JLabel createCardHeaderLabel(String text) {
        JLabel label = new JLabel(text.toUpperCase());
        label.setFont(FONT_CARD_TITLE);
        label.setForeground(TEXT_SECONDARY);
        return label;
    }

    /**
     * Creates a crisp high-contrast button that overrides GTK/Metal wash-out on Ubuntu Linux.
     */
    public static JButton createActionButton(String text, Color textColor, Color bgColor, Color borderColor, Font font) {
        return new HighContrastButton(text, textColor, bgColor, borderColor, font);
    }

    /**
     * Creates a crisp high-contrast toggle button that stays vivid royal blue when selected.
     */
    public static JToggleButton createSimulatorToggle(String text, Font font) {
        return new HighContrastToggleButton(text, font);
    }

    public static void updateAckButtonState(JButton button, boolean hasPending) {
        if (button instanceof HighContrastButton) {
            HighContrastButton hcb = (HighContrastButton) button;
            if (hasPending) {
                hcb.setPalette(BRAND_BLUE_DARK, BRAND_BLUE_FILL, BRAND_BLUE_BORDER);
            } else {
                hcb.setPalette(TEXT_DISABLED, BG_SUBTLE, BORDER);
            }
            hcb.setEnabled(hasPending);
        }
    }

    private static class HighContrastButton extends JButton {
        private static final long serialVersionUID = 1L;
        private Color textColor;
        private Color bgColor;
        private Color borderColor;

        HighContrastButton(String text, Color textColor, Color bgColor, Color borderColor, Font font) {
            super(text);
            this.textColor = textColor;
            this.bgColor = bgColor;
            this.borderColor = borderColor;
            setUI(new BasicButtonUI());
            setFont(font);
            setForeground(textColor);
            setBackground(bgColor);
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        }

        void setPalette(Color textColor, Color bgColor, Color borderColor) {
            this.textColor = textColor;
            this.bgColor = bgColor;
            this.borderColor = borderColor;
            setForeground(textColor);
            setBackground(bgColor);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                Color fill = bgColor;
                if (!isEnabled()) {
                    fill = BG_SUBTLE;
                } else if (getModel().isPressed()) {
                    fill = bgColor.darker();
                } else if (getModel().isRollover()) {
                    fill = blend(bgColor, BORDER, 0.25f);
                }

                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);

                g2.setColor(isEnabled() ? borderColor : BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            } finally {
                g2.dispose();
            }
            setForeground(isEnabled() ? textColor : TEXT_DISABLED);
            super.paintComponent(g);
        }
    }

    private static class HighContrastToggleButton extends JToggleButton {
        private static final long serialVersionUID = 1L;

        HighContrastToggleButton(String text, Font font) {
            super(text);
            setUI(new BasicToggleButtonUI());
            setFont(font);
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            setForeground(TEXT_BUTTON);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                boolean active = isSelected();
                Color fill = active ? BRAND_BLUE : BG_SURFACE;
                Color border = active ? BRAND_BLUE_DARK : BORDER_STRONG;
                if (getModel().isPressed()) {
                    fill = active ? BRAND_BLUE_DARK : BG_SUBTLE;
                } else if (getModel().isRollover()) {
                    fill = active ? new Color(0x1E, 0x56, 0xD9) : BG_SUBTLE;
                }

                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);

                g2.setColor(border);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            } finally {
                g2.dispose();
            }
            setForeground(isSelected() ? Color.WHITE : TEXT_BUTTON);
            super.paintComponent(g);
        }
    }

    private static Color blend(Color c1, Color c2, float ratio) {
        float inv = 1.0f - ratio;
        int r = Math.round(c1.getRed() * inv + c2.getRed() * ratio);
        int g = Math.round(c1.getGreen() * inv + c2.getGreen() * ratio);
        int b = Math.round(c1.getBlue() * inv + c2.getBlue() * ratio);
        return new Color(r, g, b);
    }
}

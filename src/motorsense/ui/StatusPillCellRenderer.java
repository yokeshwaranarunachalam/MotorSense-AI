package motorsense.ui;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;
import java.awt.Component;
import java.awt.GridBagLayout;

/**
 * Custom JTable cell renderer that displays a clean semantic StatusPill inside status cells
 * while preserving alternating light-mode row backgrounds.
 */
public class StatusPillCellRenderer extends JPanel implements TableCellRenderer {
    private static final long serialVersionUID = 1L;

    private final StatusPill pill = new StatusPill("NORMAL",
            Theme.NORMAL_TEXT, Theme.NORMAL_FILL, Theme.NORMAL_BORDER);

    public StatusPillCellRenderer() {
        super(new GridBagLayout());
        setOpaque(true);
        setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        pill.setLargeStyle(Theme.FONT_CARD_TITLE, 12, 3, 10);
        add(pill);
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        String status = (value == null) ? "UNKNOWN" : value.toString().trim().toUpperCase();
        if ("NORMAL".equals(status)) {
            pill.setPillStyle("NORMAL", Theme.NORMAL_TEXT, Theme.NORMAL_FILL, Theme.NORMAL_BORDER);
        } else if ("ABNORMAL".equals(status)) {
            pill.setPillStyle("ABNORMAL", Theme.ABNORMAL_TEXT, Theme.ABNORMAL_FILL, Theme.ABNORMAL_BORDER);
        } else {
            pill.setPillStyle(status, Theme.WARN_TEXT, Theme.WARN_FILL, Theme.WARN_BORDER);
        }

        if (isSelected) {
            setBackground(Theme.BRAND_BLUE_FILL);
        } else {
            setBackground((row % 2 == 0) ? Theme.BG_SURFACE : Theme.BG_SUBTLE);
        }
        return this;
    }
}

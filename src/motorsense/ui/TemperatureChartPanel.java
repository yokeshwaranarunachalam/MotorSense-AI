package motorsense.ui;

import motorsense.Reading;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Path2D;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;

/**
 * Custom Java2D time-series trend chart plotting up to 60 chronological readings
 * from the CircularReadingQueue buffer against the 110.0 C alert threshold.
 */
public class TemperatureChartPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final double MIN_TEMP = 20.0;
    private static final double MAX_TEMP = 140.0;
    private static final double ALERT_THRESHOLD = 110.0;
    private static final DateTimeFormatter AXIS_TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private List<Reading> readings = Collections.emptyList();

    public TemperatureChartPanel() {
        setBackground(Theme.BG_SURFACE);
        setOpaque(true);
        setPreferredSize(new Dimension(640, 290));
    }

    public void setReadings(List<Reading> chronologicalReadings) {
        this.readings = (chronologicalReadings == null) ? Collections.emptyList() : chronologicalReadings;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int width = getWidth();
            int height = getHeight();

            int padLeft = 58;
            int padRight = 18;
            int padTop = 18;
            int padBottom = 34;

            int plotW = Math.max(40, width - padLeft - padRight);
            int plotH = Math.max(40, height - padTop - padBottom);

            // White plot background
            g2.setColor(Theme.BG_SURFACE);
            g2.fillRect(padLeft, padTop, plotW, plotH);

            // Horizontal dashed gridlines every 20 C (20 C to 140 C)
            Stroke defaultStroke = g2.getStroke();
            Stroke dashedGrid = new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10.0f, new float[]{4.0f, 4.0f}, 0.0f);

            g2.setFont(Theme.FONT_CHART_AXIS);
            FontMetrics fm = g2.getFontMetrics();

            for (int temp = 20; temp <= 140; temp += 20) {
                int y = tempToY(temp, padTop, plotH);
                g2.setColor(Theme.BORDER);
                g2.setStroke(dashedGrid);
                g2.drawLine(padLeft, y, padLeft + plotW, y);

                String label = temp + " °C";
                int labelW = fm.stringWidth(label);
                g2.setColor(Theme.TEXT_SECONDARY);
                g2.setStroke(defaultStroke);
                g2.drawString(label, padLeft - labelW - 8, y + (fm.getAscent() / 2) - 1);
            }

            // Plot border axes
            g2.setColor(Theme.BORDER);
            g2.setStroke(defaultStroke);
            g2.drawRect(padLeft, padTop, plotW, plotH);

            // Dashed crimson Alert Threshold line at 110.0 C
            int threshY = tempToY(ALERT_THRESHOLD, padTop, plotH);
            Stroke dashedThresh = new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10.0f, new float[]{6.0f, 4.0f}, 0.0f);
            g2.setColor(Theme.ABNORMAL_TEXT);
            g2.setStroke(dashedThresh);
            g2.drawLine(padLeft, threshY, padLeft + plotW, threshY);

            g2.setStroke(defaultStroke);
            String threshLabel = "Alert Threshold (110.0 °C)";
            int threshLabelW = fm.stringWidth(threshLabel);
            g2.drawString(threshLabel, padLeft + plotW - threshLabelW - 6, threshY - 5);

            // Empty state when zero readings exist
            if (readings.isEmpty()) {
                String msg = "Waiting for telemetry... Start FakeSender or click 'Demo Simulator: OFF' above";
                g2.setFont(Theme.FONT_KPI_SUBTITLE);
                FontMetrics msgFm = g2.getFontMetrics();
                int msgW = msgFm.stringWidth(msg);
                g2.setColor(Theme.TEXT_SECONDARY);
                g2.drawString(msg, padLeft + Math.max(0, (plotW - msgW) / 2), padTop + plotH / 2);
                return;
            }

            int n = readings.size();
            int[] xs = new int[n];
            int[] ys = new int[n];

            for (int i = 0; i < n; i++) {
                double ratio = (n == 1) ? 0.5 : ((double) i / (n - 1));
                xs[i] = padLeft + (int) Math.round(ratio * plotW);
                ys[i] = tempToY(readings.get(i).getTemperatureC(), padTop, plotH);
            }

            // Soft translucent blue area fill underneath
            if (n >= 2) {
                Path2D area = new Path2D.Double();
                area.moveTo(xs[0], padTop + plotH);
                for (int i = 0; i < n; i++) {
                    area.lineTo(xs[i], ys[i]);
                }
                area.lineTo(xs[n - 1], padTop + plotH);
                area.closePath();
                g2.setColor(Theme.BRAND_BLUE_AREA);
                g2.fill(area);

                // Smooth 2.5px royal-blue line stroke
                Path2D line = new Path2D.Double();
                line.moveTo(xs[0], ys[0]);
                for (int i = 1; i < n; i++) {
                    line.lineTo(xs[i], ys[i]);
                }
                g2.setColor(Theme.BRAND_BLUE);
                g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(line);
            }

            // 6px circular markers (emerald for NORMAL, crimson for ABNORMAL)
            g2.setStroke(defaultStroke);
            for (int i = 0; i < n; i++) {
                Reading r = readings.get(i);
                boolean isAbn = "ABNORMAL".equalsIgnoreCase(r.getStatus());
                g2.setColor(isAbn ? Theme.ABNORMAL_TEXT : Theme.NORMAL_TEXT);
                g2.fillOval(xs[i] - 3, ys[i] - 3, 6, 6);
                g2.setColor(Color.WHITE);
                g2.drawOval(xs[i] - 3, ys[i] - 3, 6, 6);
            }

            // X-axis time/sequence labels (first, middle, last)
            g2.setFont(Theme.FONT_CHART_AXIS);
            g2.setColor(Theme.TEXT_SECONDARY);
            drawXLabel(g2, readings.get(0), xs[0], padTop + plotH + 16, padLeft, padLeft + plotW);
            if (n >= 5) {
                int mid = n / 2;
                drawXLabel(g2, readings.get(mid), xs[mid], padTop + plotH + 16, padLeft, padLeft + plotW);
            }
            if (n >= 2) {
                drawXLabel(g2, readings.get(n - 1), xs[n - 1], padTop + plotH + 16, padLeft, padLeft + plotW);
            }
        } finally {
            g2.dispose();
        }
    }

    private void drawXLabel(Graphics2D g2, Reading r, int centerX, int y, int minX, int maxX) {
        String label = (r.getRecordedAt() != null) ? AXIS_TIME_FMT.format(r.getRecordedAt()) : ("#" + r.getId());
        FontMetrics fm = g2.getFontMetrics();
        int w = fm.stringWidth(label);
        int x = Math.max(minX, Math.min(maxX - w, centerX - w / 2));
        g2.drawString(label, x, y);
    }

    private static int tempToY(double temp, int padTop, int plotH) {
        double clamped = Math.max(MIN_TEMP, Math.min(MAX_TEMP, temp));
        double norm = (clamped - MIN_TEMP) / (MAX_TEMP - MIN_TEMP);
        return padTop + plotH - (int) Math.round(norm * plotH);
    }
}

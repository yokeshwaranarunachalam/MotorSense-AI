package motorsense;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicToggleButtonUI;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * MOTORSENSE AI — Executive Light-Mode Engine Telemetry & Anomaly Monitoring Cockpit.
 * Self-contained pure-Java Swing + Graphics2D interface animated at 50 FPS via javax.swing.Timer,
 * backed by Java RMI (MonitorService), JDBC/MySQL, and custom Data Structures.
 *
 * Keyboard Shortcuts:
 *   SPACE : Toggle Demo Simulator
 *   A     : Inject Anomaly Spike
 *   P     : Acknowledge / Pop Top Alert (AlertStack)
 *   E     : Export Telemetry CSV
 *
 * Run with `--check` in headless environments for non-GUI RMI smoke verification.
 */
public class Dashboard extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final double SAFETY_LIMIT_C = 110.0;
    private static final double SOUND_LIMIT_RMS = 0.45;
    private static final long STALE_THRESHOLD_SECONDS = 10L;

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter EXPORT_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneId.systemDefault());

    // ---- High-Contrast Light-Mode Palette ----
    private static final Color BG_CANVAS = new Color(0xF1, 0xF5, 0xF9);
    private static final Color BG_SURFACE = new Color(0xFF, 0xFF, 0xFF);
    private static final Color BG_SUBTLE = new Color(0xF8, 0xFA, 0xFC);
    private static final Color BORDER_CARD = new Color(0xCB, 0xD5, 0xE1);
    private static final Color BORDER_SOFT = new Color(0xE2, 0xE8, 0xF0);

    private static final Color TEXT_PRIMARY = new Color(0x0F, 0x17, 0x2A);
    private static final Color TEXT_HEADER = new Color(0x33, 0x41, 0x55);
    private static final Color TEXT_SECONDARY = new Color(0x64, 0x74, 0x8B);
    private static final Color TEXT_DISABLED = new Color(0x94, 0xA3, 0xB8);

    private static final Color BRAND_BLUE = new Color(0x25, 0x63, 0xEB);
    private static final Color BRAND_BLUE_DARK = new Color(0x1D, 0x4E, 0xD8);
    private static final Color BRAND_BLUE_FILL = new Color(0xEF, 0xF6, 0xFF);
    private static final Color BRAND_BLUE_BORDER = new Color(0x93, 0xC5, 0xFD);

    private static final Color EMERALD = new Color(0x05, 0x96, 0x69);
    private static final Color EMERALD_DARK = new Color(0x04, 0x78, 0x57);
    private static final Color EMERALD_FILL = new Color(0xEC, 0xFD, 0xF5);
    private static final Color EMERALD_BORDER = new Color(0xA7, 0xF3, 0xD0);

    private static final Color CRIMSON = new Color(0xDC, 0x26, 0x26);
    private static final Color CRIMSON_DARK = new Color(0xB9, 0x1C, 0x1C);
    private static final Color CRIMSON_FILL = new Color(0xFE, 0xF2, 0xF2);
    private static final Color CRIMSON_BORDER = new Color(0xFC, 0xA5, 0xA5);

    private static final Color AMBER = new Color(0xD9, 0x77, 0x06);
    private static final Color AMBER_DARK = new Color(0xB4, 0x53, 0x09);
    private static final Color AMBER_FILL = new Color(0xFF, 0xFB, 0xEB);
    private static final Color AMBER_BORDER = new Color(0xFD, 0xE6, 0x8A);

    private static final Color SLATE_FILL = new Color(0xF1, 0xF5, 0xF9);
    private static final Color SLATE_BORDER = new Color(0xCB, 0xD5, 0xE1);

    // ---- Typography Scale ----
    private static final Font FONT_APP_TITLE = new Font("SansSerif", Font.BOLD, 22);
    private static final Font FONT_BADGE = new Font("SansSerif", Font.BOLD, 11);
    private static final Font FONT_SUBTITLE = new Font("SansSerif", Font.PLAIN, 13);
    private static final Font FONT_ACTION = new Font("SansSerif", Font.BOLD, 12).deriveFont(12.5f);
    private static final Font FONT_CARD_TITLE = new Font("SansSerif", Font.BOLD, 11).deriveFont(11.5f);
    private static final Font FONT_KPI_VALUE = new Font("SansSerif", Font.BOLD, 28);
    private static final Font FONT_KPI_SUB = new Font("SansSerif", Font.PLAIN, 12).deriveFont(12.5f);
    private static final Font FONT_HEALTH_PILL = new Font("SansSerif", Font.BOLD, 15);
    private static final Font FONT_DS_READOUT = new Font("SansSerif", Font.BOLD, 14);
    private static final Font FONT_BODY = new Font("SansSerif", Font.PLAIN, 12);
    private static final Font FONT_BODY_BOLD = new Font("SansSerif", Font.BOLD, 12);
    private static final Font FONT_TABLE = new Font("SansSerif", Font.PLAIN, 12).deriveFont(12.5f);
    private static final Font FONT_TABLE_HEADER = new Font("SansSerif", Font.BOLD, 12).deriveFont(12.5f);
    private static final Font FONT_SMALL = new Font("SansSerif", Font.PLAIN, 11).deriveFont(11.5f);

    private final transient Config config;
    private transient MonitorService monitorService;
    private final transient ScheduledExecutorService scheduler;
    private transient ScheduledFuture<?> simulatorTask;
    private final transient Random random = new Random();
    private int simTick = 0;

    private volatile transient List<Reading> cachedRecentReadings = Collections.emptyList();
    private final Timer animationTimer;
    private volatile long toastExpiresAtMillis = 0L;

    // Header & Toolbar controls
    private final PillBadge connectionPill = new PillBadge(
            "NO CONNECTION • Retrying...", TEXT_HEADER, SLATE_FILL, SLATE_BORDER);
    private final HighContrastToggleButton demoSimToggle =
            new HighContrastToggleButton("Demo Simulator: OFF  [Space]");
    private final HighContrastButton injectSpikeBtn = new HighContrastButton(
            "Inject Anomaly Spike  [A]", CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
    private final HighContrastButton exportCsvBtn = new HighContrastButton(
            "Export CSV  [E]", TEXT_PRIMARY, BG_SURFACE, BORDER_CARD);

    // Card 1: System Health Status
    private final PillBadge healthBadge = new PillBadge(
            "NO CONNECTION", TEXT_HEADER, SLATE_FILL, SLATE_BORDER);
    private final JLabel healthDetailLabel = new JLabel("Connecting to RMI service...");
    private final JLabel healthTimestampLabel = new JLabel("Last Packet: --:--:--");

    // Card 2: Radial Thermal Gauge
    private final RadialThermalGauge thermalGauge = new RadialThermalGauge();
    private final JLabel tempDeltaLabel = new JLabel("Waiting for 60-pt avg...");

    // Card 3: Live Acoustic RMS Equalizer & Confidence Ring
    private final AcousticMeterAndRingPanel acousticPanel = new AcousticMeterAndRingPanel();

    // Card 4: Session Telemetry Counts
    private final JLabel totalCountLabel = new JLabel("0");
    private final JLabel normalCountLabel = new JLabel("0");
    private final JLabel abnormalCountLabel = new JLabel("0");
    private final JLabel abnormalRateLabel = new JLabel("Anomaly Rate: 0.0%");

    // Center Split: Interactive Chart & Data Structures Inspector
    private final InteractiveTrendChartPanel chartPanel = new InteractiveTrendChartPanel();
    private final JLabel queueOccupancyLabel = new JLabel("0 / 60 slots");
    private final JLabel queueAvgLabel = new JLabel("Avg: --.- °C");
    private final SegmentedRingBufferBar queueBar = new SegmentedRingBufferBar();

    private final PillBadge heapPeakBadge = new PillBadge(
            "No abnormal peaks", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
    private final JLabel heapCountLabel = new JLabel("Critical Peaks: 0");
    private final SeverityProgressBar heapSeverityBar = new SeverityProgressBar();

    private final PillBadge stackPendingBadge = new PillBadge(
            "0 Pending", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
    private final JLabel stackTopLabel = new JLabel("Top Alert: None pending");
    private final HighContrastButton ackTopAlertBtn = new HighContrastButton(
            "Acknowledge Top Alert (Pop)  [P]", TEXT_DISABLED, BG_SUBTLE, BORDER_SOFT);

    private final JLabel hashDeviceCountLabel = new JLabel("Active Devices: 0");
    private final PillBadge hashDeviceBadge = new PillBadge(
            "No Active Node", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
    private final PillBadge hashSourceBadge = new PillBadge(
            "IDLE", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
    private final JLabel hashDeviceDetailLabel = new JLabel("Latest Telemetry: --");

    // Telemetry Table & Footer Toast Bar
    private final DefaultTableModel tableModel;
    private final JLabel footerPollLabel = new JLabel("Last Poll: --:--:--  |  Polling: 1.0 s  |  Shortcuts: [Space] Sim  [A] Spike  [P] Pop  [E] Export");
    private final PillBadge footerToastPill = new PillBadge(
            "Ready", TEXT_SECONDARY, BG_SUBTLE, BORDER_SOFT);

    public Dashboard(Config config) {
        super("MOTORSENSE AI — Engine Telemetry & Anomaly Monitor");
        this.config = config;
        this.scheduler = Executors.newScheduledThreadPool(2);

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1360, 860);
        setMinimumSize(new Dimension(1240, 780));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(BG_CANVAS);
        root.setBorder(BorderFactory.createEmptyBorder(12, 16, 10, 16));
        setContentPane(root);

        root.add(buildHeaderPanel(), BorderLayout.NORTH);

        // Main center uses GridBagLayout so KPI row, Split Analytics, and Table allocate space cleanly
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);

        String[] columns = {"ID", "Timestamp", "Device ID", "Engine Temp (°C)", "Sound RMS", "Status", "Confidence"};
        tableModel = new DefaultTableModel(columns, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weightx = 1.0;

        gbc.gridy = 0;
        gbc.weighty = 0.0;
        gbc.insets = new Insets(0, 0, 10, 0);
        body.add(buildKpiRow(), gbc);

        gbc.gridy = 1;
        gbc.weighty = 0.62;
        gbc.insets = new Insets(0, 0, 10, 0);
        body.add(buildSplitWorkspace(), gbc);

        gbc.gridy = 2;
        gbc.weighty = 0.38;
        gbc.insets = new Insets(0, 0, 0, 0);
        body.add(buildTablePanel(), gbc);

        root.add(body, BorderLayout.CENTER);
        root.add(buildFooterBar(), BorderLayout.SOUTH);

        updateAckButtonStyle(false);
        wireActions();
        installKeyboardShortcuts();

        // 50 FPS animation loop (20 ms) for smooth needle, equalizer bars, and confidence ring
        animationTimer = new Timer(20, e -> {
            thermalGauge.stepAnimation();
            acousticPanel.stepAnimation();
            if (toastExpiresAtMillis > 0 && System.currentTimeMillis() > toastExpiresAtMillis) {
                toastExpiresAtMillis = 0L;
                footerToastPill.setBadge("Ready", TEXT_SECONDARY, BG_SUBTLE, BORDER_SOFT);
            }
        });
        animationTimer.start();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                animationTimer.stop();
                scheduler.shutdownNow();
            }
        });

        scheduler.scheduleAtFixedRate(this::pollRmiSafely, 0, 1000, TimeUnit.MILLISECONDS);
    }

    private JPanel buildHeaderPanel() {
        RoundedCardPanel header = new RoundedCardPanel(12, 12);
        header.setLayout(new GridLayout(2, 1, 0, 8));

        // Row 1: App Branding + Connection Pill
        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);

        JPanel titleGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        titleGroup.setOpaque(false);

        JLabel title = new JLabel("MOTORSENSE AI");
        title.setFont(FONT_APP_TITLE);
        title.setForeground(TEXT_PRIMARY);
        titleGroup.add(title);

        PillBadge stackBadge = new PillBadge("RMI • JDBC • DS", BRAND_BLUE, BRAND_BLUE_FILL, BRAND_BLUE_BORDER);
        stackBadge.configure(FONT_BADGE, 12, 4, 10);
        titleGroup.add(stackBadge);

        connectionPill.configure(FONT_ACTION, 16, 5, 14);
        JPanel connWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        connWrap.setOpaque(false);
        connWrap.add(connectionPill);

        topRow.add(titleGroup, BorderLayout.WEST);
        topRow.add(connWrap, BorderLayout.EAST);

        // Row 2: Subtitle + Presenter Controls
        JPanel bottomRow = new JPanel(new BorderLayout(12, 0));
        bottomRow.setOpaque(false);

        JLabel subtitle = new JLabel(
                "Intelligent Engine Abnormality Detection — Temperature & Acoustic Telemetry Monitor");
        subtitle.setFont(FONT_SUBTITLE);
        subtitle.setForeground(TEXT_SECONDARY);
        subtitle.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));

        demoSimToggle.setToolTipText("Toggle 1 Hz synthetic telemetry stream (Shortcut: Space)");
        injectSpikeBtn.setToolTipText("Immediately send a 118.5 °C abnormal reading over RMI (Shortcut: A)");
        exportCsvBtn.setToolTipText("Export loaded telemetry rows to CSV (Shortcut: E)");

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(demoSimToggle);
        actions.add(injectSpikeBtn);
        actions.add(exportCsvBtn);

        bottomRow.add(subtitle, BorderLayout.WEST);
        bottomRow.add(actions, BorderLayout.EAST);

        header.add(topRow);
        header.add(bottomRow);
        return header;
    }

    private JPanel buildKpiRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 12, 0));
        row.setOpaque(false);
        row.setPreferredSize(new Dimension(100, 182));

        // Card 1: System Health Status
        RoundedCardPanel card1 = new RoundedCardPanel(12, 14);
        card1.setLayout(new BorderLayout(6, 6));
        card1.add(createCardHeader("System Health Status"), BorderLayout.NORTH);

        JPanel c1Center = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 8));
        c1Center.setOpaque(false);
        healthBadge.configure(FONT_HEALTH_PILL, 16, 8, 16);
        c1Center.add(healthBadge);
        card1.add(c1Center, BorderLayout.CENTER);

        JPanel c1Bottom = new JPanel(new GridLayout(2, 1, 0, 3));
        c1Bottom.setOpaque(false);
        healthDetailLabel.setFont(FONT_KPI_SUB);
        healthDetailLabel.setForeground(TEXT_SECONDARY);
        healthTimestampLabel.setFont(FONT_SMALL);
        healthTimestampLabel.setForeground(TEXT_SECONDARY);
        c1Bottom.add(healthDetailLabel);
        c1Bottom.add(healthTimestampLabel);
        card1.add(c1Bottom, BorderLayout.SOUTH);

        // Card 2: Radial Thermal Gauge
        RoundedCardPanel card2 = new RoundedCardPanel(12, 14);
        card2.setLayout(new BorderLayout(4, 2));
        card2.add(createCardHeader("Engine Temperature (20–140 °C)"), BorderLayout.NORTH);
        card2.add(thermalGauge, BorderLayout.CENTER);
        tempDeltaLabel.setFont(FONT_SMALL);
        tempDeltaLabel.setForeground(TEXT_SECONDARY);
        tempDeltaLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card2.add(tempDeltaLabel, BorderLayout.SOUTH);

        // Card 3: Acoustic RMS Equalizer & Confidence Ring
        RoundedCardPanel card3 = new RoundedCardPanel(12, 14);
        card3.setLayout(new BorderLayout(4, 4));
        card3.add(createCardHeader("Acoustic RMS & AI Confidence"), BorderLayout.NORTH);
        card3.add(acousticPanel, BorderLayout.CENTER);

        // Card 4: Session Telemetry Counts
        RoundedCardPanel card4 = new RoundedCardPanel(12, 14);
        card4.setLayout(new BorderLayout(6, 6));
        card4.add(createCardHeader("Session Telemetry Counts"), BorderLayout.NORTH);

        JPanel c4Grid = new JPanel(new GridLayout(1, 3, 8, 0));
        c4Grid.setOpaque(false);
        c4Grid.add(buildMiniStat("Total", totalCountLabel, TEXT_PRIMARY));
        c4Grid.add(buildMiniStat("Normal", normalCountLabel, EMERALD_DARK));
        c4Grid.add(buildMiniStat("Abnormal", abnormalCountLabel, CRIMSON_DARK));
        card4.add(c4Grid, BorderLayout.CENTER);

        abnormalRateLabel.setFont(FONT_KPI_SUB);
        abnormalRateLabel.setForeground(TEXT_SECONDARY);
        card4.add(abnormalRateLabel, BorderLayout.SOUTH);

        row.add(card1);
        row.add(card2);
        row.add(card3);
        row.add(card4);
        return row;
    }

    private JPanel buildMiniStat(String labelText, JLabel valueLabel, Color valueColor) {
        JPanel box = new JPanel(new BorderLayout(0, 2));
        box.setOpaque(false);
        valueLabel.setFont(FONT_KPI_VALUE);
        valueLabel.setForeground(valueColor);
        JLabel caption = new JLabel(labelText);
        caption.setFont(FONT_KPI_SUB);
        caption.setForeground(TEXT_SECONDARY);
        box.add(valueLabel, BorderLayout.CENTER);
        box.add(caption, BorderLayout.SOUTH);
        return box;
    }

    private JPanel buildSplitWorkspace() {
        JPanel split = new JPanel(new GridBagLayout());
        split.setOpaque(false);

        // Left Panel (62%): Interactive Gradient Area Chart
        RoundedCardPanel chartCard = new RoundedCardPanel(12, 14);
        chartCard.setLayout(new BorderLayout(0, 8));

        JPanel chartHeader = new JPanel(new BorderLayout(8, 0));
        chartHeader.setOpaque(false);
        chartHeader.add(createCardHeader("Live Engine Temperature Trend (60-Point Window)"), BorderLayout.WEST);

        JLabel chartLegend = new JLabel("Hover for Tooltip  •  Blue: Trend  •  Dashed Red: 110.0 °C Limit");
        chartLegend.setFont(FONT_SMALL);
        chartLegend.setForeground(TEXT_SECONDARY);
        chartHeader.add(chartLegend, BorderLayout.EAST);

        chartCard.add(chartHeader, BorderLayout.NORTH);
        chartCard.add(chartPanel, BorderLayout.CENTER);

        // Right Panel (38%): Live Data Structures Inspector (GridBagLayout avoids vertical clipping)
        JPanel dsColumn = new JPanel(new GridBagLayout());
        dsColumn.setOpaque(false);
        GridBagConstraints dsGbc = new GridBagConstraints();
        dsGbc.gridx = 0;
        dsGbc.weightx = 1.0;
        dsGbc.fill = GridBagConstraints.BOTH;

        // Sub-Card A: Circular Queue
        RoundedCardPanel dsA = new RoundedCardPanel(10, 12);
        dsA.setLayout(new BorderLayout(4, 5));
        JPanel dsATop = new JPanel(new BorderLayout());
        dsATop.setOpaque(false);
        dsATop.add(createCardHeader("Circular Queue (Ring Buffer • O(1))"), BorderLayout.WEST);
        queueOccupancyLabel.setFont(FONT_BODY_BOLD);
        queueOccupancyLabel.setForeground(TEXT_PRIMARY);
        dsATop.add(queueOccupancyLabel, BorderLayout.EAST);
        dsA.add(dsATop, BorderLayout.NORTH);
        dsA.add(queueBar, BorderLayout.CENTER);
        queueAvgLabel.setFont(FONT_DS_READOUT);
        queueAvgLabel.setForeground(BRAND_BLUE);
        dsA.add(queueAvgLabel, BorderLayout.SOUTH);

        // Sub-Card B: Max-Heap
        RoundedCardPanel dsB = new RoundedCardPanel(10, 12);
        dsB.setLayout(new BorderLayout(4, 5));
        JPanel dsBTop = new JPanel(new BorderLayout());
        dsBTop.setOpaque(false);
        dsBTop.add(createCardHeader("Max-Heap (Priority Queue • O(log n))"), BorderLayout.WEST);
        heapCountLabel.setFont(FONT_BODY_BOLD);
        heapCountLabel.setForeground(TEXT_SECONDARY);
        dsBTop.add(heapCountLabel, BorderLayout.EAST);
        dsB.add(dsBTop, BorderLayout.NORTH);
        dsB.add(heapSeverityBar, BorderLayout.CENTER);
        JPanel dsBBottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        dsBBottom.setOpaque(false);
        heapPeakBadge.configure(FONT_BODY_BOLD, 10, 3, 8);
        dsBBottom.add(heapPeakBadge);
        dsB.add(dsBBottom, BorderLayout.SOUTH);

        // Sub-Card C: Alert Stack (Fixed vertical layout: generous GridBag spacing, zero clipping)
        RoundedCardPanel dsC = new RoundedCardPanel(10, 12);
        dsC.setLayout(new BorderLayout(6, 6));
        JPanel dsCTop = new JPanel(new BorderLayout(6, 0));
        dsCTop.setOpaque(false);
        dsCTop.add(createCardHeader("Alert Stack (LIFO Triage • O(1))"), BorderLayout.WEST);
        stackPendingBadge.configure(FONT_BADGE, 10, 2, 8);
        dsCTop.add(stackPendingBadge, BorderLayout.EAST);
        dsC.add(dsCTop, BorderLayout.NORTH);

        stackTopLabel.setFont(FONT_BODY_BOLD);
        stackTopLabel.setForeground(TEXT_PRIMARY);
        dsC.add(stackTopLabel, BorderLayout.CENTER);

        ackTopAlertBtn.setToolTipText("Pop the newest unacknowledged alert from AlertStack (Shortcut: P)");
        JPanel dsCBtnRow = new JPanel(new BorderLayout());
        dsCBtnRow.setOpaque(false);
        dsCBtnRow.add(ackTopAlertBtn, BorderLayout.CENTER);
        dsC.add(dsCBtnRow, BorderLayout.SOUTH);

        // Sub-Card D: Device Hash Table
        RoundedCardPanel dsD = new RoundedCardPanel(10, 12);
        dsD.setLayout(new BorderLayout(4, 5));
        JPanel dsDTop = new JPanel(new BorderLayout());
        dsDTop.setOpaque(false);
        dsDTop.add(createCardHeader("Device Hash Table (Chaining • O(1))"), BorderLayout.WEST);
        hashDeviceCountLabel.setFont(FONT_BODY_BOLD);
        hashDeviceCountLabel.setForeground(TEXT_PRIMARY);
        dsDTop.add(hashDeviceCountLabel, BorderLayout.EAST);
        dsD.add(dsDTop, BorderLayout.NORTH);

        JPanel dsDBadges = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        dsDBadges.setOpaque(false);
        hashDeviceBadge.configure(FONT_BODY_BOLD, 10, 3, 8);
        hashSourceBadge.configure(FONT_BADGE, 10, 3, 8);
        dsDBadges.add(hashDeviceBadge);
        dsDBadges.add(hashSourceBadge);
        dsD.add(dsDBadges, BorderLayout.CENTER);

        hashDeviceDetailLabel.setFont(FONT_SMALL);
        hashDeviceDetailLabel.setForeground(TEXT_SECONDARY);
        dsD.add(hashDeviceDetailLabel, BorderLayout.SOUTH);

        dsGbc.gridy = 0;
        dsGbc.weighty = 0.23;
        dsGbc.insets = new Insets(0, 0, 8, 0);
        dsColumn.add(dsA, dsGbc);

        dsGbc.gridy = 1;
        dsGbc.weighty = 0.24;
        dsColumn.add(dsB, dsGbc);

        dsGbc.gridy = 2;
        dsGbc.weighty = 0.29;
        dsColumn.add(dsC, dsGbc);

        dsGbc.gridy = 3;
        dsGbc.weighty = 0.24;
        dsGbc.insets = new Insets(0, 0, 0, 0);
        dsColumn.add(dsD, dsGbc);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        gbc.gridx = 0;
        gbc.weightx = 0.62;
        gbc.insets = new Insets(0, 0, 0, 12);
        split.add(chartCard, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.38;
        gbc.insets = new Insets(0, 0, 0, 0);
        split.add(dsColumn, gbc);

        return split;
    }

    private JPanel buildTablePanel() {
        RoundedCardPanel card = new RoundedCardPanel(12, 12);
        card.setLayout(new BorderLayout(0, 8));
        card.add(createCardHeader("Recent Telemetry Log (Latest 25 Readings)"), BorderLayout.NORTH);

        JTable table = new JTable(tableModel);
        table.setRowHeight(34);
        table.setFont(FONT_TABLE);
        table.setForeground(TEXT_PRIMARY);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setGridColor(BORDER_SOFT);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setSelectionBackground(BRAND_BLUE_FILL);
        table.setSelectionForeground(TEXT_PRIMARY);
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        header.setPreferredSize(new Dimension(100, 36));
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new FlatHeaderRenderer());

        DefaultTableCellRenderer leftRenderer = new AlternatingRowRenderer(SwingConstants.LEFT);
        DefaultTableCellRenderer rightRenderer = new AlternatingRowRenderer(SwingConstants.RIGHT);

        table.getColumnModel().getColumn(0).setCellRenderer(rightRenderer);
        table.getColumnModel().getColumn(1).setCellRenderer(leftRenderer);
        table.getColumnModel().getColumn(2).setCellRenderer(leftRenderer);
        table.getColumnModel().getColumn(3).setCellRenderer(rightRenderer);
        table.getColumnModel().getColumn(4).setCellRenderer(rightRenderer);
        table.getColumnModel().getColumn(5).setCellRenderer(new StatusPillCellRenderer());
        table.getColumnModel().getColumn(6).setCellRenderer(rightRenderer);

        table.getColumnModel().getColumn(0).setPreferredWidth(55);
        table.getColumnModel().getColumn(1).setPreferredWidth(95);
        table.getColumnModel().getColumn(2).setPreferredWidth(150);
        table.getColumnModel().getColumn(5).setPreferredWidth(130);

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createLineBorder(BORDER_SOFT));
        scrollPane.getViewport().setBackground(BG_SURFACE);

        card.add(scrollPane, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFooterBar() {
        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createEmptyBorder(2, 4, 0, 4));

        footerPollLabel.setFont(FONT_SMALL);
        footerPollLabel.setForeground(TEXT_SECONDARY);
        footerToastPill.configure(FONT_BADGE, 12, 3, 10);

        footer.add(footerPollLabel, BorderLayout.WEST);
        footer.add(footerToastPill, BorderLayout.EAST);
        return footer;
    }

    private JLabel createCardHeader(String text) {
        JLabel label = new JLabel(text.toUpperCase());
        label.setFont(FONT_CARD_TITLE);
        label.setForeground(TEXT_SECONDARY);
        return label;
    }

    private void wireActions() {
        demoSimToggle.addActionListener(e -> {
            boolean active = demoSimToggle.isSelected();
            demoSimToggle.setText(active ? "Demo Simulator: ON  [Space]" : "Demo Simulator: OFF  [Space]");
            demoSimToggle.repaint();

            if (active) {
                simTick = 0;
                simulatorTask = scheduler.scheduleAtFixedRate(this::sendSimulatorTick, 0, 1000, TimeUnit.MILLISECONDS);
                showToast("Demo Simulator active (demo-rig-01 @ 1.0 s)", BRAND_BLUE_DARK, BRAND_BLUE_FILL, BRAND_BLUE_BORDER);
            } else {
                if (simulatorTask != null) {
                    simulatorTask.cancel(false);
                    simulatorTask = null;
                }
                showToast("Demo Simulator stopped", TEXT_SECONDARY, BG_SUBTLE, BORDER_SOFT);
            }
        });

        injectSpikeBtn.addActionListener(e -> triggerInjectSpike());
        ackTopAlertBtn.addActionListener(e -> triggerAcknowledgeTopAlert());
        exportCsvBtn.addActionListener(e -> triggerCsvExport());
    }

    private void installKeyboardShortcuts() {
        JRootPane rootPane = getRootPane();
        InputMap im = rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = rootPane.getActionMap();

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "toggleSim");
        am.put("toggleSim", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                demoSimToggle.doClick();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, 0), "injectSpike");
        am.put("injectSpike", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                triggerInjectSpike();
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_P, 0), "popAlert");
        am.put("popAlert", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (ackTopAlertBtn.isEnabled()) {
                    triggerAcknowledgeTopAlert();
                } else {
                    showToast("Alert Stack is empty", TEXT_SECONDARY, BG_SUBTLE, BORDER_SOFT);
                }
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_E, 0), "exportCsv");
        am.put("exportCsv", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                triggerCsvExport();
            }
        });
    }

    private void triggerInjectSpike() {
        scheduler.execute(() -> {
            try {
                Reading spike = new Reading(0L, "manual-test", 118.5, 0.78, "ABNORMAL", 0.96, Instant.now());
                Reading saved = getMonitorService().submitReading(spike);
                showToast("Injected anomaly spike #" + saved.getId() + " (118.5 °C)",
                        CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
                pollRmiSafely();
            } catch (Exception ex) {
                monitorService = null;
                showToast("Inject failed: RmiServer offline", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
            }
        });
    }

    private void triggerAcknowledgeTopAlert() {
        scheduler.execute(() -> {
            try {
                Reading popped = getMonitorService().acknowledgeLatestAlert();
                if (popped != null) {
                    showToast(String.format(Locale.US, "Popped alert: %s (%.1f °C)",
                            popped.getDeviceId(), popped.getTemperatureC()),
                            EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);
                } else {
                    showToast("Alert Stack is empty", TEXT_SECONDARY, BG_SUBTLE, BORDER_SOFT);
                }
                pollRmiSafely();
            } catch (Exception ex) {
                monitorService = null;
                showToast("Acknowledge failed: RmiServer offline", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
            }
        });
    }

    private void triggerCsvExport() {
        scheduler.execute(() -> {
            List<Reading> snapshot = cachedRecentReadings;
            if (snapshot == null || snapshot.isEmpty()) {
                showToast("No telemetry rows loaded to export", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
                return;
            }
            String fileName = "motorsense_export_" + EXPORT_FMT.format(Instant.now()) + ".csv";
            try {
                Path out = writeReadingsCsv(snapshot, Paths.get(fileName));
                showToast("CSV Exported (" + snapshot.size() + " rows): " + out.getFileName(),
                        EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);
            } catch (IOException ex) {
                showToast("CSV export failed: " + ex.getMessage(), CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
            }
        });
    }

    /**
     * Writes readings to a UTF-8 CSV file off the EDT. Exposed publicly for smoke tests.
     */
    public static Path writeReadingsCsv(List<Reading> snapshot, Path targetFile) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(targetFile, StandardCharsets.UTF_8)) {
            writer.write("id,timestamp,device_id,temperature_c,sound_rms,status,confidence\n");
            for (Reading r : snapshot) {
                String ts = (r.getRecordedAt() != null) ? r.getRecordedAt().toString() : "";
                writer.write(String.format(Locale.US, "%d,%s,%s,%.2f,%.4f,%s,%.4f\n",
                        r.getId(), ts, r.getDeviceId(), r.getTemperatureC(),
                        r.getSoundRms(), r.getStatus(), r.getConfidence()));
            }
        }
        return targetFile;
    }

    private void sendSimulatorTick() {
        try {
            int phase = simTick % 21;
            simTick++;
            boolean abnormalWave = phase >= 15;
            double engineTemp = abnormalWave
                    ? 113.0 + random.nextDouble() * 9.0
                    : 68.0 + random.nextDouble() * 10.0;
            double soundRms = abnormalWave
                    ? 0.58 + random.nextDouble() * 0.27
                    : 0.08 + random.nextDouble() * 0.10;
            String status = abnormalWave ? "ABNORMAL" : "NORMAL";
            double confidence = abnormalWave
                    ? 0.91 + random.nextDouble() * 0.07
                    : 0.90 + random.nextDouble() * 0.07;

            Reading r = new Reading(0L, "demo-rig-01", engineTemp, soundRms, status, confidence, Instant.now());
            getMonitorService().submitReading(r);
        } catch (Exception ex) {
            monitorService = null;
            showToast("Simulator waiting for RMI...", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
        }
    }

    private void pollRmiSafely() {
        try {
            MonitorService svc = getMonitorService();
            long total = svc.getTotalCount();
            long abnormal = svc.getAbnormalCount();
            List<Reading> recent25 = svc.getRecentReadings(25);
            List<Reading> recent60 = svc.getRecentReadings(60);

            double movingAvg = svc.getMovingAverageTemp();
            int qSize = svc.getQueueSize();
            int qCap = svc.getQueueCapacity();
            Reading topCritical = svc.getTopCriticalAlert();
            int criticalCount = svc.getCriticalAlertCount();
            int unackedCount = svc.getUnacknowledgedAlertCount();
            int activeDevices = svc.getActiveDeviceCount();

            List<Reading> chronological = new ArrayList<>(recent60);
            Collections.reverse(chronological);

            Reading latest = recent25.isEmpty() ? null : recent25.get(0);
            Reading latestDeviceReading = (latest != null && latest.getDeviceId() != null)
                    ? svc.getLatestByDevice(latest.getDeviceId())
                    : null;

            Reading latestAbnormalInLog = null;
            for (Reading r : recent25) {
                if ("ABNORMAL".equalsIgnoreCase(r.getStatus())) {
                    latestAbnormalInLog = r;
                    break;
                }
            }

            final DashboardSnapshot snap = new DashboardSnapshot(
                    total, abnormal, recent25, chronological, movingAvg, qSize, qCap,
                    topCritical, criticalCount, unackedCount, activeDevices,
                    latest, latestDeviceReading, latestAbnormalInLog, Instant.now()
            );

            SwingUtilities.invokeLater(() -> applySnapshot(snap));
        } catch (Exception ex) {
            monitorService = null;
            SwingUtilities.invokeLater(this::applyDisconnectedState);
        }
    }

    private void applySnapshot(DashboardSnapshot s) {
        cachedRecentReadings = Collections.unmodifiableList(new ArrayList<>(s.recent25));

        connectionPill.setBadge(
                "RMI CONNECTED • " + config.getRmiHost() + ":" + config.getRmiPort(),
                EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);

        // Card 1: Health Status
        if (s.latest == null) {
            healthBadge.setBadge("NO NEW DATA", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
            healthDetailLabel.setText("Waiting for telemetry stream");
            healthTimestampLabel.setText("Last Packet: None");
        } else {
            long ageSec = (s.latest.getRecordedAt() != null)
                    ? Duration.between(s.latest.getRecordedAt(), s.polledAt).getSeconds()
                    : 0L;
            String ts = s.latest.getRecordedAt() != null ? TIME_FMT.format(s.latest.getRecordedAt()) : "-";
            healthTimestampLabel.setText("Last Packet: " + ts + " (" + s.latest.getDeviceId() + ")");

            if (ageSec > STALE_THRESHOLD_SECONDS) {
                healthBadge.setBadge("NO NEW DATA", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
                healthDetailLabel.setText("Stream paused (" + ageSec + "s since last packet)");
            } else if ("ABNORMAL".equalsIgnoreCase(s.latest.getStatus())) {
                healthBadge.setBadge("ABNORMAL", CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
                healthDetailLabel.setText("ALERT: Thermal/acoustic limit exceeded");
            } else if ("NORMAL".equalsIgnoreCase(s.latest.getStatus())) {
                healthBadge.setBadge("NORMAL", EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);
                healthDetailLabel.setText("Operating within safe thermal/acoustic bounds");
            } else {
                healthBadge.setBadge("UNKNOWN", AMBER_DARK, AMBER_FILL, AMBER_BORDER);
                healthDetailLabel.setText("Unclassified sensor state");
            }
        }

        // Card 2: Radial Thermal Gauge
        if (s.latest != null) {
            thermalGauge.setTargetTemperature(s.latest.getTemperatureC(), true);
            if (!Double.isNaN(s.movingAvg)) {
                double delta = s.latest.getTemperatureC() - s.movingAvg;
                String sign = delta >= 0 ? "+" : "";
                tempDeltaLabel.setText(String.format(Locale.US, "%s%.1f °C vs. 60-pt avg (%.1f °C)",
                        sign, delta, s.movingAvg));
            } else {
                tempDeltaLabel.setText("60-pt moving avg pending...");
            }
        } else {
            thermalGauge.setTargetTemperature(20.0, false);
            tempDeltaLabel.setText("Safety Limit: 110.0 °C");
        }

        // Card 3: Acoustic RMS Equalizer & Confidence Ring
        if (s.latest != null) {
            acousticPanel.setValues(s.latest.getSoundRms(), s.latest.getConfidence(), true);
        } else {
            acousticPanel.setValues(0.0, 0.0, false);
        }

        // Card 4: Session Counts
        long normalCount = Math.max(0L, s.total - s.abnormal);
        totalCountLabel.setText(String.valueOf(s.total));
        normalCountLabel.setText(String.valueOf(normalCount));
        abnormalCountLabel.setText(String.valueOf(s.abnormal));
        double pctAbn = (s.total == 0) ? 0.0 : (s.abnormal * 100.0 / s.total);
        abnormalRateLabel.setText(String.format(Locale.US, "Anomaly Rate: %.1f%%  •  Queried via RMI", pctAbn));

        // Interactive Chart
        chartPanel.setReadings(s.chronological60);

        // Data Structures Inspector
        queueOccupancyLabel.setText(s.queueSize + " / " + s.queueCapacity + " slots");
        queueBar.setOccupancy(s.queueSize, s.queueCapacity);
        queueAvgLabel.setText(Double.isNaN(s.movingAvg)
                ? "Moving Avg: --.- °C"
                : String.format(Locale.US, "Moving Avg: %.2f °C", s.movingAvg));

        heapCountLabel.setText("Critical Peaks: " + s.criticalCount);
        if (s.topCritical != null) {
            String ts = s.topCritical.getRecordedAt() != null ? TIME_FMT.format(s.topCritical.getRecordedAt()) : "-";
            heapPeakBadge.setBadge(String.format(Locale.US, "Peak: %.1f °C • %s @ %s",
                    s.topCritical.getTemperatureC(), s.topCritical.getDeviceId(), ts),
                    CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
            heapSeverityBar.setPeakTemperature(s.topCritical.getTemperatureC());
        } else {
            heapPeakBadge.setBadge("Heap empty — no abnormal peaks", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
            heapSeverityBar.setPeakTemperature(0.0);
        }

        stackPendingBadge.setBadge(s.unackedCount + " Pending",
                s.unackedCount > 0 ? CRIMSON_DARK : TEXT_SECONDARY,
                s.unackedCount > 0 ? CRIMSON_FILL : SLATE_FILL,
                s.unackedCount > 0 ? CRIMSON_BORDER : SLATE_BORDER);
        if (s.unackedCount > 0 && s.latestAbnormalInLog != null) {
            stackTopLabel.setText(String.format(Locale.US, "Top: %s (%.1f °C)",
                    s.latestAbnormalInLog.getDeviceId(), s.latestAbnormalInLog.getTemperatureC()));
        } else if (s.unackedCount > 0) {
            stackTopLabel.setText("Top Alert: Ready for LIFO pop");
        } else {
            stackTopLabel.setText("Top Alert: None pending");
        }
        updateAckButtonStyle(s.unackedCount > 0);

        hashDeviceCountLabel.setText("Active: " + s.activeDevices);
        if (s.latestDeviceReading != null) {
            String devId = s.latestDeviceReading.getDeviceId();
            String ts = s.latestDeviceReading.getRecordedAt() != null
                    ? TIME_FMT.format(s.latestDeviceReading.getRecordedAt()) : "-";
            hashDeviceBadge.setBadge(devId, TEXT_PRIMARY, BG_SUBTLE, BORDER_CARD);

            boolean isDemoOrFallback = devId.startsWith("demo") || devId.startsWith("manual") || devId.contains("sim");
            if (isDemoOrFallback) {
                hashSourceBadge.setBadge("DEMO / SIM", BRAND_BLUE_DARK, BRAND_BLUE_FILL, BRAND_BLUE_BORDER);
            } else {
                hashSourceBadge.setBadge("LIVE SENSOR", EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);
            }

            hashDeviceDetailLabel.setText(String.format(Locale.US, "Latest: %.1f °C • RMS %.3f @ %s",
                    s.latestDeviceReading.getTemperatureC(), s.latestDeviceReading.getSoundRms(), ts));
        } else {
            hashDeviceBadge.setBadge("No Active Node", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
            hashSourceBadge.setBadge("IDLE", TEXT_SECONDARY, SLATE_FILL, SLATE_BORDER);
            hashDeviceDetailLabel.setText("Latest Telemetry: --");
        }

        // Telemetry Table
        tableModel.setRowCount(0);
        for (Reading r : s.recent25) {
            tableModel.addRow(new Object[]{
                    r.getId(),
                    r.getRecordedAt() != null ? TIME_FMT.format(r.getRecordedAt()) : "-",
                    r.getDeviceId(),
                    String.format(Locale.US, "%.2f", r.getTemperatureC()),
                    String.format(Locale.US, "%.3f", r.getSoundRms()),
                    r.getStatus(),
                    String.format(Locale.US, "%.1f%%", r.getConfidence() * 100.0)
            });
        }

        footerPollLabel.setText("Last Poll: " + TIME_FMT.format(s.polledAt)
                + "  |  Polling: 1.0 s  |  Shortcuts: [Space] Sim  [A] Spike  [P] Pop  [E] Export");
    }

    private void applyDisconnectedState() {
        connectionPill.setBadge("NO CONNECTION • Retrying...", TEXT_HEADER, SLATE_FILL, SLATE_BORDER);
        healthBadge.setBadge("NO CONNECTION", TEXT_HEADER, SLATE_FILL, SLATE_BORDER);
        healthDetailLabel.setText("Start RmiServer on port " + config.getRmiPort() + " to resume");
        healthTimestampLabel.setText("Last Packet: Offline");
        thermalGauge.setTargetTemperature(20.0, false);
        acousticPanel.setValues(0.0, 0.0, false);
        footerPollLabel.setText("Last Poll: Disconnected (auto-retrying 1.0 s)  |  Shortcuts: [Space] [A] [P] [E]");
    }

    private void updateAckButtonStyle(boolean hasPending) {
        ackTopAlertBtn.setEnabled(hasPending);
        if (hasPending) {
            ackTopAlertBtn.setPalette(CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
        } else {
            ackTopAlertBtn.setPalette(TEXT_DISABLED, BG_SUBTLE, BORDER_SOFT);
        }
    }

    private void showToast(String message, Color fg, Color bg, Color border) {
        toastExpiresAtMillis = System.currentTimeMillis() + 4500L;
        SwingUtilities.invokeLater(() -> footerToastPill.setBadge(message, fg, bg, border));
    }

    private synchronized MonitorService getMonitorService() throws Exception {
        if (monitorService == null) {
            Registry registry = LocateRegistry.getRegistry(config.getRmiHost(), config.getRmiPort());
            monitorService = (MonitorService) registry.lookup(config.getRmiServiceName());
        }
        return monitorService;
    }

    // =========================================================================
    // Custom Pure-Java Graphics2D Components & Renderers
    // =========================================================================

    private static class RoundedCardPanel extends JPanel {
        private static final long serialVersionUID = 1L;
        private final int radius;

        RoundedCardPanel(int radius, int padding) {
            this.radius = radius;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D rect = new RoundRectangle2D.Float(
                        0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, radius, radius);
                g2.setColor(BG_SURFACE);
                g2.fill(rect);
                g2.setColor(BORDER_CARD);
                g2.draw(rect);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private static class PillBadge extends JLabel {
        private static final long serialVersionUID = 1L;
        private Color fillColor;
        private Color borderColor;
        private int cornerRadius = 14;

        PillBadge(String text, Color textColor, Color fillColor, Color borderColor) {
            super(text, SwingConstants.CENTER);
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            setForeground(textColor);
            setFont(FONT_BADGE);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        }

        void configure(Font font, int cornerRadius, int padV, int padH) {
            setFont(font);
            this.cornerRadius = cornerRadius;
            setBorder(BorderFactory.createEmptyBorder(padV, padH, padV, padH));
        }

        void setBadge(String text, Color textColor, Color fillColor, Color borderColor) {
            setText(text);
            setForeground(textColor);
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(fillColor);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, cornerRadius, cornerRadius);
                g2.setColor(borderColor);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, cornerRadius, cornerRadius);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private static class HighContrastButton extends JButton {
        private static final long serialVersionUID = 1L;
        private Color textColor;
        private Color bgColor;
        private Color borderColor;

        HighContrastButton(String text, Color textColor, Color bgColor, Color borderColor) {
            super(text);
            this.textColor = textColor;
            this.bgColor = bgColor;
            this.borderColor = borderColor;
            setUI(new BasicButtonUI());
            setFont(FONT_ACTION);
            setForeground(textColor);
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
                    fill = blend(bgColor, BORDER_CARD, 0.40f);
                } else if (getModel().isRollover()) {
                    fill = blend(bgColor, BORDER_CARD, 0.22f);
                }
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g2.setColor(isEnabled() ? borderColor : BORDER_SOFT);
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

        HighContrastToggleButton(String text) {
            super(text);
            setUI(new BasicToggleButtonUI());
            setFont(FONT_ACTION);
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean active = isSelected();
                Color fill = active ? BRAND_BLUE : BG_SURFACE;
                Color border = active ? BRAND_BLUE_DARK : BORDER_CARD;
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
            setForeground(isSelected() ? Color.WHITE : TEXT_PRIMARY);
            super.paintComponent(g);
        }
    }

    private static Color blend(Color c1, Color c2, float ratio) {
        float inv = 1.0f - ratio;
        return new Color(
                Math.round(c1.getRed() * inv + c2.getRed() * ratio),
                Math.round(c1.getGreen() * inv + c2.getGreen() * ratio),
                Math.round(c1.getBlue() * inv + c2.getBlue() * ratio)
        );
    }

    /**
     * Custom 240-degree Radial Thermal Gauge (20 C to 140 C) with animated needle and 110 C tick.
     */
    private static class RadialThermalGauge extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final double MIN_C = 20.0;
        private static final double MAX_C = 140.0;

        private double targetTemp = 20.0;
        private double displayedTemp = 20.0;
        private boolean hasData = false;

        RadialThermalGauge() {
            setOpaque(false);
            setPreferredSize(new Dimension(220, 124));
        }

        void setTargetTemperature(double tempC, boolean hasData) {
            this.targetTemp = Math.max(MIN_C, Math.min(MAX_C, tempC));
            this.hasData = hasData;
        }

        void stepAnimation() {
            double diff = targetTemp - displayedTemp;
            if (Math.abs(diff) > 0.05) {
                displayedTemp += diff * 0.18;
                repaint();
            } else if (displayedTemp != targetTemp) {
                displayedTemp = targetTemp;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                int diam = Math.max(76, Math.min(w - 28, (int) (h * 1.18)));
                int cx = w / 2;
                int cy = (int) (h * 0.56);
                double r = diam / 2.0;
                double x = cx - r;
                double y = cy - r;

                // Track background arc (210 deg clockwise -240 deg)
                g2.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(BORDER_SOFT);
                g2.draw(new Arc2D.Double(x, y, diam, diam, 210, -240, Arc2D.OPEN));

                // Colored zone arcs: 20-85 (Green), 85-110 (Amber), 110-140 (Red)
                double spanGreen = -240.0 * ((85.0 - 20.0) / 120.0);
                double spanAmber = -240.0 * ((110.0 - 85.0) / 120.0);
                double spanRed = -240.0 * ((140.0 - 110.0) / 120.0);

                g2.setStroke(new BasicStroke(8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
                g2.setColor(EMERALD);
                g2.draw(new Arc2D.Double(x, y, diam, diam, 210.0, spanGreen, Arc2D.OPEN));
                g2.setColor(AMBER);
                g2.draw(new Arc2D.Double(x, y, diam, diam, 210.0 + spanGreen, spanAmber, Arc2D.OPEN));
                g2.setColor(CRIMSON);
                g2.draw(new Arc2D.Double(x, y, diam, diam, 210.0 + spanGreen + spanAmber, spanRed, Arc2D.OPEN));

                // 110.0 C Threshold Tick Mark
                double threshDeg = 210.0 - 240.0 * ((SAFETY_LIMIT_C - MIN_C) / (MAX_C - MIN_C));
                double threshRad = Math.toRadians(threshDeg);
                double tx1 = cx + (r - 9) * Math.cos(threshRad);
                double ty1 = cy - (r - 9) * Math.sin(threshRad);
                double tx2 = cx + (r + 7) * Math.cos(threshRad);
                double ty2 = cy - (r + 7) * Math.sin(threshRad);
                g2.setStroke(new BasicStroke(2.2f));
                g2.setColor(CRIMSON_DARK);
                g2.draw(new Line2D.Double(tx1, ty1, tx2, ty2));

                // Needle
                double needleDeg = 210.0 - 240.0 * ((displayedTemp - MIN_C) / (MAX_C - MIN_C));
                double needleRad = Math.toRadians(needleDeg);
                double nx = cx + (r - 12) * Math.cos(needleRad);
                double ny = cy - (r - 12) * Math.sin(needleRad);

                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(TEXT_PRIMARY);
                g2.draw(new Line2D.Double(cx, cy, nx, ny));
                g2.fill(new Ellipse2D.Double(cx - 4.5, cy - 4.5, 9, 9));
                g2.setColor(BG_SURFACE);
                g2.fill(new Ellipse2D.Double(cx - 2, cy - 2, 4, 4));

                // Bold centered digital readout below hub
                g2.setFont(new Font("SansSerif", Font.BOLD, 17));
                String text = hasData ? String.format(Locale.US, "%.1f °C", displayedTemp) : "--.- °C";
                Color readoutColor = !hasData ? TEXT_SECONDARY
                        : (displayedTemp > SAFETY_LIMIT_C ? CRIMSON_DARK : TEXT_PRIMARY);
                g2.setColor(readoutColor);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(text, cx - fm.stringWidth(text) / 2, cy + (int) (r * 0.68));
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * Animated multi-bar Acoustic RMS Equalizer with dashed threshold marker + circular Confidence Ring.
     */
    private static class AcousticMeterAndRingPanel extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final int BAR_COUNT = 10;

        private final double[] barLevels = new double[BAR_COUNT];
        private double targetRms = 0.0;
        private double targetConf = 0.0;
        private double displayedConf = 0.0;
        private boolean hasData = false;
        private int phase = 0;

        AcousticMeterAndRingPanel() {
            setOpaque(false);
            setPreferredSize(new Dimension(240, 128));
        }

        void setValues(double rms, double confidence, boolean hasData) {
            this.targetRms = Double.isNaN(rms) ? 0.0 : Math.max(0.0, Math.min(1.0, rms));
            this.targetConf = Double.isNaN(confidence) ? 0.0 : Math.max(0.0, Math.min(1.0, confidence));
            this.hasData = hasData;
        }

        void stepAnimation() {
            phase++;
            boolean dirty = false;
            double confDiff = targetConf - displayedConf;
            if (Math.abs(confDiff) > 0.005) {
                displayedConf += confDiff * 0.16;
                dirty = true;
            } else if (displayedConf != targetConf) {
                displayedConf = targetConf;
                dirty = true;
            }

            for (int i = 0; i < BAR_COUNT; i++) {
                double ripple = hasData ? (0.82 + 0.18 * Math.sin(phase * 0.22 + i * 0.75)) : 0.0;
                double goal = Math.min(1.0, targetRms * ripple);
                double diff = goal - barLevels[i];
                if (Math.abs(diff) > 0.005) {
                    barLevels[i] += diff * 0.22;
                    dirty = true;
                }
            }
            if (dirty || hasData) {
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();

                // Left 58%: Acoustic Equalizer
                int eqX = 6;
                int eqY = 10;
                int eqW = (int) (w * 0.56) - 10;
                int eqH = h - 34;

                g2.setColor(BG_SUBTLE);
                g2.fillRoundRect(eqX, eqY, eqW, eqH, 8, 8);
                g2.setColor(BORDER_SOFT);
                g2.drawRoundRect(eqX, eqY, eqW, eqH, 8, 8);

                int innerPad = 8;
                int usableW = Math.max(20, eqW - innerPad * 2);
                int usableH = Math.max(20, eqH - innerPad * 2);
                int gap = 4;
                int barW = Math.max(4, (usableW - gap * (BAR_COUNT - 1)) / BAR_COUNT);
                int startX = eqX + (eqW - (barW * BAR_COUNT + gap * (BAR_COUNT - 1))) / 2;

                for (int i = 0; i < BAR_COUNT; i++) {
                    int bx = startX + i * (barW + gap);
                    int fillH = Math.max(3, (int) Math.round(barLevels[i] * usableH));
                    int by = eqY + innerPad + (usableH - fillH);

                    Color barColor = !hasData ? BORDER_CARD
                            : (targetRms > SOUND_LIMIT_RMS ? CRIMSON : EMERALD);
                    g2.setColor(barColor);
                    g2.fillRoundRect(bx, by, barW, fillH, 4, 4);
                }

                // Dashed anomaly threshold marker at SOUND_LIMIT_RMS (0.45)
                int threshY = eqY + innerPad + (int) Math.round((1.0 - SOUND_LIMIT_RMS) * usableH);
                Stroke old = g2.getStroke();
                g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10f, new float[]{4f, 3f}, 0f));
                g2.setColor(CRIMSON);
                g2.drawLine(eqX + 4, threshY, eqX + eqW - 4, threshY);
                g2.setStroke(old);

                g2.setFont(FONT_SMALL);
                g2.setColor(TEXT_PRIMARY);
                String rmsTxt = hasData ? String.format(Locale.US, "RMS: %.3f", targetRms) : "RMS: N/A";
                g2.drawString(rmsTxt, eqX + 4, h - 6);

                // Right 42%: Circular Confidence Progress Ring
                int ringAreaX = eqX + eqW + 10;
                int ringAreaW = w - ringAreaX - 4;
                int diam = Math.max(54, Math.min(ringAreaW - 8, h - 34));
                int rx = ringAreaX + (ringAreaW - diam) / 2;
                int ry = 10 + (eqH - diam) / 2;

                g2.setStroke(new BasicStroke(7.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(BORDER_SOFT);
                g2.draw(new Arc2D.Double(rx, ry, diam, diam, 90, -360, Arc2D.OPEN));

                g2.setColor(hasData ? BRAND_BLUE : BORDER_CARD);
                g2.draw(new Arc2D.Double(rx, ry, diam, diam, 90, -360.0 * displayedConf, Arc2D.OPEN));

                g2.setFont(new Font("SansSerif", Font.BOLD, 15));
                g2.setColor(hasData ? TEXT_PRIMARY : TEXT_SECONDARY);
                String confTxt = hasData ? String.format(Locale.US, "%.0f%%", displayedConf * 100.0) : "--%";
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(confTxt, rx + (diam - fm.stringWidth(confTxt)) / 2,
                        ry + diam / 2 + fm.getAscent() / 2 - 2);

                g2.setFont(FONT_SMALL);
                g2.setColor(TEXT_SECONDARY);
                String cap = "Confidence";
                FontMetrics cfm = g2.getFontMetrics();
                g2.drawString(cap, ringAreaX + (ringAreaW - cfm.stringWidth(cap)) / 2, h - 6);
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * Interactive Gradient Area Chart with Path2D, vertical GradientPaint, 110 C threshold,
     * color-coded status dots, and mouse-hover crosshair tooltip.
     */
    private static class InteractiveTrendChartPanel extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final double MIN_TEMP = 20.0;
        private static final double MAX_TEMP = 140.0;

        private List<Reading> readings = Collections.emptyList();
        private Point hoverPoint = null;

        InteractiveTrendChartPanel() {
            setBackground(BG_SURFACE);
            setOpaque(true);
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    hoverPoint = e.getPoint();
                    repaint();
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseExited(MouseEvent e) {
                    hoverPoint = null;
                    repaint();
                }
            });
        }

        void setReadings(List<Reading> chronologicalReadings) {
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
                int padLeft = 56;
                int padRight = 18;
                int padTop = 14;
                int padBottom = 30;

                int plotW = Math.max(40, width - padLeft - padRight);
                int plotH = Math.max(40, height - padTop - padBottom);

                g2.setColor(BG_SURFACE);
                g2.fillRect(padLeft, padTop, plotW, plotH);

                Stroke defaultStroke = g2.getStroke();
                Stroke dashedGrid = new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10f, new float[]{4f, 4f}, 0f);
                g2.setFont(FONT_SMALL);
                FontMetrics fm = g2.getFontMetrics();

                for (int temp = 20; temp <= 140; temp += 20) {
                    int y = tempToY(temp, padTop, plotH);
                    g2.setColor(BORDER_SOFT);
                    g2.setStroke(dashedGrid);
                    g2.drawLine(padLeft, y, padLeft + plotW, y);

                    String lbl = temp + " °C";
                    g2.setColor(TEXT_SECONDARY);
                    g2.setStroke(defaultStroke);
                    g2.drawString(lbl, padLeft - fm.stringWidth(lbl) - 8, y + fm.getAscent() / 2 - 1);
                }

                g2.setColor(BORDER_SOFT);
                g2.setStroke(defaultStroke);
                g2.drawRect(padLeft, padTop, plotW, plotH);

                // Dashed crimson 110.0 C threshold line
                int threshY = tempToY(SAFETY_LIMIT_C, padTop, plotH);
                g2.setColor(CRIMSON);
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10f, new float[]{6f, 4f}, 0f));
                g2.drawLine(padLeft, threshY, padLeft + plotW, threshY);

                g2.setStroke(defaultStroke);
                String tLabel = "Alert Threshold (110.0 °C)";
                g2.drawString(tLabel, padLeft + plotW - fm.stringWidth(tLabel) - 6, threshY - 5);

                if (readings.isEmpty()) {
                    String empty = "Waiting for telemetry... Press [Space] for Demo Simulator or [A] for Spike";
                    g2.setFont(FONT_KPI_SUB);
                    FontMetrics efm = g2.getFontMetrics();
                    g2.setColor(TEXT_SECONDARY);
                    g2.drawString(empty, padLeft + Math.max(0, (plotW - efm.stringWidth(empty)) / 2), padTop + plotH / 2);
                    return;
                }

                int n = readings.size();
                double[] xs = new double[n];
                double[] ys = new double[n];
                for (int i = 0; i < n; i++) {
                    double ratio = (n == 1) ? 0.5 : ((double) i / (n - 1));
                    xs[i] = padLeft + ratio * plotW;
                    ys[i] = tempToYDouble(readings.get(i).getTemperatureC(), padTop, plotH);
                }

                // Gradient area shading
                if (n >= 2) {
                    Path2D area = new Path2D.Double();
                    area.moveTo(xs[0], padTop + plotH);
                    for (int i = 0; i < n; i++) {
                        area.lineTo(xs[i], ys[i]);
                    }
                    area.lineTo(xs[n - 1], padTop + plotH);
                    area.closePath();

                    g2.setPaint(new GradientPaint(
                            0, padTop, new Color(37, 99, 235, 64),
                            0, padTop + plotH, new Color(37, 99, 235, 4)));
                    g2.fill(area);

                    Path2D line = new Path2D.Double();
                    line.moveTo(xs[0], ys[0]);
                    for (int i = 1; i < n; i++) {
                        line.lineTo(xs[i], ys[i]);
                    }
                    g2.setColor(BRAND_BLUE);
                    g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(line);
                }

                // Status dots
                g2.setStroke(defaultStroke);
                for (int i = 0; i < n; i++) {
                    boolean abn = "ABNORMAL".equalsIgnoreCase(readings.get(i).getStatus());
                    g2.setColor(abn ? CRIMSON : EMERALD);
                    g2.fill(new Ellipse2D.Double(xs[i] - 3.5, ys[i] - 3.5, 7, 7));
                    g2.setColor(BG_SURFACE);
                    g2.draw(new Ellipse2D.Double(xs[i] - 3.5, ys[i] - 3.5, 7, 7));
                }

                // X-axis time labels
                g2.setFont(FONT_SMALL);
                g2.setColor(TEXT_SECONDARY);
                drawXLabel(g2, readings.get(0), (int) xs[0], padTop + plotH + 17, padLeft, padLeft + plotW);
                if (n >= 5) {
                    drawXLabel(g2, readings.get(n / 2), (int) xs[n / 2], padTop + plotH + 17, padLeft, padLeft + plotW);
                }
                if (n >= 2) {
                    drawXLabel(g2, readings.get(n - 1), (int) xs[n - 1], padTop + plotH + 17, padLeft, padLeft + plotW);
                }

                // Mouse-hover crosshair tooltip
                if (hoverPoint != null && hoverPoint.x >= padLeft && hoverPoint.x <= padLeft + plotW
                        && hoverPoint.y >= padTop && hoverPoint.y <= padTop + plotH) {
                    int bestIdx = 0;
                    double bestDist = Double.MAX_VALUE;
                    for (int i = 0; i < n; i++) {
                        double d = Math.abs(xs[i] - hoverPoint.x);
                        if (d < bestDist) {
                            bestDist = d;
                            bestIdx = i;
                        }
                    }

                    Reading hr = readings.get(bestIdx);
                    int hx = (int) Math.round(xs[bestIdx]);
                    int hy = (int) Math.round(ys[bestIdx]);

                    g2.setColor(new Color(15, 23, 42, 90));
                    g2.setStroke(dashedGrid);
                    g2.drawLine(hx, padTop, hx, padTop + plotH);
                    g2.drawLine(padLeft, hy, padLeft + plotW, hy);

                    g2.setStroke(new BasicStroke(2f));
                    g2.setColor(BRAND_BLUE);
                    g2.draw(new Ellipse2D.Double(hx - 6, hy - 6, 12, 12));

                    drawTooltip(g2, hr, hx, hy, padLeft, padTop, plotW, plotH);
                }
            } finally {
                g2.dispose();
            }
        }

        private void drawTooltip(Graphics2D g2, Reading r, int hx, int hy,
                                 int padLeft, int padTop, int plotW, int plotH) {
            String ts = r.getRecordedAt() != null ? TIME_FMT.format(r.getRecordedAt()) : "-";
            String line1 = ts + "  •  " + r.getDeviceId();
            String line2 = String.format(Locale.US, "Temp: %.1f °C   RMS: %.3f", r.getTemperatureC(), r.getSoundRms());
            String line3 = String.format(Locale.US, "%s  (%.0f%% conf)", r.getStatus(), r.getConfidence() * 100.0);

            g2.setFont(FONT_SMALL);
            FontMetrics fm = g2.getFontMetrics();
            int boxW = Math.max(fm.stringWidth(line1), Math.max(fm.stringWidth(line2), fm.stringWidth(line3))) + 20;
            int boxH = 58;

            int bx = (hx + 14 + boxW <= padLeft + plotW) ? hx + 14 : hx - boxW - 14;
            int by = Math.max(padTop + 6, Math.min(padTop + plotH - boxH - 6, hy - boxH / 2));

            g2.setColor(new Color(15, 23, 42, 235));
            g2.fillRoundRect(bx, by, boxW, boxH, 8, 8);
            g2.setColor(BORDER_CARD);
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(bx, by, boxW, boxH, 8, 8);

            g2.setColor(new Color(0x93, 0xC5, 0xFD));
            g2.drawString(line1, bx + 10, by + 16);
            g2.setColor(Color.WHITE);
            g2.drawString(line2, bx + 10, by + 33);
            g2.setColor("ABNORMAL".equalsIgnoreCase(r.getStatus()) ? new Color(0xFC, 0xA5, 0xA5) : new Color(0x6E, 0xE7, 0xB7));
            g2.drawString(line3, bx + 10, by + 50);
        }

        private void drawXLabel(Graphics2D g2, Reading r, int cx, int y, int minX, int maxX) {
            String lbl = (r.getRecordedAt() != null) ? TIME_FMT.format(r.getRecordedAt()) : ("#" + r.getId());
            int w = g2.getFontMetrics().stringWidth(lbl);
            g2.drawString(lbl, Math.max(minX, Math.min(maxX - w, cx - w / 2)), y);
        }

        private static int tempToY(double temp, int padTop, int plotH) {
            return (int) Math.round(tempToYDouble(temp, padTop, plotH));
        }

        private static double tempToYDouble(double temp, int padTop, int plotH) {
            double clamped = Math.max(MIN_TEMP, Math.min(MAX_TEMP, temp));
            return padTop + plotH - ((clamped - MIN_TEMP) / (MAX_TEMP - MIN_TEMP)) * plotH;
        }
    }

    /**
     * Visual segmented slot bar for CircularReadingQueue (maps N/60 across 24 crisp slots).
     */
    private static class SegmentedRingBufferBar extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final int SEGMENTS = 24;
        private int filled = 0;
        private int capacity = 60;

        SegmentedRingBufferBar() {
            setOpaque(false);
            setPreferredSize(new Dimension(120, 14));
        }

        void setOccupancy(int filled, int capacity) {
            this.filled = Math.max(0, filled);
            this.capacity = Math.max(1, capacity);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                int gap = 2;
                int segW = Math.max(3, (w - gap * (SEGMENTS - 1)) / SEGMENTS);
                int litSegments = (int) Math.round(((double) filled / capacity) * SEGMENTS);

                for (int i = 0; i < SEGMENTS; i++) {
                    int x = i * (segW + gap);
                    g2.setColor(i < litSegments ? BRAND_BLUE : BORDER_SOFT);
                    g2.fillRoundRect(x, 1, segW, h - 2, 3, 3);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * Peak severity horizontal progress bar for AlertMaxHeap (80 C to 140 C scale).
     */
    private static class SeverityProgressBar extends JPanel {
        private static final long serialVersionUID = 1L;
        private double peakTemp = 0.0;

        SeverityProgressBar() {
            setOpaque(false);
            setPreferredSize(new Dimension(120, 12));
        }

        void setPeakTemperature(double peakTemp) {
            this.peakTemp = peakTemp;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(BORDER_SOFT);
                g2.fillRoundRect(0, 1, w, h - 2, 6, 6);

                if (peakTemp > 0.0) {
                    double ratio = Math.max(0.08, Math.min(1.0, (peakTemp - 60.0) / (140.0 - 60.0)));
                    int fillW = (int) Math.round(w * ratio);
                    g2.setColor(peakTemp > SAFETY_LIMIT_C ? CRIMSON : AMBER);
                    g2.fillRoundRect(0, 1, fillW, h - 2, 6, 6);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    private static class FlatHeaderRenderer extends DefaultTableCellRenderer implements TableCellRenderer {
        private static final long serialVersionUID = 1L;

        FlatHeaderRenderer() {
            setOpaque(true);
            setBackground(BG_SUBTLE);
            setForeground(TEXT_HEADER);
            setFont(FONT_TABLE_HEADER);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CARD),
                    BorderFactory.createEmptyBorder(0, 8, 0, 8)
            ));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            setText(value == null ? "" : value.toString());
            if (column == 0 || column == 3 || column == 4 || column == 6) {
                setHorizontalAlignment(SwingConstants.RIGHT);
            } else if (column == 5) {
                setHorizontalAlignment(SwingConstants.CENTER);
            } else {
                setHorizontalAlignment(SwingConstants.LEFT);
            }
            return this;
        }
    }

    private static class AlternatingRowRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        AlternatingRowRenderer(int alignment) {
            setHorizontalAlignment(alignment);
            setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (!isSelected) {
                c.setBackground((row % 2 == 0) ? BG_SURFACE : BG_SUBTLE);
                c.setForeground(TEXT_PRIMARY);
            }
            return c;
        }
    }

    private static class StatusPillCellRenderer extends JPanel implements TableCellRenderer {
        private static final long serialVersionUID = 1L;
        private final PillBadge pill = new PillBadge("NORMAL", EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);

        StatusPillCellRenderer() {
            super(new GridBagLayout());
            setOpaque(true);
            setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            pill.configure(FONT_CARD_TITLE, 12, 3, 10);
            add(pill);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            String status = (value == null) ? "UNKNOWN" : value.toString().trim().toUpperCase();
            if ("NORMAL".equals(status)) {
                pill.setBadge("NORMAL", EMERALD_DARK, EMERALD_FILL, EMERALD_BORDER);
            } else if ("ABNORMAL".equals(status)) {
                pill.setBadge("ABNORMAL", CRIMSON_DARK, CRIMSON_FILL, CRIMSON_BORDER);
            } else {
                pill.setBadge(status, AMBER_DARK, AMBER_FILL, AMBER_BORDER);
            }
            setBackground(isSelected ? BRAND_BLUE_FILL : ((row % 2 == 0) ? BG_SURFACE : BG_SUBTLE));
            return this;
        }
    }

    private static class DashboardSnapshot {
        final long total;
        final long abnormal;
        final List<Reading> recent25;
        final List<Reading> chronological60;
        final double movingAvg;
        final int queueSize;
        final int queueCapacity;
        final Reading topCritical;
        final int criticalCount;
        final int unackedCount;
        final int activeDevices;
        final Reading latest;
        final Reading latestDeviceReading;
        final Reading latestAbnormalInLog;
        final Instant polledAt;

        DashboardSnapshot(long total, long abnormal, List<Reading> recent25,
                          List<Reading> chronological60, double movingAvg, int queueSize, int queueCapacity,
                          Reading topCritical, int criticalCount, int unackedCount, int activeDevices,
                          Reading latest, Reading latestDeviceReading, Reading latestAbnormalInLog, Instant polledAt) {
            this.total = total;
            this.abnormal = abnormal;
            this.recent25 = recent25;
            this.chronological60 = chronological60;
            this.movingAvg = movingAvg;
            this.queueSize = queueSize;
            this.queueCapacity = queueCapacity;
            this.topCritical = topCritical;
            this.criticalCount = criticalCount;
            this.unackedCount = unackedCount;
            this.activeDevices = activeDevices;
            this.latest = latest;
            this.latestDeviceReading = latestDeviceReading;
            this.latestAbnormalInLog = latestAbnormalInLog;
            this.polledAt = polledAt;
        }
    }

    public static void main(String[] args) throws Exception {
        Config config = new Config();

        for (String arg : args) {
            if ("--check".equalsIgnoreCase(arg)) {
                Registry registry = LocateRegistry.getRegistry(config.getRmiHost(), config.getRmiPort());
                MonitorService service = (MonitorService) registry.lookup(config.getRmiServiceName());
                System.out.println("[Dashboard --check] Total=" + service.getTotalCount()
                        + ", Abnormal=" + service.getAbnormalCount()
                        + ", MovingAvg=" + String.format(Locale.US, "%.2f", service.getMovingAverageTemp()) + "C"
                        + ", Queue=" + service.getQueueSize() + "/" + service.getQueueCapacity()
                        + ", CriticalHeap=" + service.getCriticalAlertCount()
                        + ", UnackedStack=" + service.getUnacknowledgedAlertCount()
                        + ", ActiveDevices=" + service.getActiveDeviceCount());
                for (Reading r : service.getRecentReadings(5)) {
                    System.out.println("  " + r);
                }
                return;
            }
        }

        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Default LookAndFeel is fine
            }
            new Dashboard(config).setVisible(true);
        });
    }
}

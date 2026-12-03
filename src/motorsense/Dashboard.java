package motorsense;

import motorsense.ui.StatusPill;
import motorsense.ui.StatusPillCellRenderer;
import motorsense.ui.TemperatureChartPanel;
import motorsense.ui.Theme;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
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
 * Light-Mode Enterprise Telemetry & Anomaly Monitoring Cockpit for MOTORSENSE AI.
 * Polls RmiServer every 1.0 s off the EDT via ScheduledExecutorService and showcases
 * the live Java RMI + JDBC pipeline alongside all four custom Data Structures.
 *
 * Run with `--check` in headless environments for non-GUI RMI smoke verification.
 */
public class Dashboard extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final double SAFETY_LIMIT_C = 110.0;
    private static final long STALE_THRESHOLD_SECONDS = 10L;

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter EXPORT_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss").withZone(ZoneId.systemDefault());

    private final transient Config config;
    private transient MonitorService monitorService;
    private final transient ScheduledExecutorService scheduler;
    private transient ScheduledFuture<?> simulatorTask;
    private final transient Random random = new Random();
    private int simTick = 0;

    // Latest snapshot cache for background CSV export
    private volatile transient List<Reading> cachedRecentReadings = Collections.emptyList();

    // Header & Toolbar controls
    private final StatusPill connectionPill = new StatusPill(
            "NO CONNECTION • Retrying...", Theme.OFFLINE_TEXT, Theme.OFFLINE_FILL, Theme.OFFLINE_BORDER);
    private final JToggleButton demoSimToggle =
            Theme.createSimulatorToggle("Demo Simulator: OFF", Theme.FONT_ACTION);
    private final JButton injectSpikeBtn = Theme.createActionButton(
            "Inject Anomaly Spike", Theme.ABNORMAL_TEXT, Theme.ABNORMAL_FILL, Theme.ABNORMAL_BORDER, Theme.FONT_ACTION);
    private final JButton exportCsvBtn = Theme.createActionButton(
            "Export CSV", Theme.TEXT_BUTTON, Theme.BG_SURFACE, Theme.BORDER_STRONG, Theme.FONT_ACTION);

    // Card 1: System Health Status
    private final StatusPill healthBadge = new StatusPill(
            "NO CONNECTION", Theme.OFFLINE_TEXT, Theme.OFFLINE_FILL, Theme.OFFLINE_BORDER);
    private final JLabel healthDetailLabel = new JLabel("Connecting to RMI service...");

    // Card 2: Engine Temperature
    private final JLabel engineTempLabel = new JLabel("--.- °C");
    private final JLabel tempDeltaLabel = new JLabel("Waiting for 60-pt avg...");
    private final JLabel safetyLimitLabel = new JLabel("Safety Limit: 110.0 °C");

    // Card 3: Acoustic RMS & AI Confidence
    private final JLabel soundRmsValueLabel = new JLabel("N/A");
    private final JLabel soundRmsSubLabel = new JLabel("Acoustic Sound RMS");
    private final JLabel confidenceValueLabel = new JLabel("Model Confidence: --%");
    private final JProgressBar confidenceBar = new JProgressBar(0, 100);

    // Card 4: Session Telemetry Counts
    private final JLabel totalCountLabel = new JLabel("0");
    private final JLabel normalCountLabel = new JLabel("0");
    private final JLabel abnormalCountLabel = new JLabel("0");

    // Chart & Data Structures Inspector
    private final TemperatureChartPanel chartPanel = new TemperatureChartPanel();
    private final JLabel queueOccupancyLabel = new JLabel("0 / 60 slots");
    private final JProgressBar queueBar = new JProgressBar(0, 60);
    private final JLabel queueAvgLabel = new JLabel("Moving Avg: --.- °C");

    private final JLabel heapPeakLabel = new JLabel("Heap empty — no abnormal peaks recorded");
    private final JLabel heapCountLabel = new JLabel("Critical Alerts in Heap: 0");

    private final JLabel stackPendingLabel = new JLabel("Pending Unacknowledged: 0");
    private final JLabel stackTopLabel = new JLabel("Top Alert: None");
    private final JButton ackTopAlertBtn = Theme.createActionButton(
            "Acknowledge Top Alert (Pop)", Theme.TEXT_DISABLED, Theme.BG_SUBTLE, Theme.BORDER, Theme.FONT_BODY_BOLD);

    private final JLabel hashDeviceCountLabel = new JLabel("Active Devices: 0");
    private final JLabel hashDeviceDetailLabel = new JLabel("Latest Device: None");

    // Telemetry Table & Footer
    private final DefaultTableModel tableModel;
    private final JLabel footerPollLabel = new JLabel("Last Poll: --:--:--  |  Interval: 1.0 s");
    private final JLabel footerActionLabel = new JLabel("Ready.");

    public Dashboard(Config config) {
        super("MOTORSENSE AI — Engine Telemetry & Anomaly Monitor");
        this.config = config;
        this.scheduler = Executors.newScheduledThreadPool(2);

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1320, 840);
        setMinimumSize(new Dimension(1100, 720));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(Theme.BG_CANVAS);
        root.setBorder(BorderFactory.createEmptyBorder(12, 16, 10, 16));
        setContentPane(root);

        // 1. Header & Evaluator Toolbar
        root.add(buildHeaderPanel(), BorderLayout.NORTH);

        // 2. Center Body: KPI Row + Split Analytics + Telemetry Log
        JPanel body = new JPanel(new BorderLayout(12, 12));
        body.setOpaque(false);
        body.add(buildKpiRow(), BorderLayout.NORTH);
        body.add(buildSplitWorkspace(), BorderLayout.CENTER);

        String[] columns = {"ID", "Timestamp", "Device ID", "Engine Temp (°C)", "Sound RMS", "Status", "Confidence"};
        tableModel = new DefaultTableModel(columns, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        body.add(buildTablePanel(), BorderLayout.SOUTH);
        root.add(body, BorderLayout.CENTER);

        // 3. Footer Status Bar
        root.add(buildFooterBar(), BorderLayout.SOUTH);

        Theme.updateAckButtonState(ackTopAlertBtn, false);
        wireButtonActions();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                scheduler.shutdownNow();
            }
        });

        // Poll RMI every 1000 ms off the EDT
        scheduler.scheduleAtFixedRate(this::pollRmiSafely, 0, 1000, TimeUnit.MILLISECONDS);
    }

    private JPanel buildHeaderPanel() {
        JPanel header = Theme.createCardPanel(12);
        header.setLayout(new GridLayout(2, 1, 0, 6));

        // Row 1: Title + Badge (left) | Connection Pill (right)
        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);

        JPanel titleGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        titleGroup.setOpaque(false);

        JLabel title = new JLabel("MOTORSENSE AI");
        title.setFont(Theme.FONT_APP_TITLE);
        title.setForeground(Theme.TEXT_PRIMARY);
        titleGroup.add(title);

        StatusPill stackBadge = new StatusPill(
                "RMI • JDBC • DS", Theme.BRAND_BLUE, Theme.BRAND_BLUE_FILL, Theme.BRAND_BLUE_BADGE_BORDER);
        stackBadge.setLargeStyle(Theme.FONT_BADGE, 12, 4, 10);
        titleGroup.add(stackBadge);

        connectionPill.setLargeStyle(Theme.FONT_ACTION, 16, 5, 12);
        JPanel connWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        connWrap.setOpaque(false);
        connWrap.add(connectionPill);

        topRow.add(titleGroup, BorderLayout.WEST);
        topRow.add(connWrap, BorderLayout.EAST);

        // Row 2: Subtitle (left) | Evaluator Action Toolbar (right)
        JPanel bottomRow = new JPanel(new BorderLayout(12, 0));
        bottomRow.setOpaque(false);

        JLabel subtitle = new JLabel(
                "Intelligent Engine Abnormality Detection — Temperature & Acoustic Telemetry Monitor");
        subtitle.setFont(Theme.FONT_SUBTITLE);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        subtitle.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));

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
        JPanel row = new JPanel(new GridLayout(1, 4, 12, 12));
        row.setOpaque(false);

        // Card 1: System Health Status
        JPanel card1 = Theme.createCardPanel(12);
        card1.setLayout(new BorderLayout(6, 6));
        card1.add(Theme.createCardHeaderLabel("System Health Status"), BorderLayout.NORTH);

        JPanel c1Center = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        c1Center.setOpaque(false);
        healthBadge.setLargeStyle(Theme.FONT_HEALTH_PILL, 16, 7, 16);
        c1Center.add(healthBadge);
        card1.add(c1Center, BorderLayout.CENTER);

        healthDetailLabel.setFont(Theme.FONT_KPI_SUBTITLE);
        healthDetailLabel.setForeground(Theme.TEXT_SECONDARY);
        card1.add(healthDetailLabel, BorderLayout.SOUTH);

        // Card 2: Engine Temperature
        JPanel card2 = Theme.createCardPanel(12);
        card2.setLayout(new BorderLayout(6, 4));
        card2.add(Theme.createCardHeaderLabel("Engine Temperature"), BorderLayout.NORTH);

        engineTempLabel.setFont(Theme.FONT_KPI_VALUE);
        engineTempLabel.setForeground(Theme.TEXT_PRIMARY);
        card2.add(engineTempLabel, BorderLayout.CENTER);

        JPanel c2Bottom = new JPanel(new GridLayout(2, 1, 0, 2));
        c2Bottom.setOpaque(false);
        tempDeltaLabel.setFont(Theme.FONT_KPI_SUBTITLE);
        tempDeltaLabel.setForeground(Theme.TEXT_SECONDARY);
        safetyLimitLabel.setFont(Theme.FONT_KPI_SUBTITLE);
        safetyLimitLabel.setForeground(Theme.TEXT_SECONDARY);
        c2Bottom.add(tempDeltaLabel);
        c2Bottom.add(safetyLimitLabel);
        card2.add(c2Bottom, BorderLayout.SOUTH);

        // Card 3: Acoustic RMS & AI Confidence
        JPanel card3 = Theme.createCardPanel(12);
        card3.setLayout(new BorderLayout(6, 4));
        card3.add(Theme.createCardHeaderLabel("Acoustic RMS & AI Confidence"), BorderLayout.NORTH);

        soundRmsValueLabel.setFont(Theme.FONT_KPI_VALUE);
        soundRmsValueLabel.setForeground(Theme.TEXT_PRIMARY);
        card3.add(soundRmsValueLabel, BorderLayout.CENTER);

        JPanel c3Bottom = new JPanel(new GridLayout(3, 1, 0, 3));
        c3Bottom.setOpaque(false);
        soundRmsSubLabel.setFont(Theme.FONT_KPI_SUBTITLE);
        soundRmsSubLabel.setForeground(Theme.TEXT_SECONDARY);
        confidenceValueLabel.setFont(Theme.FONT_KPI_SUBTITLE);
        confidenceValueLabel.setForeground(Theme.TEXT_SECONDARY);

        confidenceBar.setStringPainted(false);
        confidenceBar.setPreferredSize(new Dimension(100, 10));
        confidenceBar.setForeground(Theme.BRAND_BLUE);
        confidenceBar.setBackground(Theme.GRIDLINE);
        confidenceBar.setBorder(BorderFactory.createLineBorder(Theme.BORDER));

        c3Bottom.add(soundRmsSubLabel);
        c3Bottom.add(confidenceValueLabel);
        c3Bottom.add(confidenceBar);
        card3.add(c3Bottom, BorderLayout.SOUTH);

        // Card 4: Session Telemetry Counts
        JPanel card4 = Theme.createCardPanel(12);
        card4.setLayout(new BorderLayout(6, 6));
        card4.add(Theme.createCardHeaderLabel("Session Telemetry Counts"), BorderLayout.NORTH);

        JPanel c4Grid = new JPanel(new GridLayout(1, 3, 8, 0));
        c4Grid.setOpaque(false);
        c4Grid.add(buildMiniStat("Total", totalCountLabel, Theme.TEXT_PRIMARY));
        c4Grid.add(buildMiniStat("Normal", normalCountLabel, Theme.NORMAL_TEXT));
        c4Grid.add(buildMiniStat("Abnormal", abnormalCountLabel, Theme.ABNORMAL_TEXT));
        card4.add(c4Grid, BorderLayout.CENTER);

        JLabel c4Note = new JLabel("Persisted & queried via RMI");
        c4Note.setFont(Theme.FONT_KPI_SUBTITLE);
        c4Note.setForeground(Theme.TEXT_SECONDARY);
        card4.add(c4Note, BorderLayout.SOUTH);

        row.add(card1);
        row.add(card2);
        row.add(card3);
        row.add(card4);
        return row;
    }

    private JPanel buildMiniStat(String labelText, JLabel valueLabel, Color valueColor) {
        JPanel box = new JPanel(new BorderLayout(0, 2));
        box.setOpaque(false);
        valueLabel.setFont(Theme.FONT_KPI_VALUE);
        valueLabel.setForeground(valueColor);
        JLabel caption = new JLabel(labelText);
        caption.setFont(Theme.FONT_KPI_SUBTITLE);
        caption.setForeground(Theme.TEXT_SECONDARY);
        box.add(valueLabel, BorderLayout.CENTER);
        box.add(caption, BorderLayout.SOUTH);
        return box;
    }

    private JPanel buildSplitWorkspace() {
        JPanel split = new JPanel(new GridBagLayout());
        split.setOpaque(false);

        // Left Panel (64%): Engine Temperature Trend Chart
        JPanel chartCard = Theme.createCardPanel(12);
        chartCard.setLayout(new BorderLayout(0, 8));
        JPanel chartHeader = new JPanel(new BorderLayout(8, 0));
        chartHeader.setOpaque(false);

        JLabel chartTitle = new JLabel("LIVE ENGINE TEMPERATURE TREND (LAST 60 READINGS)");
        chartTitle.setFont(Theme.FONT_CHART_TITLE);
        chartTitle.setForeground(Theme.TEXT_SECONDARY);
        chartHeader.add(chartTitle, BorderLayout.WEST);

        JLabel chartLegend = new JLabel("Blue: Temp Trend  •  Dots: Status  •  Dashed Red: 110.0 °C Limit");
        chartLegend.setFont(Theme.FONT_CHART_AXIS);
        chartLegend.setForeground(Theme.TEXT_SECONDARY);
        chartHeader.add(chartLegend, BorderLayout.EAST);

        chartCard.add(chartHeader, BorderLayout.NORTH);
        chartCard.add(chartPanel, BorderLayout.CENTER);

        // Right Panel (36%): Live Data Structures Inspector (4 Stacked Sub-Cards)
        JPanel dsColumn = new JPanel(new GridLayout(4, 1, 0, 8));
        dsColumn.setOpaque(false);

        // Sub-Card A: Circular Queue
        JPanel dsA = Theme.createCardPanel(10);
        dsA.setLayout(new BorderLayout(4, 4));
        dsA.add(Theme.createCardHeaderLabel("Circular Queue (Ring Buffer • O(1))"), BorderLayout.NORTH);
        JPanel dsAMid = new JPanel(new BorderLayout(8, 2));
        dsAMid.setOpaque(false);
        queueOccupancyLabel.setFont(Theme.FONT_DS_READOUT);
        queueOccupancyLabel.setForeground(Theme.TEXT_PRIMARY);
        queueAvgLabel.setFont(Theme.FONT_DS_READOUT);
        queueAvgLabel.setForeground(Theme.BRAND_BLUE);
        dsAMid.add(queueOccupancyLabel, BorderLayout.WEST);
        dsAMid.add(queueAvgLabel, BorderLayout.EAST);
        dsA.add(dsAMid, BorderLayout.CENTER);
        queueBar.setPreferredSize(new Dimension(100, 8));
        queueBar.setForeground(Theme.BRAND_BLUE);
        queueBar.setBackground(Theme.GRIDLINE);
        queueBar.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        dsA.add(queueBar, BorderLayout.SOUTH);

        // Sub-Card B: Max-Heap
        JPanel dsB = Theme.createCardPanel(10);
        dsB.setLayout(new BorderLayout(4, 3));
        dsB.add(Theme.createCardHeaderLabel("Max-Heap (Priority Queue • O(log n))"), BorderLayout.NORTH);
        heapPeakLabel.setFont(Theme.FONT_DS_READOUT);
        heapPeakLabel.setForeground(Theme.TEXT_PRIMARY);
        heapCountLabel.setFont(Theme.FONT_BODY);
        heapCountLabel.setForeground(Theme.TEXT_SECONDARY);
        dsB.add(heapPeakLabel, BorderLayout.CENTER);
        dsB.add(heapCountLabel, BorderLayout.SOUTH);

        // Sub-Card C: Alert Stack
        JPanel dsC = Theme.createCardPanel(10);
        dsC.setLayout(new BorderLayout(8, 3));
        dsC.add(Theme.createCardHeaderLabel("Alert Stack (LIFO Triage • O(1))"), BorderLayout.NORTH);
        JPanel dsCText = new JPanel(new GridLayout(2, 1, 0, 2));
        dsCText.setOpaque(false);
        stackPendingLabel.setFont(Theme.FONT_DS_READOUT);
        stackPendingLabel.setForeground(Theme.TEXT_PRIMARY);
        stackTopLabel.setFont(Theme.FONT_BODY);
        stackTopLabel.setForeground(Theme.TEXT_SECONDARY);
        dsCText.add(stackPendingLabel);
        dsCText.add(stackTopLabel);
        dsC.add(dsCText, BorderLayout.CENTER);
        dsC.add(ackTopAlertBtn, BorderLayout.EAST);

        // Sub-Card D: Device Hash Table
        JPanel dsD = Theme.createCardPanel(10);
        dsD.setLayout(new BorderLayout(4, 3));
        dsD.add(Theme.createCardHeaderLabel("Device Hash Table (Separate Chaining • O(1))"), BorderLayout.NORTH);
        hashDeviceCountLabel.setFont(Theme.FONT_DS_READOUT);
        hashDeviceCountLabel.setForeground(Theme.TEXT_PRIMARY);
        hashDeviceDetailLabel.setFont(Theme.FONT_BODY);
        hashDeviceDetailLabel.setForeground(Theme.TEXT_SECONDARY);
        dsD.add(hashDeviceCountLabel, BorderLayout.CENTER);
        dsD.add(hashDeviceDetailLabel, BorderLayout.SOUTH);

        dsColumn.add(dsA);
        dsColumn.add(dsB);
        dsColumn.add(dsC);
        dsColumn.add(dsD);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        gbc.gridx = 0;
        gbc.weightx = 0.64;
        gbc.insets = new Insets(0, 0, 0, 12);
        split.add(chartCard, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.36;
        gbc.insets = new Insets(0, 0, 0, 0);
        split.add(dsColumn, gbc);

        return split;
    }

    private JPanel buildTablePanel() {
        JPanel card = Theme.createCardPanel(12);
        card.setLayout(new BorderLayout(0, 8));
        card.add(Theme.createCardHeaderLabel("Recent Telemetry Log (Latest 25 Readings)"), BorderLayout.NORTH);

        JTable table = new JTable(tableModel);
        table.setRowHeight(34);
        table.setFont(Theme.FONT_TABLE);
        table.setForeground(Theme.TEXT_PRIMARY);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setGridColor(Theme.BORDER);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setSelectionBackground(Theme.BRAND_BLUE_FILL);
        table.setSelectionForeground(Theme.TEXT_PRIMARY);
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
        table.getColumnModel().getColumn(2).setPreferredWidth(145);
        table.getColumnModel().getColumn(5).setPreferredWidth(125);

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setPreferredSize(new Dimension(100, 180));
        scrollPane.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        scrollPane.getViewport().setBackground(Theme.BG_SURFACE);

        card.add(scrollPane, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFooterBar() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createEmptyBorder(2, 4, 0, 4));

        footerPollLabel.setFont(Theme.FONT_FOOTER);
        footerPollLabel.setForeground(Theme.TEXT_SECONDARY);
        footerActionLabel.setFont(Theme.FONT_FOOTER);
        footerActionLabel.setForeground(Theme.TEXT_SECONDARY);

        footer.add(footerPollLabel, BorderLayout.WEST);
        footer.add(footerActionLabel, BorderLayout.EAST);
        return footer;
    }

    private void wireButtonActions() {
        demoSimToggle.addActionListener(e -> {
            boolean active = demoSimToggle.isSelected();
            demoSimToggle.setText(active ? "Demo Simulator: ON" : "Demo Simulator: OFF");
            demoSimToggle.repaint();

            if (active) {
                simTick = 0;
                simulatorTask = scheduler.scheduleAtFixedRate(this::sendSimulatorTick, 0, 1000, TimeUnit.MILLISECONDS);
                setFooterAction("Demo Simulator started (demo-rig-01 @ 1.0 s)");
            } else {
                if (simulatorTask != null) {
                    simulatorTask.cancel(false);
                    simulatorTask = null;
                }
                setFooterAction("Demo Simulator stopped.");
            }
        });

        injectSpikeBtn.addActionListener(e -> scheduler.execute(() -> {
            try {
                Reading spike = new Reading(0L, "manual-test", 118.5, 0.78, "ABNORMAL", 0.96, Instant.now());
                Reading saved = getMonitorService().submitReading(spike);
                setFooterAction("Injected anomaly spike #" + saved.getId() + " (118.5 °C)");
                pollRmiSafely();
            } catch (Exception ex) {
                monitorService = null;
                setFooterAction("Inject failed: RmiServer offline (retrying automatically)");
            }
        }));

        ackTopAlertBtn.addActionListener(e -> scheduler.execute(() -> {
            try {
                Reading popped = getMonitorService().acknowledgeLatestAlert();
                if (popped != null) {
                    setFooterAction(String.format(Locale.US,
                            "Acknowledged: %s (%.1f °C)", popped.getDeviceId(), popped.getTemperatureC()));
                } else {
                    setFooterAction("Alert Stack is empty — nothing to acknowledge.");
                }
                pollRmiSafely();
            } catch (Exception ex) {
                monitorService = null;
                setFooterAction("Acknowledge failed: RmiServer offline");
            }
        }));

        exportCsvBtn.addActionListener(e -> scheduler.execute(() -> {
            List<Reading> snapshot = cachedRecentReadings;
            if (snapshot == null || snapshot.isEmpty()) {
                setFooterAction("No telemetry rows loaded yet to export.");
                return;
            }
            String fileName = "motorsense_export_" + EXPORT_FMT.format(Instant.now()) + ".csv";
            try {
                Path out = writeReadingsCsv(snapshot, Paths.get(fileName));
                setFooterAction("Exported " + snapshot.size() + " rows -> " + out.getFileName());
            } catch (IOException ex) {
                setFooterAction("CSV export failed: " + ex.getMessage());
            }
        }));
    }

    /**
     * Writes readings to a UTF-8 CSV file off the EDT. Exposed publicly for automated QA tests.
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
            setFooterAction("Simulator waiting for RMI reconnection...");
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

        connectionPill.setPillStyle(
                "RMI CONNECTED • " + config.getRmiHost() + ":" + config.getRmiPort(),
                Theme.NORMAL_TEXT, Theme.NORMAL_FILL, Theme.NORMAL_BORDER);

        // Card 1: Health Status
        if (s.latest == null) {
            healthBadge.setPillStyle("NO NEW DATA", Theme.WARN_TEXT, Theme.WARN_FILL, Theme.WARN_BORDER);
            healthDetailLabel.setText("No readings received yet — waiting for stream");
        } else {
            long ageSec = (s.latest.getRecordedAt() != null)
                    ? Duration.between(s.latest.getRecordedAt(), s.polledAt).getSeconds()
                    : 0L;
            if (ageSec > STALE_THRESHOLD_SECONDS) {
                healthBadge.setPillStyle("NO NEW DATA", Theme.WARN_TEXT, Theme.WARN_FILL, Theme.WARN_BORDER);
                healthDetailLabel.setText("Telemetry stream paused (>" + ageSec + "s since last packet)");
            } else if ("ABNORMAL".equalsIgnoreCase(s.latest.getStatus())) {
                healthBadge.setPillStyle("ABNORMAL", Theme.ABNORMAL_TEXT, Theme.ABNORMAL_FILL, Theme.ABNORMAL_BORDER);
                healthDetailLabel.setText("ALERT: Thermal/acoustic anomaly threshold exceeded");
            } else if ("NORMAL".equalsIgnoreCase(s.latest.getStatus())) {
                healthBadge.setPillStyle("NORMAL", Theme.NORMAL_TEXT, Theme.NORMAL_FILL, Theme.NORMAL_BORDER);
                healthDetailLabel.setText("Operating within safe thermal and acoustic limits");
            } else {
                healthBadge.setPillStyle("UNKNOWN", Theme.WARN_TEXT, Theme.WARN_FILL, Theme.WARN_BORDER);
                healthDetailLabel.setText("Unclassified sensor state reported");
            }
        }

        // Card 2: Engine Temperature
        if (s.latest != null) {
            engineTempLabel.setText(String.format(Locale.US, "%.1f °C", s.latest.getTemperatureC()));
            engineTempLabel.setForeground(
                    s.latest.getTemperatureC() > SAFETY_LIMIT_C ? Theme.ABNORMAL_TEXT : Theme.TEXT_PRIMARY);
            if (!Double.isNaN(s.movingAvg)) {
                double delta = s.latest.getTemperatureC() - s.movingAvg;
                String sign = delta >= 0 ? "+" : "";
                tempDeltaLabel.setText(String.format(Locale.US, "%s%.1f °C vs. 60-pt avg", sign, delta));
            } else {
                tempDeltaLabel.setText("60-pt avg pending");
            }
        } else {
            engineTempLabel.setText("--.- °C");
            engineTempLabel.setForeground(Theme.TEXT_PRIMARY);
            tempDeltaLabel.setText("Waiting for telemetry");
        }

        // Card 3: Sound RMS & Confidence
        if (s.latest != null) {
            double rms = s.latest.getSoundRms();
            soundRmsValueLabel.setText(Double.isNaN(rms)
                    ? "N/A"
                    : String.format(Locale.US, "%.3f", rms));
            int pct = (int) Math.round(Math.max(0.0, Math.min(1.0, s.latest.getConfidence())) * 100.0);
            confidenceValueLabel.setText(String.format(Locale.US, "Model Confidence: %.1f%%", s.latest.getConfidence() * 100.0));
            confidenceBar.setValue(pct);
        } else {
            soundRmsValueLabel.setText("N/A");
            confidenceValueLabel.setText("Model Confidence: --%");
            confidenceBar.setValue(0);
        }

        // Card 4: Session Counts
        long normalCount = Math.max(0L, s.total - s.abnormal);
        totalCountLabel.setText(String.valueOf(s.total));
        normalCountLabel.setText(String.valueOf(normalCount));
        abnormalCountLabel.setText(String.valueOf(s.abnormal));

        // Chart
        chartPanel.setReadings(s.chronological60);

        // Data Structures Inspector
        queueOccupancyLabel.setText(s.queueSize + " / " + s.queueCapacity + " slots");
        queueBar.setMaximum(Math.max(1, s.queueCapacity));
        queueBar.setValue(s.queueSize);
        queueAvgLabel.setText(Double.isNaN(s.movingAvg)
                ? "Moving Avg: --.- °C"
                : String.format(Locale.US, "Moving Avg: %.2f °C", s.movingAvg));

        if (s.topCritical != null) {
            String ts = s.topCritical.getRecordedAt() != null ? TIME_FMT.format(s.topCritical.getRecordedAt()) : "-";
            heapPeakLabel.setText(String.format(Locale.US, "Peak: %.1f °C (%s @ %s)",
                    s.topCritical.getTemperatureC(), s.topCritical.getDeviceId(), ts));
        } else {
            heapPeakLabel.setText("Heap empty — no abnormal peaks recorded");
        }
        heapCountLabel.setText("Critical Alerts in Heap: " + s.criticalCount);

        stackPendingLabel.setText("Pending Unacknowledged: " + s.unackedCount);
        if (s.unackedCount > 0 && s.latestAbnormalInLog != null) {
            stackTopLabel.setText(String.format(Locale.US, "Top: %s (%.1f °C)",
                    s.latestAbnormalInLog.getDeviceId(), s.latestAbnormalInLog.getTemperatureC()));
        } else if (s.unackedCount > 0) {
            stackTopLabel.setText("Top: Ready for LIFO acknowledgment");
        } else {
            stackTopLabel.setText("Top Alert: None pending");
        }
        Theme.updateAckButtonState(ackTopAlertBtn, s.unackedCount > 0);

        hashDeviceCountLabel.setText("Active Devices: " + s.activeDevices);
        if (s.latestDeviceReading != null) {
            String ts = s.latestDeviceReading.getRecordedAt() != null
                    ? TIME_FMT.format(s.latestDeviceReading.getRecordedAt()) : "-";
            hashDeviceDetailLabel.setText(String.format(Locale.US, "Latest: %s (%.1f °C @ %s)",
                    s.latestDeviceReading.getDeviceId(), s.latestDeviceReading.getTemperatureC(), ts));
        } else {
            hashDeviceDetailLabel.setText("Latest Device: None");
        }

        // Table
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

        footerPollLabel.setText("Last Poll: " + TIME_FMT.format(s.polledAt) + "  |  Interval: 1.0 s");
    }

    private void applyDisconnectedState() {
        connectionPill.setPillStyle(
                "NO CONNECTION • Retrying...",
                Theme.OFFLINE_TEXT, Theme.OFFLINE_FILL, Theme.OFFLINE_BORDER);
        healthBadge.setPillStyle("NO CONNECTION", Theme.OFFLINE_TEXT, Theme.OFFLINE_FILL, Theme.OFFLINE_BORDER);
        healthDetailLabel.setText("Start RmiServer on port " + config.getRmiPort() + " to resume monitoring");
        footerPollLabel.setText("Last Poll: Disconnected  |  Auto-retrying every 1.0 s");
    }

    private void setFooterAction(String text) {
        SwingUtilities.invokeLater(() -> footerActionLabel.setText(text));
    }

    private synchronized MonitorService getMonitorService() throws Exception {
        if (monitorService == null) {
            Registry registry = LocateRegistry.getRegistry(config.getRmiHost(), config.getRmiPort());
            monitorService = (MonitorService) registry.lookup(config.getRmiServiceName());
        }
        return monitorService;
    }

    /**
     * Flat enterprise JTableHeader renderer avoiding segmented GTK/Metal bevels.
     */
    private static class FlatHeaderRenderer extends DefaultTableCellRenderer implements TableCellRenderer {
        private static final long serialVersionUID = 1L;

        FlatHeaderRenderer() {
            setOpaque(true);
            setBackground(Theme.BG_SUBTLE);
            setForeground(Theme.TEXT_HEADER);
            setFont(Theme.FONT_TABLE_HEADER);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER_STRONG),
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
                c.setBackground((row % 2 == 0) ? Theme.BG_SURFACE : Theme.BG_SUBTLE);
                c.setForeground(Theme.TEXT_PRIMARY);
            }
            return c;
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

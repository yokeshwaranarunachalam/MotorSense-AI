package motorsense;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.rmi.Naming;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTTP-to-RMI Gateway with CORS & Web Cockpit API support.
 * Routes:
 *   GET  /              -> Serves index.html cockpit UI (if present)
 *   GET  /health        -> Health probe
 *   POST /api/readings  -> Validates JSON reading and forwards to RmiServer via Java RMI
 *   GET  /api/dashboard -> Returns aggregated live RMI + Data Structures snapshot as JSON
 *   POST /api/alerts/ack-> Pops the top unacknowledged alert from AlertStack via RMI
 */
public class Gateway {
    private static final Pattern JSON_ENTRY = Pattern.compile(
            "\"([A-Za-z0-9_]+)\"\\s*:\\s*(?:\"([^\"]*)\"|(-?\\d+(?:\\.\\d+)?))"
    );

    private final Config config;
    private MonitorService monitorService;

    public Gateway(Config config) {
        this.config = config;
    }

    public static void main(String[] args) throws Exception {
        Config config = new Config();
        Gateway gateway = new Gateway(config);
        gateway.start();
    }

    public void start() throws IOException {
        int port = config.getGatewayPort();
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/", this::handleRoot);
        server.createContext("/health", this::handleHealth);
        server.createContext("/api/readings", this::handleReadings);
        server.createContext("/api/dashboard", this::handleDashboard);
        server.createContext("/api/alerts/ack", this::handleAckAlert);

        server.setExecutor(null);
        server.start();

        System.out.println("[Gateway] HTTP server listening on http://0.0.0.0:" + port);
        System.out.println("[Gateway] Forwarding readings to RMI "
                + config.getRmiHost() + ":" + config.getRmiPort() + "/" + config.getRmiServiceName());
    }

    private void handleRoot(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            sendJson(exchange, 404, "{\"ok\":false,\"error\":\"Not found\"}");
            return;
        }
        Path indexPath = Paths.get("index.html");
        if (!Files.exists(indexPath)) {
            sendJson(exchange, 200, "{\"ok\":true,\"message\":\"MOTORSENSE AI Gateway running\"}");
            return;
        }
        byte[] bytes = Files.readAllBytes(indexPath);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"ok\":false,\"error\":\"Method not allowed\"}");
            return;
        }
        sendJson(exchange, 200, "{\"ok\":true,\"status\":\"ok\"}");
    }

    private void handleReadings(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"ok\":false,\"error\":\"Use POST /api/readings\"}");
            return;
        }

        String body = readBody(exchange.getRequestBody());
        if (body.trim().isEmpty()) {
            sendJson(exchange, 400, "{\"ok\":false,\"error\":\"Request body is empty\"}");
            return;
        }

        Reading reading;
        try {
            reading = parseAndValidateReading(body);
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, "{\"ok\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
            return;
        } catch (Exception e) {
            sendJson(exchange, 400, "{\"ok\":false,\"error\":\"Malformed JSON request\"}");
            return;
        }

        try {
            Reading saved = callWithRetry(svc -> svc.submitReading(reading));
            String response = String.format(
                    "{\"ok\":true,\"id\":%d,\"status\":\"saved\",\"deviceId\":\"%s\"}",
                    saved.getId(), escapeJson(saved.getDeviceId())
            );
            sendJson(exchange, 201, response);
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, "{\"ok\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
        } catch (Exception e) {
            System.err.println("[Gateway] RMI delivery failed: " + e.getMessage());
            sendJson(exchange, 502, "{\"ok\":false,\"error\":\"RMI service unavailable\"}");
        }
    }

    private void handleDashboard(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"ok\":false,\"error\":\"Use GET /api/dashboard\"}");
            return;
        }

        try {
            String json = callWithRetry(svc -> {
                long total = svc.getTotalCount();
                long abnormal = svc.getAbnormalCount();
                double movingAvg = svc.getMovingAverageTemp();
                int qSize = svc.getQueueSize();
                int qCap = svc.getQueueCapacity();
                Reading topCritical = svc.getTopCriticalAlert();
                int criticalCount = svc.getCriticalAlertCount();
                int unackedCount = svc.getUnacknowledgedAlertCount();
                int activeDevices = svc.getActiveDeviceCount();
                List<Reading> recent25 = svc.getRecentReadings(25);
                List<Reading> recent60 = svc.getRecentReadings(60);

                List<Reading> chronological = new ArrayList<>(recent60);
                Collections.reverse(chronological);

                Reading latest = recent25.isEmpty() ? null : recent25.get(0);
                Reading latestDevice = (latest != null && latest.getDeviceId() != null)
                        ? svc.getLatestByDevice(latest.getDeviceId())
                        : null;

                StringBuilder sb = new StringBuilder(4096);
                sb.append("{");
                sb.append("\"ok\":true,");
                sb.append("\"rmiHost\":\"").append(escapeJson(config.getRmiHost())).append("\",");
                sb.append("\"rmiPort\":").append(config.getRmiPort()).append(",");
                sb.append("\"total\":").append(total).append(",");
                sb.append("\"abnormal\":").append(abnormal).append(",");
                sb.append("\"movingAvgTemp\":").append(Double.isNaN(movingAvg) ? "null" : String.format(Locale.US, "%.3f", movingAvg)).append(",");
                sb.append("\"queueSize\":").append(qSize).append(",");
                sb.append("\"queueCapacity\":").append(qCap).append(",");
                sb.append("\"criticalCount\":").append(criticalCount).append(",");
                sb.append("\"unackedCount\":").append(unackedCount).append(",");
                sb.append("\"activeDevices\":").append(activeDevices).append(",");
                sb.append("\"topCritical\":").append(readingToJson(topCritical)).append(",");
                sb.append("\"latestDevice\":").append(readingToJson(latestDevice)).append(",");
                sb.append("\"recent\":");
                appendReadingArray(sb, recent25);
                sb.append(",\"chronological\":");
                appendReadingArray(sb, chronological);
                sb.append("}");
                return sb.toString();
            });
            sendJson(exchange, 200, json);
        } catch (Exception e) {
            System.err.println("[Gateway] Dashboard RMI query failed: " + e.getMessage());
            sendJson(exchange, 502, "{\"ok\":false,\"error\":\"RMI service unavailable\"}");
        }
    }

    private void handleAckAlert(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"ok\":false,\"error\":\"Use POST /api/alerts/ack\"}");
            return;
        }
        try {
            Reading popped = callWithRetry(MonitorService::acknowledgeLatestAlert);
            String json = "{\"ok\":true,\"popped\":" + readingToJson(popped) + "}";
            sendJson(exchange, 200, json);
        } catch (Exception e) {
            System.err.println("[Gateway] Ack RMI call failed: " + e.getMessage());
            sendJson(exchange, 502, "{\"ok\":false,\"error\":\"RMI service unavailable\"}");
        }
    }

    @FunctionalInterface
    private interface RmiCall<T> {
        T execute(MonitorService service) throws Exception;
    }

    private <T> T callWithRetry(RmiCall<T> call) throws Exception {
        MonitorService service = getMonitorService();
        try {
            return call.execute(service);
        } catch (RemoteException e) {
            Throwable cause = e.getCause();
            while (cause != null) {
                if (cause instanceof IllegalArgumentException) {
                    throw (IllegalArgumentException) cause;
                }
                cause = cause.getCause();
            }
            System.out.println("[Gateway] RMI connection broken, clearing cache and attempting auto-reconnect...");
            synchronized (this) {
                monitorService = null;
            }
            MonitorService freshService = getMonitorService();
            return call.execute(freshService);
        }
    }

    private synchronized MonitorService getMonitorService() throws Exception {
        if (monitorService == null) {
            String rmiUrl = String.format("//%s:%d/%s",
                    config.getRmiHost(), config.getRmiPort(), config.getRmiServiceName());
            try {
                monitorService = (MonitorService) Naming.lookup(rmiUrl);
                System.out.println("[Gateway] Successfully connected to RMI service: " + rmiUrl);
            } catch (NotBoundException | RemoteException e) {
                Registry registry = LocateRegistry.getRegistry(config.getRmiHost(), config.getRmiPort());
                monitorService = (MonitorService) registry.lookup(config.getRmiServiceName());
                System.out.println("[Gateway] Connected to RMI registry: " + config.getRmiHost() + ":" + config.getRmiPort());
            }
        }
        return monitorService;
    }

    private static void appendReadingArray(StringBuilder sb, List<Reading> list) {
        sb.append("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(readingToJson(list.get(i)));
        }
        sb.append("]");
    }

    private static String readingToJson(Reading r) {
        if (r == null) {
            return "null";
        }
        String ts = (r.getRecordedAt() != null) ? r.getRecordedAt().toString() : "";
        return String.format(Locale.US,
                "{\"id\":%d,\"deviceId\":\"%s\",\"temperatureC\":%.2f,\"soundRms\":%.4f,\"status\":\"%s\",\"confidence\":%.3f,\"recordedAt\":\"%s\"}",
                r.getId(),
                escapeJson(r.getDeviceId()),
                r.getTemperatureC(),
                r.getSoundRms(),
                escapeJson(r.getStatus()),
                r.getConfidence(),
                escapeJson(ts)
        );
    }

    static Reading parseAndValidateReading(String json) {
        String trimmed = json.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new IllegalArgumentException("Body must be a JSON object");
        }

        Map<String, String> fields = new HashMap<>();
        Matcher matcher = JSON_ENTRY.matcher(trimmed);
        while (matcher.find()) {
            String key = matcher.group(1);
            String value = (matcher.group(2) != null) ? matcher.group(2) : matcher.group(3);
            fields.put(key, value);
        }

        String deviceId = requireNonEmpty(fields, "deviceId");
        double temperatureC = parseDouble(fields, "temperatureC");
        if (temperatureC < -40.0 || temperatureC > 200.0) {
            throw new IllegalArgumentException(String.format("Invalid temperatureC: %.2f (must be between -40.0 and 200.0 C)", temperatureC));
        }

        double soundRms = parseDouble(fields, "soundRms");
        if (soundRms < 0.0) {
            throw new IllegalArgumentException("Invalid soundRms: cannot be negative");
        }

        String status = requireNonEmpty(fields, "status").toUpperCase();
        if (!"NORMAL".equals(status) && !"ABNORMAL".equals(status)) {
            throw new IllegalArgumentException("Invalid status: must be NORMAL or ABNORMAL");
        }

        double confidence = 1.0;
        if (fields.containsKey("confidence")) {
            confidence = parseDouble(fields, "confidence");
            if (confidence < 0.0 || confidence > 1.0) {
                throw new IllegalArgumentException(String.format("Invalid confidence: %.2f (must be between 0.0 and 1.0)", confidence));
            }
        }

        Reading r = new Reading();
        r.setDeviceId(deviceId);
        r.setTemperatureC(temperatureC);
        r.setSoundRms(soundRms);
        r.setStatus(status);
        r.setConfidence(confidence);
        r.setRecordedAt(Instant.now());
        return r;
    }

    private static String requireNonEmpty(Map<String, String> fields, String key) {
        String val = fields.get(key);
        if (val == null || val.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing or empty field: " + key);
        }
        return val.trim();
    }

    private static double parseDouble(Map<String, String> fields, String key) {
        String val = fields.get(key);
        if (val == null) {
            throw new IllegalArgumentException("Missing numeric field: " + key);
        }
        try {
            double d = Double.parseDouble(val);
            if (!Double.isFinite(d)) {
                throw new IllegalArgumentException("Invalid number for field: " + key);
            }
            return d;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number for field: " + key);
        }
    }

    private static String readBody(InputStream in) throws IOException {
        byte[] bytes = in.readAllBytes();
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static boolean handleCorsPreflight(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private static void addCorsHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        addCorsHeaders(exchange);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

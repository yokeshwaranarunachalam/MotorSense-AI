package motorsense;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.rmi.Naming;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTTP-to-RMI Gateway.
 * Listens for JSON POST requests from the ESP32 (or FakeSender) on port 8080,
 * validates the payload, and forwards each Reading to RmiServer via Java RMI.
 * Automatically recovers and reconnects if RmiServer is restarted.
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

        server.createContext("/health", this::handleHealth);
        server.createContext("/api/readings", this::handleReadings);

        server.setExecutor(null);
        server.start();

        System.out.println("[Gateway] HTTP server listening on http://0.0.0.0:" + port);
        System.out.println("[Gateway] Forwarding readings to RMI "
                + config.getRmiHost() + ":" + config.getRmiPort() + "/" + config.getRmiServiceName());
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"ok\":false,\"error\":\"Method not allowed\"}");
            return;
        }
        sendJson(exchange, 200, "{\"ok\":true,\"status\":\"ok\"}");
    }

    private void handleReadings(HttpExchange exchange) throws IOException {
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
            Reading saved = submitWithRetry(reading);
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

    /**
     * Attempts to send to cached MonitorService stub. If RemoteException occurs,
     * clears cached stub, tries one fresh lookup, and retries the submission.
     */
    private Reading submitWithRetry(Reading reading) throws Exception {
        MonitorService service = getMonitorService();
        try {
            return service.submitReading(reading);
        } catch (RemoteException e) {
            // Check if inner exception was an IllegalArgumentException from MonitorServiceImpl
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
            // Retry once with a fresh lookup
            MonitorService freshService = getMonitorService();
            return freshService.submitReading(reading);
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
                // Fallback to direct registry lookup
                Registry registry = LocateRegistry.getRegistry(config.getRmiHost(), config.getRmiPort());
                monitorService = (MonitorService) registry.lookup(config.getRmiServiceName());
                System.out.println("[Gateway] Connected to RMI registry: " + config.getRmiHost() + ":" + config.getRmiPort());
            }
        }
        return monitorService;
    }

    /**
     * Parses a flat JSON object like:
     * {"deviceId":"esp32-1","temperatureC":62.5,"soundRms":0.14,"status":"NORMAL","confidence":0.95}
     */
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

    private static void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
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

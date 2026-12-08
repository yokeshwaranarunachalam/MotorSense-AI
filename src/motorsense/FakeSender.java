package motorsense;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Random;

/**
 * Test utility / simulated client that posts one JSON reading per second
 * to the HTTP Gateway. Roughly 1 in 5 readings is ABNORMAL so you can verify alerts.
 */
public class FakeSender {
    public static void main(String[] args) throws Exception {
        Config config = new Config();
        String envUrl = System.getenv("MOTORSENSE_GATEWAY_URL");
        String url = (envUrl != null && !envUrl.trim().isEmpty())
                ? envUrl.trim()
                : ("http://localhost:" + config.getGatewayPort() + "/api/readings");

        long intervalMs = 1000L;
        String envInterval = System.getenv("MOTORSENSE_INTERVAL_MS");
        if (envInterval != null && !envInterval.trim().isEmpty()) {
            try {
                intervalMs = Math.max(250L, Long.parseLong(envInterval.trim()));
            } catch (NumberFormatException ignored) {
                intervalMs = 1000L;
            }
        }

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();

        Random random = new Random();
        System.out.println("[FakeSender] Posting simulated readings every " + intervalMs + " ms to " + url);
        System.out.println("[FakeSender] Press Ctrl+C to stop.");

        int count = 0;
        while (true) {
            count++;
            boolean abnormal = (count % 5 == 0);

            double temp = abnormal
                    ? 112.0 + random.nextDouble() * 10.0
                    : 68.0 + random.nextDouble() * 11.0;
            double sound = abnormal
                    ? 0.56 + random.nextDouble() * 0.30
                    : 0.06 + random.nextDouble() * 0.14;
            String status = abnormal ? "ABNORMAL" : "NORMAL";
            double confidence = 0.88 + random.nextDouble() * 0.10;

            String json = String.format(
                    Locale.US,
                    "{\"deviceId\":\"esp32-sim-01\",\"temperatureC\":%.2f,\"soundRms\":%.3f,\"status\":\"%s\",\"confidence\":%.2f}",
                    temp, sound, status, confidence
            );

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(3))
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                System.out.println("[FakeSender] #" + count + " " + status
                        + " -> HTTP " + response.statusCode() + " " + response.body());
            } catch (Exception e) {
                System.err.println("[FakeSender] Request failed: " + e.getMessage());
            }

            Thread.sleep(intervalMs);
        }
    }
}

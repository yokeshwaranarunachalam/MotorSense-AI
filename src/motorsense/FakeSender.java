package motorsense;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Random;

/**
 * Test utility that mimics an ESP32 by sending one JSON reading per second
 * to the HTTP Gateway. Roughly 1 in 4 readings is ABNORMAL so you can verify alerts.
 */
public class FakeSender {
    public static void main(String[] args) throws Exception {
        Config config = new Config();
        String url = "http://localhost:" + config.getGatewayPort() + "/api/readings";

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();

        Random random = new Random();
        System.out.println("[FakeSender] Posting fake readings every 1s to " + url);
        System.out.println("[FakeSender] Press Ctrl+C to stop.");

        int count = 0;
        while (true) {
            count++;
            boolean abnormal = (count % 4 == 0);

            double temp = abnormal
                    ? 85.0 + random.nextDouble() * 15.0
                    : 48.0 + random.nextDouble() * 14.0;
            double sound = abnormal
                    ? 0.55 + random.nextDouble() * 0.35
                    : 0.05 + random.nextDouble() * 0.15;
            String status = abnormal ? "ABNORMAL" : "NORMAL";
            double confidence = 0.85 + random.nextDouble() * 0.14;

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

            Thread.sleep(1000);
        }
    }
}

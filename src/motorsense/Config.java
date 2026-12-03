package motorsense;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Loads application settings from config.properties (or defaults if missing).
 * Keeping configuration in one place avoids hardcoding URLs, ports, or credentials.
 */
public class Config {
    private final Properties props = new Properties();

    public Config() {
        this("config.properties");
    }

    public Config(String filePath) {
        try (InputStream in = new FileInputStream(filePath)) {
            props.load(in);
        } catch (IOException e) {
            System.out.println("[Config] Could not read " + filePath + ", using default settings.");
        }
    }

    public String getDbUrl() {
        return get("db.url", "jdbc:mysql://localhost:3306/motorsense?allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=UTC");
    }

    public String getDbUser() {
        return get("db.user", "root");
    }

    public String getDbPassword() {
        // Allow overriding password with an environment variable if desired
        String envPass = System.getenv("MOTORSENSE_DB_PASSWORD");
        if (envPass != null && !envPass.isEmpty()) {
            return envPass;
        }
        return get("db.password", "");
    }

    public String getRmiHost() {
        return get("rmi.host", "localhost");
    }

    public int getRmiPort() {
        return getInt("rmi.port", 1099);
    }

    public String getRmiServiceName() {
        return get("rmi.serviceName", "MotorSenseService");
    }

    public int getGatewayPort() {
        return getInt("gateway.port", 8080);
    }

    private String get(String key, String defaultValue) {
        String val = props.getProperty(key);
        return (val == null || val.trim().isEmpty()) ? defaultValue : val.trim();
    }

    private int getInt(String key, int defaultValue) {
        String val = props.getProperty(key);
        if (val == null || val.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}

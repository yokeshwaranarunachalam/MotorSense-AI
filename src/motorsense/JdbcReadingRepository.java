package motorsense;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * MySQL implementation of ReadingRepository using plain JDBC.
 * Always uses PreparedStatement to prevent SQL injection.
 */
public class JdbcReadingRepository implements ReadingRepository {
    private final String url;
    private final String user;
    private final String password;

    public JdbcReadingRepository(Config config) throws SQLException {
        this.url = config.getDbUrl();
        this.user = config.getDbUser();
        this.password = config.getDbPassword();

        // Test connection once at startup so configuration errors fail fast
        try (Connection conn = getConnection()) {
            System.out.println("[JdbcReadingRepository] Connected to MySQL: " + url);
        }
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    @Override
    public Reading save(Reading reading) throws SQLException {
        String sql = "INSERT INTO readings (device_id, temperature_c, sound_rms, status, confidence, recorded_at) "
                   + "VALUES (?, ?, ?, ?, ?, ?)";

        Instant now = (reading.getRecordedAt() != null) ? reading.getRecordedAt() : Instant.now();
        reading.setRecordedAt(now);

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, reading.getDeviceId());
            ps.setDouble(2, reading.getTemperatureC());
            ps.setDouble(3, reading.getSoundRms());
            ps.setString(4, reading.getStatus());
            ps.setDouble(5, reading.getConfidence());
            ps.setTimestamp(6, Timestamp.from(now));

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    reading.setId(keys.getLong(1));
                }
            }
        }
        return reading;
    }

    @Override
    public List<Reading> findRecent(int limit) throws SQLException {
        String sql = "SELECT id, device_id, temperature_c, sound_rms, status, confidence, recorded_at "
                   + "FROM readings ORDER BY recorded_at DESC, id DESC LIMIT ?";

        List<Reading> results = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, Math.max(1, limit));

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Reading r = new Reading();
                    r.setId(rs.getLong("id"));
                    r.setDeviceId(rs.getString("device_id"));
                    r.setTemperatureC(rs.getDouble("temperature_c"));
                    r.setSoundRms(rs.getDouble("sound_rms"));
                    r.setStatus(rs.getString("status"));
                    r.setConfidence(rs.getDouble("confidence"));
                    Timestamp ts = rs.getTimestamp("recorded_at");
                    r.setRecordedAt(ts != null ? ts.toInstant() : Instant.now());
                    results.add(r);
                }
            }
        }
        return results;
    }

    @Override
    public long countAll() throws SQLException {
        String sql = "SELECT COUNT(*) FROM readings";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    @Override
    public long countAbnormal() throws SQLException {
        String sql = "SELECT COUNT(*) FROM readings WHERE status = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, "ABNORMAL");
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }
}

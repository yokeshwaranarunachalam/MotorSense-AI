package motorsense;

import java.io.Serializable;
import java.time.Instant;

/**
 * Represents one sensor reading sent by an ESP32 motor monitor.
 * Implements Serializable so Java RMI can send Reading objects over the network.
 */
public class Reading implements Serializable {
    private static final long serialVersionUID = 1L;

    private long id;
    private String deviceId;
    private double temperatureC;
    private double soundRms;
    private String status;      // "NORMAL" or "ABNORMAL"
    private double confidence;  // 0.0 to 1.0
    private Instant recordedAt;

    public Reading() {
    }

    public Reading(long id, String deviceId, double temperatureC, double soundRms,
                   String status, double confidence, Instant recordedAt) {
        this.id = id;
        this.deviceId = deviceId;
        this.temperatureC = temperatureC;
        this.soundRms = soundRms;
        this.status = status;
        this.confidence = confidence;
        this.recordedAt = recordedAt;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public double getTemperatureC() {
        return temperatureC;
    }

    public void setTemperatureC(double temperatureC) {
        this.temperatureC = temperatureC;
    }

    public double getSoundRms() {
        return soundRms;
    }

    public void setSoundRms(double soundRms) {
        this.soundRms = soundRms;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public double getConfidence() {
        return confidence;
    }

    public void setConfidence(double confidence) {
        this.confidence = confidence;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(Instant recordedAt) {
        this.recordedAt = recordedAt;
    }

    @Override
    public String toString() {
        return String.format("Reading{id=%d, device='%s', temp=%.2fC, sound=%.3f, status='%s', conf=%.2f, at=%s}",
                id, deviceId, temperatureC, soundRms, status, confidence, recordedAt);
    }
}

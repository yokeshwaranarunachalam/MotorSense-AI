package motorsense;

import motorsense.ds.AlertMaxHeap;
import motorsense.ds.AlertStack;
import motorsense.ds.CircularReadingQueue;
import motorsense.ds.DeviceHashTable;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.sql.SQLException;
import java.util.List;

/**
 * Implementation of the MonitorService RMI interface.
 * Combines persistent repository storage with four custom in-memory data structures:
 *   - CircularReadingQueue (capacity 60) for O(1) moving-average telemetry
 *   - AlertMaxHeap for O(log n) highest-severity critical alert lookup
 *   - AlertStack for O(1) LIFO operator alert acknowledgment
 *   - DeviceHashTable for O(1) average per-device latest status lookup
 */
public class MonitorServiceImpl extends UnicastRemoteObject implements MonitorService {
    private static final long serialVersionUID = 1L;
    private static final int QUEUE_CAPACITY = 60;

    private final transient ReadingRepository repository;
    private final transient CircularReadingQueue circularQueue;
    private final transient AlertMaxHeap alertMaxHeap;
    private final transient AlertStack alertStack;
    private final transient DeviceHashTable deviceHashTable;

    public MonitorServiceImpl(ReadingRepository repository) throws RemoteException {
        super();
        this.repository = repository;
        this.circularQueue = new CircularReadingQueue(QUEUE_CAPACITY);
        this.alertMaxHeap = new AlertMaxHeap();
        this.alertStack = new AlertStack();
        this.deviceHashTable = new DeviceHashTable();

        warmStartFromRepository();
    }

    /**
     * Loads up to the latest 60 readings from the repository in chronological order
     * so restarting RmiServer immediately populates all in-memory data structures.
     */
    private void warmStartFromRepository() {
        try {
            List<Reading> recent = repository.findRecent(QUEUE_CAPACITY);
            if (recent == null || recent.isEmpty()) {
                return;
            }
            // repository.findRecent returns newest-first; iterate backwards for chronological order
            for (int i = recent.size() - 1; i >= 0; i--) {
                recordInDataStructures(recent.get(i));
            }
            System.out.println("[MonitorServiceImpl] Warm-started data structures with "
                    + recent.size() + " historical readings.");
        } catch (SQLException e) {
            System.out.println("[MonitorServiceImpl] Warm-start skipped (SQL state: " + e.getMessage() + ")");
        } catch (Exception e) {
            System.out.println("[MonitorServiceImpl] Warm-start skipped: " + e.getMessage());
        }
    }

    private void recordInDataStructures(Reading saved) {
        if (saved == null) {
            return;
        }
        circularQueue.enqueue(saved);
        if (saved.getDeviceId() != null && !saved.getDeviceId().trim().isEmpty()) {
            deviceHashTable.put(saved.getDeviceId(), saved);
        }
        if ("ABNORMAL".equalsIgnoreCase(saved.getStatus())) {
            alertMaxHeap.insert(saved);
            alertStack.push(saved);
        }
    }

    /**
     * Validates and saves a sensor reading, then updates all in-memory data structures.
     * Throws IllegalArgumentException on invalid input so clients receive clean single-line error messages.
     */
    @Override
    public Reading submitReading(Reading reading) throws RemoteException {
        if (reading == null) {
            throw new IllegalArgumentException("Reading cannot be null");
        }

        // Validate deviceId
        if (reading.getDeviceId() == null || reading.getDeviceId().trim().isEmpty()) {
            throw new IllegalArgumentException("Invalid deviceId: cannot be null or empty");
        }

        // Validate temperature (-40.0°C to 200.0°C)
        double temp = reading.getTemperatureC();
        if (Double.isNaN(temp) || Double.isInfinite(temp) || temp < -40.0 || temp > 200.0) {
            throw new IllegalArgumentException(String.format("Invalid temperature: %.2f (must be between -40.0 and 200.0 C)", temp));
        }

        // Validate soundRms
        double sound = reading.getSoundRms();
        if (Double.isNaN(sound) || Double.isInfinite(sound) || sound < 0.0) {
            throw new IllegalArgumentException("Invalid soundRms: must be non-negative");
        }

        // Validate and normalize status / prediction
        if (reading.getStatus() == null || reading.getStatus().trim().isEmpty()) {
            throw new IllegalArgumentException("Invalid status: cannot be null or empty");
        }
        String normalizedStatus = reading.getStatus().trim().toUpperCase();
        if (!"NORMAL".equals(normalizedStatus) && !"ABNORMAL".equals(normalizedStatus)) {
            throw new IllegalArgumentException("Invalid status: must be NORMAL or ABNORMAL");
        }
        reading.setStatus(normalizedStatus);

        // Validate confidence (0.0 to 1.0, or allow NaN default to 1.0)
        double conf = reading.getConfidence();
        if (Double.isNaN(conf)) {
            reading.setConfidence(1.0);
        } else if (Double.isInfinite(conf) || conf < 0.0 || conf > 1.0) {
            throw new IllegalArgumentException(String.format("Invalid confidence: %.2f (must be between 0.0 and 1.0)", conf));
        }

        try {
            Reading saved = repository.save(reading);
            recordInDataStructures(saved);
            System.out.println("[RmiServer] Saved: " + saved);
            return saved;
        } catch (Exception e) {
            throw new RemoteException("Failed to save reading: " + e.getMessage(), e);
        }
    }

    @Override
    public List<Reading> getRecentReadings(int limit) throws RemoteException {
        try {
            return repository.findRecent(limit);
        } catch (Exception e) {
            throw new RemoteException("Failed to fetch recent readings: " + e.getMessage(), e);
        }
    }

    @Override
    public long getTotalCount() throws RemoteException {
        try {
            return repository.countAll();
        } catch (Exception e) {
            throw new RemoteException("Failed to count readings: " + e.getMessage(), e);
        }
    }

    @Override
    public long getAbnormalCount() throws RemoteException {
        try {
            return repository.countAbnormal();
        } catch (Exception e) {
            throw new RemoteException("Failed to count abnormal readings: " + e.getMessage(), e);
        }
    }

    @Override
    public double getMovingAverageTemp() throws RemoteException {
        return circularQueue.getMovingAverageTemp();
    }

    @Override
    public int getQueueSize() throws RemoteException {
        return circularQueue.size();
    }

    @Override
    public int getQueueCapacity() throws RemoteException {
        return circularQueue.capacity();
    }

    @Override
    public Reading getTopCriticalAlert() throws RemoteException {
        return alertMaxHeap.peekMax();
    }

    @Override
    public int getCriticalAlertCount() throws RemoteException {
        return alertMaxHeap.size();
    }

    @Override
    public int getUnacknowledgedAlertCount() throws RemoteException {
        return alertStack.size();
    }

    @Override
    public Reading acknowledgeLatestAlert() throws RemoteException {
        return alertStack.pop();
    }

    @Override
    public int getActiveDeviceCount() throws RemoteException {
        return deviceHashTable.size();
    }

    @Override
    public Reading getLatestByDevice(String deviceId) throws RemoteException {
        return deviceHashTable.get(deviceId);
    }
}

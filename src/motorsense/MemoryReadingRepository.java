package motorsense;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory implementation of ReadingRepository used when RmiServer runs with --memory.
 * Great for testing the RMI + Gateway + Dashboard flow without needing MySQL installed.
 */
public class MemoryReadingRepository implements ReadingRepository {
    private final List<Reading> readings = new ArrayList<>();
    private final AtomicLong nextId = new AtomicLong(1);

    @Override
    public synchronized Reading save(Reading reading) {
        reading.setId(nextId.getAndIncrement());
        if (reading.getRecordedAt() == null) {
            reading.setRecordedAt(Instant.now());
        }
        // Insert at index 0 so the list stays newest-first
        readings.add(0, reading);

        // Keep memory bounded to the last 1,000 readings
        if (readings.size() > 1000) {
            readings.remove(readings.size() - 1);
        }
        return reading;
    }

    @Override
    public synchronized List<Reading> findRecent(int limit) {
        int count = Math.min(Math.max(1, limit), readings.size());
        return new ArrayList<>(readings.subList(0, count));
    }

    @Override
    public synchronized long countAll() {
        return readings.size();
    }

    @Override
    public synchronized long countAbnormal() {
        long count = 0;
        for (Reading r : readings) {
            if ("ABNORMAL".equalsIgnoreCase(r.getStatus())) {
                count++;
            }
        }
        return count;
    }
}

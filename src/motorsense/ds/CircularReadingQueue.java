package motorsense.ds;

import motorsense.Reading;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom array-based Ring Buffer (Circular Queue) of fixed capacity for recent sensor readings.
 * Maintains an O(1) incremental temperature sum for instant moving-average calculation.
 * Thread-safe via synchronized access.
 */
public class CircularReadingQueue {
    public static final int DEFAULT_CAPACITY = 60;

    private final Reading[] buffer;
    private final int capacity;
    private int head;
    private int tail;
    private int count;
    private double runningTempSum;

    /**
     * Creates a circular queue with the default capacity of 60 readings.
     */
    public CircularReadingQueue() {
        this(DEFAULT_CAPACITY);
    }

    /**
     * Creates a circular queue with a specific fixed capacity.
     */
    public CircularReadingQueue(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Capacity must be positive");
        }
        this.capacity = capacity;
        this.buffer = new Reading[capacity];
        this.head = 0;
        this.tail = 0;
        this.count = 0;
        this.runningTempSum = 0.0;
    }

    /**
     * Inserts a reading at the tail in O(1) time.
     * When full, overwrites the oldest reading at head and adjusts runningTempSum.
     */
    public synchronized void enqueue(Reading r) {
        if (r == null) {
            throw new IllegalArgumentException("Reading cannot be null");
        }

        if (count == capacity) {
            Reading evicted = buffer[head];
            runningTempSum -= evicted.getTemperatureC();
            head = (head + 1) % capacity;
        } else {
            count++;
        }

        buffer[tail] = r;
        tail = (tail + 1) % capacity;
        runningTempSum += r.getTemperatureC();
    }

    /**
     * Returns all stored readings in chronological order (oldest at head to newest at tail - 1) in O(n) time.
     */
    public synchronized List<Reading> getAllInOrder() {
        List<Reading> ordered = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int idx = (head + i) % capacity;
            ordered.add(buffer[idx]);
        }
        return ordered;
    }

    /**
     * Returns the most recently enqueued reading in O(1) time, or null if empty.
     */
    public synchronized Reading peekLatest() {
        if (count == 0) {
            return null;
        }
        int latestIdx = (tail - 1 + capacity) % capacity;
        return buffer[latestIdx];
    }

    /**
     * Returns the moving average engine temperature across buffered readings in O(1) time.
     */
    public synchronized double getMovingAverageTemp() {
        return count == 0 ? Double.NaN : (runningTempSum / count);
    }

    /**
     * Returns the current number of buffered readings in O(1) time.
     */
    public synchronized int size() {
        return count;
    }

    /**
     * Returns the fixed capacity of the ring buffer in O(1) time.
     */
    public int capacity() {
        return capacity;
    }
}

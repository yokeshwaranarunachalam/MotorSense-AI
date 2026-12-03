package motorsense.ds;

import motorsense.Reading;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom Separate-Chaining Hash Table mapping deviceId -> latest Reading.
 * Uses an array of linked Entry buckets (default 16) with automatic load-factor resizing.
 */
public class DeviceHashTable {
    private static final int DEFAULT_BUCKET_COUNT = 16;

    private static class Entry {
        final String key;
        Reading value;
        Entry next;

        Entry(String key, Reading value, Entry next) {
            this.key = key;
            this.value = value;
            this.next = next;
        }
    }

    private Entry[] buckets;
    private int size;

    public DeviceHashTable() {
        this(DEFAULT_BUCKET_COUNT);
    }

    public DeviceHashTable(int initialBuckets) {
        if (initialBuckets <= 0) {
            throw new IllegalArgumentException("Bucket count must be positive");
        }
        this.buckets = new Entry[initialBuckets];
        this.size = 0;
    }

    /**
     * Inserts or updates the latest Reading for a deviceId in O(1) average time.
     */
    public synchronized void put(String deviceId, Reading r) {
        if (deviceId == null || deviceId.trim().isEmpty()) {
            throw new IllegalArgumentException("deviceId cannot be null or empty");
        }
        if (r == null) {
            throw new IllegalArgumentException("Reading cannot be null");
        }

        int idx = bucketIndex(deviceId, buckets.length);
        Entry current = buckets[idx];
        while (current != null) {
            if (current.key.equals(deviceId)) {
                current.value = r;
                return;
            }
            current = current.next;
        }

        buckets[idx] = new Entry(deviceId, r, buckets[idx]);
        size++;

        // Resize when load factor reaches 0.75 to preserve O(1) average lookups
        if (size * 4 >= buckets.length * 3) {
            rehash();
        }
    }

    /**
     * Returns the latest Reading for the given deviceId in O(1) average time, or null if absent.
     */
    public synchronized Reading get(String deviceId) {
        if (deviceId == null) {
            return null;
        }
        int idx = bucketIndex(deviceId, buckets.length);
        Entry current = buckets[idx];
        while (current != null) {
            if (current.key.equals(deviceId)) {
                return current.value;
            }
            current = current.next;
        }
        return null;
    }

    /**
     * Returns all tracked device IDs in O(n + B) time.
     */
    public synchronized List<String> getAllDeviceIds() {
        List<String> ids = new ArrayList<>(size);
        for (Entry head : buckets) {
            Entry current = head;
            while (current != null) {
                ids.add(current.key);
                current = current.next;
            }
        }
        return ids;
    }

    /**
     * Returns the number of distinct active devices tracked in O(1) time.
     */
    public synchronized int size() {
        return size;
    }

    private int bucketIndex(String key, int bucketCount) {
        return (key.hashCode() & 0x7fffffff) % bucketCount;
    }

    private void rehash() {
        Entry[] newBuckets = new Entry[buckets.length * 2];
        for (Entry head : buckets) {
            Entry current = head;
            while (current != null) {
                Entry next = current.next;
                int newIdx = bucketIndex(current.key, newBuckets.length);
                current.next = newBuckets[newIdx];
                newBuckets[newIdx] = current;
                current = next;
            }
        }
        buckets = newBuckets;
    }
}

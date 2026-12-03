package motorsense.ds;

import motorsense.Reading;

/**
 * Custom array-based Binary Max-Heap (Priority Queue) for critical ABNORMAL readings.
 * Prioritizes by highest temperatureC, then highest confidence, then highest reading ID.
 * Implemented from scratch using a manually resized Reading[] array and siftUp/siftDown helpers.
 */
public class AlertMaxHeap {
    private static final int INITIAL_CAPACITY = 16;

    private Reading[] heap;
    private int size;

    public AlertMaxHeap() {
        this.heap = new Reading[INITIAL_CAPACITY];
        this.size = 0;
    }

    /**
     * Inserts an abnormal reading and restores the max-heap property in O(log n) time.
     */
    public synchronized void insert(Reading r) {
        if (r == null) {
            throw new IllegalArgumentException("Reading cannot be null");
        }
        ensureCapacity();
        heap[size] = r;
        siftUp(size);
        size++;
    }

    /**
     * Returns the highest-severity alert at root index 0 without removing it in O(1) time.
     */
    public synchronized Reading peekMax() {
        return size == 0 ? null : heap[0];
    }

    /**
     * Removes and returns the highest-severity alert, restoring the max-heap property in O(log n) time.
     */
    public synchronized Reading extractMax() {
        if (size == 0) {
            return null;
        }
        Reading max = heap[0];
        size--;
        heap[0] = heap[size];
        heap[size] = null;
        if (size > 0) {
            siftDown(0);
        }
        return max;
    }

    /**
     * Returns the number of alerts currently stored in the heap in O(1) time.
     */
    public synchronized int size() {
        return size;
    }

    /**
     * Returns true if the heap contains no alerts in O(1) time.
     */
    public synchronized boolean isEmpty() {
        return size == 0;
    }

    private void ensureCapacity() {
        if (size < heap.length) {
            return;
        }
        Reading[] expanded = new Reading[heap.length * 2];
        System.arraycopy(heap, 0, expanded, 0, size);
        heap = expanded;
    }

    private void siftUp(int index) {
        int current = index;
        while (current > 0) {
            int parent = (current - 1) / 2;
            if (comparePriority(heap[current], heap[parent]) > 0) {
                swap(current, parent);
                current = parent;
            } else {
                break;
            }
        }
    }

    private void siftDown(int index) {
        int current = index;
        while (true) {
            int left = 2 * current + 1;
            if (left >= size) {
                break;
            }
            int right = left + 1;
            int best = left;
            if (right < size && comparePriority(heap[right], heap[left]) > 0) {
                best = right;
            }
            if (comparePriority(heap[best], heap[current]) > 0) {
                swap(current, best);
                current = best;
            } else {
                break;
            }
        }
    }

    private void swap(int i, int j) {
        Reading tmp = heap[i];
        heap[i] = heap[j];
        heap[j] = tmp;
    }

    /**
     * Returns > 0 if 'a' has strictly higher priority than 'b'.
     * Order: highest temperatureC -> highest confidence -> highest ID.
     */
    private static int comparePriority(Reading a, Reading b) {
        int tempCmp = Double.compare(a.getTemperatureC(), b.getTemperatureC());
        if (tempCmp != 0) {
            return tempCmp;
        }
        int confCmp = Double.compare(a.getConfidence(), b.getConfidence());
        if (confCmp != 0) {
            return confCmp;
        }
        return Long.compare(a.getId(), b.getId());
    }
}

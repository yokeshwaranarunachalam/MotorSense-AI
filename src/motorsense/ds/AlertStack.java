package motorsense.ds;

import motorsense.Reading;

/**
 * Custom singly-linked-list LIFO Stack for recent ABNORMAL alerts.
 * Supports O(1) push, pop, and peek for most-recent-first operator alert triage.
 */
public class AlertStack {

    private static class Node {
        final Reading data;
        Node next;

        Node(Reading data, Node next) {
            this.data = data;
            this.next = next;
        }
    }

    private Node top;
    private int size;

    public AlertStack() {
        this.top = null;
        this.size = 0;
    }

    /**
     * Pushes a new abnormal reading onto the top of the stack in O(1) time.
     */
    public synchronized void push(Reading r) {
        if (r == null) {
            throw new IllegalArgumentException("Reading cannot be null");
        }
        top = new Node(r, top);
        size++;
    }

    /**
     * Removes and returns the most recent alert at the top of the stack in O(1) time.
     * Returns null if the stack is empty.
     */
    public synchronized Reading pop() {
        if (top == null) {
            return null;
        }
        Reading data = top.data;
        top = top.next;
        size--;
        return data;
    }

    /**
     * Returns the most recent alert without removing it in O(1) time, or null if empty.
     */
    public synchronized Reading peek() {
        return top == null ? null : top.data;
    }

    /**
     * Returns the number of unacknowledged alerts in the stack in O(1) time.
     */
    public synchronized int size() {
        return size;
    }

    /**
     * Returns true if the stack has no pending alerts in O(1) time.
     */
    public synchronized boolean isEmpty() {
        return size == 0;
    }
}

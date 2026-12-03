package motorsense;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Remote interface for Java RMI.
 * Both the HTTP Gateway and the Swing Dashboard talk to RmiServer through this contract.
 * Every method must declare RemoteException because network calls can fail.
 */
public interface MonitorService extends Remote {

    /**
     * Stores a new sensor reading and returns the saved Reading (with its generated ID).
     */
    Reading submitReading(Reading reading) throws RemoteException;

    /**
     * Returns the most recent readings, ordered newest-first.
     */
    List<Reading> getRecentReadings(int limit) throws RemoteException;

    /**
     * Returns the total number of stored readings.
     */
    long getTotalCount() throws RemoteException;

    /**
     * Returns the number of readings classified as ABNORMAL.
     */
    long getAbnormalCount() throws RemoteException;

    // ---- Real-Time In-Memory Data Structure Analytics ----

    /**
     * Returns the moving average temperature from the CircularReadingQueue, or NaN if empty.
     */
    double getMovingAverageTemp() throws RemoteException;

    /**
     * Returns the current number of readings buffered in the CircularReadingQueue.
     */
    int getQueueSize() throws RemoteException;

    /**
     * Returns the fixed capacity of the CircularReadingQueue (default 60).
     */
    int getQueueCapacity() throws RemoteException;

    /**
     * Returns the highest-severity ABNORMAL reading from AlertMaxHeap without removing it.
     */
    Reading getTopCriticalAlert() throws RemoteException;

    /**
     * Returns the total number of critical alerts tracked in AlertMaxHeap.
     */
    int getCriticalAlertCount() throws RemoteException;

    /**
     * Returns the number of unacknowledged ABNORMAL alerts currently on AlertStack.
     */
    int getUnacknowledgedAlertCount() throws RemoteException;

    /**
     * Pops and returns the most recent unacknowledged ABNORMAL alert from AlertStack (LIFO).
     */
    Reading acknowledgeLatestAlert() throws RemoteException;

    /**
     * Returns the number of distinct active devices tracked in DeviceHashTable.
     */
    int getActiveDeviceCount() throws RemoteException;

    /**
     * Returns the latest Reading recorded for the specified deviceId from DeviceHashTable.
     */
    Reading getLatestByDevice(String deviceId) throws RemoteException;
}

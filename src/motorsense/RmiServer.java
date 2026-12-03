package motorsense;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/**
 * Starts the Java RMI Registry and publishes the MonitorService.
 *
 * Usage:
 *   java ... motorsense.RmiServer           (uses MySQL via JDBC)
 *   java ... motorsense.RmiServer --memory  (uses in-memory list, no MySQL needed)
 */
public class RmiServer {
    public static void main(String[] args) {
        boolean useMemory = false;
        for (String arg : args) {
            if ("--memory".equalsIgnoreCase(arg)) {
                useMemory = true;
            }
        }

        Config config = new Config();

        try {
            ReadingRepository repository;
            if (useMemory) {
                System.out.println("[RmiServer] Starting in --memory mode (data will not persist after exit).");
                repository = new MemoryReadingRepository();
            } else {
                System.out.println("[RmiServer] Starting in MySQL JDBC mode...");
                repository = new JdbcReadingRepository(config);
            }

            MonitorService service = new MonitorServiceImpl(repository);

            int port = config.getRmiPort();
            String serviceName = config.getRmiServiceName();

            Registry registry = LocateRegistry.createRegistry(port);
            registry.rebind(serviceName, service);

            System.out.println("[RmiServer] Ready! Bound '" + serviceName + "' on RMI port " + port + ".");
            System.out.println("[RmiServer] Press Ctrl+C to stop.");

            // Keep main thread alive (RMI's internal threads also keep the JVM running)
            Thread.currentThread().join();
        } catch (Exception e) {
            System.err.println("[RmiServer] Fatal error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}

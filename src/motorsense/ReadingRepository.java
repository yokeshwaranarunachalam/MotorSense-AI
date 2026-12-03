package motorsense;

import java.util.List;

/**
 * Storage interface for Readings.
 * Having an interface lets RmiServer swap between MySQL (JdbcReadingRepository)
 * and in-memory storage (MemoryReadingRepository) without changing any business logic.
 */
public interface ReadingRepository {

    Reading save(Reading reading) throws Exception;

    List<Reading> findRecent(int limit) throws Exception;

    long countAll() throws Exception;

    long countAbnormal() throws Exception;
}

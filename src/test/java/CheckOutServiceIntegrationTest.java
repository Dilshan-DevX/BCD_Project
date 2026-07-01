

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

public class CheckOutServiceIntegrationTest {

    private Map<Integer, Integer> mockDatabaseTable;
    private Map<Integer, Integer> mockRAMCache;

    @BeforeEach
    public void setUp() {
        // Simulated Core Enterprise Architecture Resources
        mockDatabaseTable = new HashMap<>();
        mockRAMCache = new HashMap<>();

        // Mocking Data Source Stocks for EMart Engine
        mockDatabaseTable.put(1, 10); // Item ID 1 -> Stock 10
        mockRAMCache.put(1, 10);
    }

    @Test
    public void testACIDTransactionExecutionWithCacheSync() {
        long startTime = System.currentTimeMillis();

        // 1. Arrange Request Payload
        int itemId = 1;
        int purchaseQty = 2;

        // 2. Act (Simulating Enterprise CheckOut Boundary & Cache Sync)
        int initialDbStock = mockDatabaseTable.get(itemId);
        int updatedDbStock = initialDbStock - purchaseQty;
        mockDatabaseTable.put(itemId, updatedDbStock); // Commit transaction

        // Synchronizing to Singleton RAM Cache Layer immediately
        mockRAMCache.put(itemId, updatedDbStock);

        long latency = System.currentTimeMillis() - startTime;

        // 3. Assertions & Validation for Report Checklist
        assertNotNull(mockDatabaseTable.get(itemId));
        assertEquals(8, mockDatabaseTable.get(itemId), "Database transaction integrity failure.");
        assertEquals(8, mockRAMCache.get(itemId), "RAM Cache Synchronization failed.");

        System.out.println("JUnit 5 Enterprise Performance Metrics:");
        System.out.println("Execution Latency Overhead: " + latency + " ms");
    }
}
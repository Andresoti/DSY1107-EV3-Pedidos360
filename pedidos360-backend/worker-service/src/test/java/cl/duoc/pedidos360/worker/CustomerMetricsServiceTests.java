package cl.duoc.pedidos360.worker;

import cl.duoc.pedidos360.common.OrderEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomerMetricsServiceTests {
    private JdbcTemplate jdbc;
    private CustomerMetricsService service;
    private java.sql.Connection schemaConnection;

    @BeforeEach
    void setUp() throws Exception {
        var datasource = new JdbcDataSource();
        datasource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        schemaConnection = datasource.getConnection();
        new ResourceDatabasePopulator(new ClassPathResource("worker-schema.sql"))
                .populate(schemaConnection);
        jdbc = new JdbcTemplate(datasource);
        service = new CustomerMetricsService(jdbc, new DataSourceTransactionManager(datasource));
    }

    @AfterEach
    void closeSchemaConnection() throws Exception {
        schemaConnection.close();
    }

    @Test
    void aggregatesOrdersByCustomerAndIgnoresRedelivery() {
        var first = event("00000000-0000-0000-0000-000000000001", 1L, "Ana", "Book", 2, "2026-11-28T10:00:00Z");
        var second = event("00000000-0000-0000-0000-000000000002", 2L, "Ana", "Pen", 3, "2026-11-28T10:05:00Z");

        service.apply(first);
        var afterSecond = service.apply(second);
        var afterDuplicate = service.apply(first);

        assertEquals(2L, afterSecond.totalOrders());
        assertEquals(5L, afterSecond.totalUnits());
        assertEquals(2L, afterSecond.lastOrderId());
        assertEquals("Pen", afterSecond.lastProduct());
        assertEquals(afterSecond, afterDuplicate);
        assertEquals(1, service.list().size());
        assertEquals(2, jdbc.queryForObject("select count(*) from analytics_event_identity", Integer.class));
    }

    @Test
    void appliesConcurrentOrdersWithoutLosingCustomerTotals() throws Exception {
        service.apply(event("00000000-0000-0000-0000-000000000001", 1L, "Ana", "Seed", 1,
                "2026-11-28T10:00:00Z"));
        int concurrentOrders = 16;
        var ready = new CountDownLatch(concurrentOrders);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(concurrentOrders);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<CustomerMetric>>();
            for (int index = 0; index < concurrentOrders; index++) {
                int order = index + 2;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return service.apply(event(UUID.randomUUID().toString(), order, "Ana", "Item", 1,
                            "2026-11-28T10:01:00Z"));
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (var future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        var metric = service.list().get(0);
        assertEquals(concurrentOrders + 1L, metric.totalOrders());
        assertEquals(concurrentOrders + 1L, metric.totalUnits());
    }

    @Test
    void rejectsReuseOfAnEventIdWithDifferentOrderContents() {
        var original = event("00000000-0000-0000-0000-000000000001", 1L, "Ana", "Book", 2, "2026-11-28T10:00:00Z");
        service.apply(original);
        var altered = event("00000000-0000-0000-0000-000000000001", 1L, "Ana", "Pen", 2, "2026-11-28T10:00:00Z");

        assertThrows(PermanentMessageException.class, () -> service.apply(altered));
        assertEquals(1L, service.list().get(0).totalOrders());
    }

    private static OrderEvent event(String eventId, long orderId, String customer,
            String product, int quantity, String occurredAt) {
        return new OrderEvent(eventId, orderId, customer, product, quantity,
                Instant.parse(occurredAt));
    }
}

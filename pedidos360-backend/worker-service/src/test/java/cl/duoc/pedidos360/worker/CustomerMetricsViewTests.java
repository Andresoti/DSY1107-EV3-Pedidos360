package cl.duoc.pedidos360.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.kafka.listener.ConsumerSeekAware.ConsumerSeekCallback;
import tools.jackson.databind.json.JsonMapper;

class CustomerMetricsViewTests {
    private static final String ANA_V1 = "{\"customer\":\"Ana\",\"totalOrders\":1,\"totalUnits\":2,"
            + "\"lastOrderId\":1,\"lastOrderAt\":\"2026-11-28T10:00:00Z\",\"lastProduct\":\"Book\"}";
    private static final String ANA_V2 = "{\"customer\":\"Ana\",\"totalOrders\":2,\"totalUnits\":5,"
            + "\"lastOrderId\":2,\"lastOrderAt\":\"2026-11-28T10:05:00Z\",\"lastProduct\":\"Pen\"}";
    private static final String BEN_V1 = "{\"customer\":\"Ben\",\"totalOrders\":1,\"totalUnits\":1,"
            + "\"lastOrderId\":3,\"lastOrderAt\":\"2026-11-28T10:06:00Z\",\"lastProduct\":\"Cup\"}";

    private final CustomerMetricsView view = new CustomerMetricsView();
    private final CustomerMetricsViewListener listener =
            new CustomerMetricsViewListener(JsonMapper.builder().build(), view);

    @Test
    void keepsLatestSnapshotPerCustomerSortedByName() {
        view.upsert("Ben", new CustomerMetric("Ben", 1, 1, 3, Instant.parse("2026-11-28T10:06:00Z"), "Cup"));
        view.upsert("Ana", new CustomerMetric("Ana", 1, 2, 1, Instant.parse("2026-11-28T10:00:00Z"), "Book"));
        view.upsert("Ana", new CustomerMetric("Ana", 2, 5, 2, Instant.parse("2026-11-28T10:05:00Z"), "Pen"));

        var list = view.list();
        assertEquals(2, list.size());
        assertEquals("Ana", list.get(0).customer());
        assertEquals(2L, list.get(0).totalOrders());
        assertEquals("Ben", list.get(1).customer());
    }

    @Test
    void listenerAppliesSnapshotsAndOverwritesOlderOnes() {
        listener.consume("Ana", ANA_V1);
        listener.consume("Ana", ANA_V2);

        var ana = view.list().get(0);
        assertEquals(2L, ana.totalOrders());
        assertEquals(5L, ana.totalUnits());
        assertEquals("Pen", ana.lastProduct());
    }

    @Test
    void tombstoneRemovesCustomerFromView() {
        listener.consume("Ana", ANA_V1);
        listener.consume("Ben", BEN_V1);

        listener.consume("Ana", null);

        assertEquals(1, view.list().size());
        assertEquals("Ben", view.list().get(0).customer());
    }

    @Test
    void rejectsSnapshotWhoseKeyDoesNotMatchCustomer() {
        assertThrows(PermanentMessageException.class, () -> listener.consume("Carla", ANA_V1));
        assertTrue(view.list().isEmpty());
    }

    @Test
    void rejectsMissingKeyAndInvalidJson() {
        assertThrows(PermanentMessageException.class, () -> listener.consume(null, ANA_V1));
        assertThrows(PermanentMessageException.class, () -> listener.consume("Ana", "{not json"));
        assertTrue(view.list().isEmpty());
    }

    @Test
    void replaysAssignedPartitionsFromTheBeginningToRebuildTheView() {
        var callback = Mockito.mock(ConsumerSeekCallback.class);
        var p0 = new TopicPartition("pedidos.metricas", 0);
        var p1 = new TopicPartition("pedidos.metricas", 1);

        listener.onPartitionsAssigned(Map.of(p0, 5L, p1, 9L), callback);

        var captor = org.mockito.ArgumentCaptor.forClass(java.util.Collection.class);
        Mockito.verify(callback).seekToBeginning(captor.capture());
        assertTrue(captor.getValue().containsAll(List.of(p0, p1)));
        assertEquals(2, captor.getValue().size());
    }
}

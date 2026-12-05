package cl.duoc.pedidos360.worker;

import cl.duoc.pedidos360.common.OrderEvent;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerMetricsKafkaListenerTests {
    @Test
    void aggregatesOrderAndPublishesSnapshotUsingCustomerKey() throws Exception {
        String input = "{\"eventId\":\"00000000-0000-0000-0000-000000000001\"}";
        String output = "{\"customer\":\"Ana\",\"totalOrders\":1}";
        var event = new OrderEvent("00000000-0000-0000-0000-000000000001", 7L,
                "Ana", "Book", 2, Instant.parse("2026-11-28T10:00:00Z"));
        var metric = new CustomerMetric("Ana", 1L, 2L, 7L,
                Instant.parse("2026-11-28T10:00:00Z"), "Book");
        ObjectMapper mapper = mock();
        CustomerMetricsService metrics = mock();
        KafkaTemplate<String, String> kafka = mock();
        when(mapper.readValue(input, OrderEvent.class)).thenReturn(event);
        when(metrics.apply(event)).thenReturn(metric);
        when(mapper.writeValueAsString(metric)).thenReturn(output);
        when(kafka.send("pedidos.metricas", "Ana", output))
                .thenReturn(CompletableFuture.completedFuture(null));

        new CustomerMetricsKafkaListener(mapper, metrics, kafka, "pedidos.metricas")
                .consume(input);

        verify(metrics).apply(event);
        verify(kafka).send("pedidos.metricas", "Ana", output);
    }

    @Test
    void keepsInputUnacknowledgedWhenMetricsPublicationFails() throws Exception {
        String input = "{\"eventId\":\"00000000-0000-0000-0000-000000000001\"}";
        String output = "{\"customer\":\"Ana\",\"totalOrders\":1}";
        var event = new OrderEvent("00000000-0000-0000-0000-000000000001", 7L,
                "Ana", "Book", 2, Instant.parse("2026-11-28T10:00:00Z"));
        var metric = new CustomerMetric("Ana", 1L, 2L, 7L,
                Instant.parse("2026-11-28T10:00:00Z"), "Book");
        ObjectMapper mapper = mock();
        CustomerMetricsService metrics = mock();
        KafkaTemplate<String, String> kafka = mock();
        when(mapper.readValue(input, OrderEvent.class)).thenReturn(event);
        when(metrics.apply(event)).thenReturn(metric);
        when(mapper.writeValueAsString(metric)).thenReturn(output);
        var failed = new CompletableFuture<SendResult<String, String>>();
        failed.completeExceptionally(new TimeoutException("broker unavailable"));
        when(kafka.send("pedidos.metricas", "Ana", output)).thenReturn(failed);

        assertThrows(IllegalStateException.class,
                () -> new CustomerMetricsKafkaListener(mapper, metrics, kafka, "pedidos.metricas")
                        .consume(input));
    }
}

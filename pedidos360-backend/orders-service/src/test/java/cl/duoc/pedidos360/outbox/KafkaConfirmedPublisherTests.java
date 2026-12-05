package cl.duoc.pedidos360.outbox;

import cl.duoc.pedidos360.common.OrderEvent;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaConfirmedPublisherTests {
    @Test
    void publishesByCustomerKeyAndWaitsForBrokerConfirmation() throws Exception {
        String payload = "{\"eventId\":\"event-1\",\"orderId\":7,\"customer\":\"Ana\",\"product\":\"Book\",\"quantity\":2,\"occurredAt\":\"2026-11-28T10:00:00Z\"}";
        var event = new OrderEvent("event-1", 7L, "Ana", "Book", 2,
                Instant.parse("2026-11-28T10:00:00Z"));
        KafkaTemplate<String, String> kafka = mock();
        var mapper = mock(ObjectMapper.class);
        var confirmation = new CompletableFuture<SendResult<String, String>>();
        when(mapper.readValue(payload, OrderEvent.class)).thenReturn(event);
        when(kafka.send("pedidos.eventos", "Ana", payload)).thenReturn(confirmation);

        var publisher = new KafkaConfirmedPublisher(kafka, mapper, "pedidos.eventos");
        var executor = Executors.newSingleThreadExecutor();
        try {
            var publishing = executor.submit(() -> publisher.publish(payload));
            assertThrows(TimeoutException.class,
                    () -> publishing.get(100, TimeUnit.MILLISECONDS));
            confirmation.complete(null);
            publishing.get(2, TimeUnit.SECONDS);
            verify(kafka).send("pedidos.eventos", "Ana", payload);
        } finally {
            executor.shutdownNow();
        }
    }
}

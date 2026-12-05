package cl.duoc.pedidos360.outbox;

import cl.duoc.pedidos360.common.OrderEvent;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class KafkaConfirmedPublisher {
    private static final long CONFIRM_TIMEOUT_SECONDS = 30;

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final String topic;

    public KafkaConfirmedPublisher(
            KafkaTemplate<String, String> kafka,
            ObjectMapper mapper,
            @Value("${app.kafka.orders-topic:pedidos.eventos}") String topic) {
        this.kafka = kafka;
        this.mapper = mapper;
        this.topic = topic;
    }

    public void publish(String payload) {
        final OrderEvent event;
        try {
            event = mapper.readValue(payload, OrderEvent.class);
        } catch (Exception invalidPayload) {
            throw new IllegalStateException("Cannot decode the staged Kafka order event", invalidPayload);
        }
        if (event.customer() == null || event.customer().isBlank()) {
            throw new IllegalStateException("Kafka order event requires a customer key");
        }

        try {
            kafka.send(topic, event.customer(), payload)
                    .get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Kafka confirmation", interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Kafka did not confirm the staged order event", failure);
        }
    }
}

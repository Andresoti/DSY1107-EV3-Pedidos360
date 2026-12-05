package cl.duoc.pedidos360.worker;

import cl.duoc.pedidos360.common.OrderEvent;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class CustomerMetricsKafkaListener {
    private static final long CONFIRM_TIMEOUT_SECONDS = 30;

    private final ObjectMapper mapper;
    private final CustomerMetricsService metrics;
    private final KafkaTemplate<String, String> kafka;
    private final String metricsTopic;

    public CustomerMetricsKafkaListener(
            ObjectMapper mapper,
            CustomerMetricsService metrics,
            KafkaTemplate<String, String> kafka,
            @Value("${app.kafka.metrics-topic:pedidos.metricas}") String metricsTopic) {
        this.mapper = mapper;
        this.metrics = metrics;
        this.kafka = kafka;
        this.metricsTopic = metricsTopic;
    }

    @KafkaListener(
            topics = "${app.kafka.orders-topic:pedidos.eventos}",
            groupId = "${app.kafka.metrics-group:pedidos360-customer-metrics}",
            concurrency = "${app.kafka.metrics-concurrency:3}")
    public void consume(String payload) {
        final OrderEvent event;
        try {
            event = mapper.readValue(payload, OrderEvent.class);
        } catch (RuntimeException invalidPayload) {
            throw new PermanentMessageException();
        }

        CustomerMetric snapshot = metrics.apply(event);
        final String serialized;
        try {
            serialized = mapper.writeValueAsString(snapshot);
        } catch (RuntimeException serializationFailure) {
            throw new IllegalStateException("Cannot serialize customer metrics", serializationFailure);
        }

        try {
            kafka.send(metricsTopic, snapshot.customer(), serialized)
                    .get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for metrics-topic confirmation", interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Kafka did not confirm the customer metrics snapshot", failure);
        }
    }
}

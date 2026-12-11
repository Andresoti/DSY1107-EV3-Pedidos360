package cl.duoc.pedidos360.worker;

import java.util.Map;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Second consumer of pedidos.metricas, in its own consumer group, feeding CustomerMetricsView.
 * A null payload is a tombstone and removes the customer from the view.
 * Invalid snapshots go to the DLT through the shared error handler.
 * The view lives in memory, so every partition assignment replays the compacted topic
 * from the beginning; otherwise a restart would resume from the committed offset with an empty view.
 */
@Component
public class CustomerMetricsViewListener implements ConsumerSeekAware {
    private final ObjectMapper mapper;
    private final CustomerMetricsView view;

    public CustomerMetricsViewListener(ObjectMapper mapper, CustomerMetricsView view) {
        this.mapper = mapper;
        this.view = view;
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        callback.seekToBeginning(assignments.keySet());
    }

    @KafkaListener(
            topics = "${app.kafka.metrics-topic:pedidos.metricas}",
            groupId = "${app.kafka.view-group:pedidos360-metrics-view}",
            concurrency = "${app.kafka.view-concurrency:3}")
    public void consume(
            @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key,
            @Payload(required = false) String payload) {
        if (key == null || key.isBlank()) {
            throw new PermanentMessageException();
        }
        if (payload == null) {
            view.remove(key);
            return;
        }
        final CustomerMetric snapshot;
        try {
            snapshot = mapper.readValue(payload, CustomerMetric.class);
        } catch (RuntimeException invalidPayload) {
            throw new PermanentMessageException();
        }
        if (!key.equals(snapshot.customer())) {
            throw new PermanentMessageException();
        }
        view.upsert(key, snapshot);
    }
}

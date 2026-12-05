package cl.duoc.pedidos360.worker;

import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConsumerErrorConfig {
    @Bean
    DefaultErrorHandler kafkaConsumerErrorHandler(
            KafkaTemplate<String, String> kafka,
            @Value("${app.kafka.dlt-topic:pedidos.eventos.dlt}") String dltTopic) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, failure) -> new TopicPartition(dltTopic, record.partition()));
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2L));
        handler.addNotRetryableExceptions(PermanentMessageException.class);
        return handler;
    }
}

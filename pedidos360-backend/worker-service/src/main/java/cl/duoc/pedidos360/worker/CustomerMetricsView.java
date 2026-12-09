package cl.duoc.pedidos360.worker;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

/**
 * Read model rebuilt from the compacted pedidos.metricas topic.
 * Holds the latest snapshot per customer; restarting the worker rebuilds it from Kafka.
 */
@Component
public class CustomerMetricsView {
    private final ConcurrentMap<String, CustomerMetric> latest = new ConcurrentHashMap<>();

    public void upsert(String customer, CustomerMetric metric) {
        latest.put(customer, metric);
    }

    public void remove(String customer) {
        latest.remove(customer);
    }

    public List<CustomerMetric> list() {
        return latest.values().stream()
                .sorted(Comparator.comparing(CustomerMetric::customer))
                .toList();
    }
}

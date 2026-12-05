package cl.duoc.pedidos360.worker;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CustomerMetricsController {
    private final CustomerMetricsService metrics;

    public CustomerMetricsController(CustomerMetricsService metrics) {
        this.metrics = metrics;
    }

    @GetMapping("/api/metrics")
    public List<CustomerMetric> list() {
        return metrics.list();
    }
}

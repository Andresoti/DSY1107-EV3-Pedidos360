package cl.duoc.pedidos360.worker;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CustomerMetricsViewController {
    private final CustomerMetricsView view;

    public CustomerMetricsViewController(CustomerMetricsView view) {
        this.view = view;
    }

    @GetMapping("/api/metrics/view")
    public List<CustomerMetric> list() {
        return view.list();
    }
}

package cl.duoc.pedidos360.worker;

import java.time.Instant;

public record CustomerMetric(
        String customer,
        long totalOrders,
        long totalUnits,
        long lastOrderId,
        Instant lastOrderAt,
        String lastProduct) {
}

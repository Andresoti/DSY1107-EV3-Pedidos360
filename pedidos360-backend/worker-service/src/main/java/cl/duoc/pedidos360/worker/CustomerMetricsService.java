package cl.duoc.pedidos360.worker;

import cl.duoc.pedidos360.common.OrderEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CustomerMetricsService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public CustomerMetricsService(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public CustomerMetric apply(OrderEvent event) {
        validate(event);
        String fingerprint = fingerprint(event);
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return transaction.execute(status -> persist(event, fingerprint));
            } catch (DuplicateKeyException collision) {
                var identities = jdbc.queryForList(
                        "select fingerprint from analytics_event_identity where event_id=?",
                        String.class, event.eventId());
                if (!identities.isEmpty()) {
                    if (!identities.get(0).equals(fingerprint)) {
                        throw new PermanentMessageException();
                    }
                    return metricFor(event.customer());
                }
                if (attempt == 2) {
                    throw collision;
                }
            }
        }
        throw new IllegalStateException("Customer metric transaction did not complete");
    }

    public List<CustomerMetric> list() {
        return jdbc.query(
                "select customer,total_orders,total_units,last_order_id,last_order_at,last_product "
                        + "from customer_metric order by customer",
                (row, index) -> metric(row.getString("customer"), row.getLong("total_orders"),
                        row.getLong("total_units"), row.getLong("last_order_id"),
                        row.getTimestamp("last_order_at").toInstant(), row.getString("last_product")));
    }

    private CustomerMetric persist(OrderEvent event, String fingerprint) {
        var identities = jdbc.queryForList(
                "select fingerprint from analytics_event_identity where event_id=?",
                String.class, event.eventId());
        if (!identities.isEmpty()) {
            if (!identities.get(0).equals(fingerprint)) {
                throw new PermanentMessageException();
            }
            return metricFor(event.customer());
        }

        jdbc.update("insert into analytics_event_identity(event_id,fingerprint) values(?,?)",
                event.eventId(), fingerprint);

        List<CustomerMetric> currentRows = jdbc.query(
                "select customer,total_orders,total_units,last_order_id,last_order_at,last_product "
                        + "from customer_metric where customer=? for update",
                (row, index) -> metric(row.getString("customer"), row.getLong("total_orders"),
                        row.getLong("total_units"), row.getLong("last_order_id"),
                        row.getTimestamp("last_order_at").toInstant(), row.getString("last_product")),
                event.customer());

        if (currentRows.isEmpty()) {
            jdbc.update("insert into customer_metric(customer,total_orders,total_units,last_order_id,last_order_at,last_product) "
                            + "values(?,1,?,?,?,?)",
                    event.customer(), event.quantity(), event.orderId(),
                    java.sql.Timestamp.from(event.occurredAt()), event.product());
        } else {
            CustomerMetric current = currentRows.get(0);
            boolean isLatest = isLater(event.occurredAt(), event.orderId(), current);
            jdbc.update("update customer_metric set total_orders=?,total_units=?,last_order_id=?,last_order_at=?,last_product=? "
                            + "where customer=?",
                    current.totalOrders() + 1,
                    current.totalUnits() + event.quantity(),
                    isLatest ? event.orderId() : current.lastOrderId(),
                    java.sql.Timestamp.from(isLatest ? event.occurredAt() : current.lastOrderAt()),
                    isLatest ? event.product() : current.lastProduct(),
                    event.customer());
        }
        return metricFor(event.customer());
    }

    private CustomerMetric metricFor(String customer) {
        return jdbc.queryForObject(
                "select customer,total_orders,total_units,last_order_id,last_order_at,last_product "
                        + "from customer_metric where customer=?",
                (row, index) -> metric(row.getString("customer"), row.getLong("total_orders"),
                        row.getLong("total_units"), row.getLong("last_order_id"),
                        row.getTimestamp("last_order_at").toInstant(), row.getString("last_product")),
                customer);
    }

    private static CustomerMetric metric(String customer, long totalOrders, long totalUnits,
            long lastOrderId, Instant lastOrderAt, String lastProduct) {
        return new CustomerMetric(customer, totalOrders, totalUnits, lastOrderId, lastOrderAt, lastProduct);
    }

    private static boolean isLater(Instant occurredAt, long orderId, CustomerMetric current) {
        return occurredAt.isAfter(current.lastOrderAt())
                || (occurredAt.equals(current.lastOrderAt()) && orderId > current.lastOrderId());
    }

    private static void validate(OrderEvent event) {
        try {
            if (event == null || event.eventId() == null
                    || !UUID.fromString(event.eventId()).toString().equals(event.eventId())
                    || event.orderId() <= 0
                    || event.customer() == null || event.customer().isBlank() || event.customer().length() > 100
                    || event.product() == null || event.product().isBlank() || event.product().length() > 200
                    || event.quantity() < 1 || event.quantity() > 10000
                    || event.occurredAt() == null) {
                throw new PermanentMessageException();
            }
        } catch (IllegalArgumentException invalidId) {
            throw new PermanentMessageException();
        }
    }

    private static String fingerprint(OrderEvent event) {
        String value = event.orderId() + ":" + event.customer().length() + ":" + event.customer()
                + event.product().length() + ":" + event.product() + ":" + event.quantity()
                + ":" + event.occurredAt();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}

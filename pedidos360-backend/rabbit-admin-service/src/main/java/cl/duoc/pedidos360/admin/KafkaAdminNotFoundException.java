package cl.duoc.pedidos360.admin;

public class KafkaAdminNotFoundException extends RuntimeException {
    public KafkaAdminNotFoundException(Throwable cause) {
        super("Kafka resource was not found", cause);
    }
}

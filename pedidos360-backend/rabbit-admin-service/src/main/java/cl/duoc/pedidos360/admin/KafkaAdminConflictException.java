package cl.duoc.pedidos360.admin;

public class KafkaAdminConflictException extends RuntimeException {
    public KafkaAdminConflictException(Throwable cause) {
        super("Kafka resource already exists", cause);
    }
}

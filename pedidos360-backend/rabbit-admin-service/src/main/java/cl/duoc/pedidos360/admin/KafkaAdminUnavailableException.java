package cl.duoc.pedidos360.admin;

public class KafkaAdminUnavailableException extends RuntimeException {
    public KafkaAdminUnavailableException(Throwable cause) {
        super("Kafka administration is temporarily unavailable", cause);
    }
}

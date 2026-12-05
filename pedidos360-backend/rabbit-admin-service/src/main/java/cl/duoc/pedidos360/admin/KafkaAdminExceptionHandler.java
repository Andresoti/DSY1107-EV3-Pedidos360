package cl.duoc.pedidos360.admin;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = KafkaAdminController.class)
public class KafkaAdminExceptionHandler {
    @ExceptionHandler(KafkaAdminConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> kafkaConflict() {
        return Map.of("error", "conflict");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidRequest() {
        return Map.of("error", "invalid_request");
    }

    @ExceptionHandler(KafkaAdminNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> kafkaResourceNotFound() {
        return Map.of("error", "not_found");
    }

    @ExceptionHandler(KafkaAdminUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> kafkaUnavailable() {
        return Map.of("error", "service_unavailable");
    }
}

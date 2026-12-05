package cl.duoc.pedidos360.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

public record TopicConfigRequest(
        @NotEmpty @Size(max = 6) Map<@NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{1,128}") String,
                @NotBlank @Size(max = 256) String> configs) {
}

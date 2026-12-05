package cl.duoc.pedidos360.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record TopicCreateRequest(
        @NotBlank @Pattern(regexp = ResourceName.PATTERN) String name,
        @Min(1) @Max(100) int partitions,
        @Min(1) @Max(3) int replicationFactor) {
}

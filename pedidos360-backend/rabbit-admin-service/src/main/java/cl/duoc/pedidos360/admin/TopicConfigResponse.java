package cl.duoc.pedidos360.admin;

import java.util.Map;

public record TopicConfigResponse(String name, Map<String, String> configs) {
}

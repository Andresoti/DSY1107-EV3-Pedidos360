package cl.duoc.pedidos360.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {
    private final KafkaAdminService service;

    public KafkaAdminController(KafkaAdminService service) {
        this.service = service;
    }

    @GetMapping("/topics")
    public List<String> listTopics() {
        return service.listTopics();
    }

    @DeleteMapping("/topics/{topic}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTopic(@PathVariable @Pattern(regexp = ResourceName.PATTERN) String topic) {
        service.deleteTopic(topic);
    }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createTopic(@Valid @RequestBody TopicCreateRequest request) {
        service.createTopic(request);
        return Map.of("name", request.name(), "partitions", request.partitions(),
                "replicationFactor", request.replicationFactor());
    }

    @GetMapping("/topics/{topic}/configs")
    public TopicConfigResponse topicConfigs(@PathVariable @Pattern(regexp = ResourceName.PATTERN) String topic) {
        return service.topicConfigs(topic);
    }

    @PatchMapping("/topics/{topic}/configs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateTopicConfigs(
            @PathVariable @Pattern(regexp = ResourceName.PATTERN) String topic,
            @Valid @RequestBody TopicConfigRequest request) {
        service.updateTopicConfigs(topic, request.configs());
    }

    @DeleteMapping("/topics/{topic}/configs/{configName}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTopicConfig(
            @PathVariable @Pattern(regexp = ResourceName.PATTERN) String topic,
            @PathVariable @Pattern(regexp = ResourceName.PATTERN) String configName) {
        service.deleteTopicConfig(topic, configName);
    }

    @GetMapping("/groups")
    public List<ConsumerGroupSummary> listConsumerGroups() {
        return service.listConsumerGroups();
    }

    @GetMapping("/groups/{groupId}")
    public ConsumerGroupDetails describeConsumerGroup(
            @PathVariable @Pattern(regexp = ResourceName.PATTERN) String groupId) {
        return service.describeConsumerGroup(groupId);
    }
}

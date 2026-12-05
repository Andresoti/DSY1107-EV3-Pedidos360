package cl.duoc.pedidos360.admin;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.GroupListing;
import org.apache.kafka.clients.admin.ListGroupsOptions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.KafkaFuture;
import org.springframework.stereotype.Service;

@Service
public class KafkaAdminService {
    private static final long REQUEST_TIMEOUT_SECONDS = 10;
    private static final Set<String> EDITABLE_TOPIC_CONFIGS = Set.of(
            "retention.ms", "retention.bytes", "cleanup.policy", "min.insync.replicas",
            "max.message.bytes", "compression.type");
    private static final Set<String> PROTECTED_TOPICS = Set.of(
            "pedidos.eventos", "pedidos.metricas", "pedidos.eventos.dlt");
    private final AdminClient adminClient;

    public KafkaAdminService(AdminClient adminClient) {
        this.adminClient = adminClient;
    }

    public List<String> listTopics() {
        return await(adminClient.listTopics().names()).stream().sorted().toList();
    }

    public void createTopic(TopicCreateRequest request) {
        await(adminClient.createTopics(List.of(new NewTopic(request.name(), request.partitions(),
                (short) request.replicationFactor()))).all());
    }

    public void deleteTopic(String topic) {
        if (PROTECTED_TOPICS.contains(topic)) {
            throw new IllegalArgumentException("Application topics cannot be deleted through this API");
        }
        await(adminClient.deleteTopics(List.of(topic)).all());
    }

    public TopicConfigResponse topicConfigs(String topic) {
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topic);
        var config = await(adminClient.describeConfigs(List.of(resource)).all()).get(resource);
        Map<String, String> values = config.entries().stream()
                .filter(entry -> !entry.isSensitive() && entry.value() != null)
                .collect(Collectors.toMap(ConfigEntry::name, ConfigEntry::value, (left, right) -> left, TreeMap::new));
        return new TopicConfigResponse(topic, Map.copyOf(values));
    }

    public void updateTopicConfigs(String topic, Map<String, String> updates) {
        if (updates == null || updates.isEmpty()) {
            throw new IllegalArgumentException("At least one topic config is required");
        }
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topic);
        List<AlterConfigOp> operations = updates.entrySet().stream()
                .map(entry -> new AlterConfigOp(new ConfigEntry(entry.getKey(), validateConfigValue(entry.getKey(), entry.getValue())),
                        AlterConfigOp.OpType.SET))
                .toList();
        await(adminClient.incrementalAlterConfigs(Map.of(resource, operations)).all());
    }

    public void deleteTopicConfig(String topic, String configName) {
        if (!EDITABLE_TOPIC_CONFIGS.contains(configName)) {
            throw new IllegalArgumentException("Topic config is not editable through this API");
        }
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topic);
        AlterConfigOp operation = new AlterConfigOp(new ConfigEntry(configName, null), AlterConfigOp.OpType.DELETE);
        await(adminClient.incrementalAlterConfigs(Map.of(resource, List.of(operation))).all());
    }

    public List<ConsumerGroupSummary> listConsumerGroups() {
        Collection<GroupListing> groups = await(adminClient.listGroups(ListGroupsOptions.forConsumerGroups()).all());
        if (groups.isEmpty()) {
            return List.of();
        }
        var descriptions = await(adminClient.describeConsumerGroups(
                groups.stream().map(GroupListing::groupId).toList()).all());
        return descriptions.values().stream()
                .map(group -> new ConsumerGroupSummary(group.groupId(), group.groupState().name()))
                .sorted(java.util.Comparator.comparing(ConsumerGroupSummary::groupId)).toList();
    }

    public ConsumerGroupDetails describeConsumerGroup(String groupId) {
        var future = adminClient.describeConsumerGroups(List.of(groupId)).describedGroups().get(groupId);
        var group = await(future);
        return new ConsumerGroupDetails(group.groupId(), group.groupState().name(), group.members().size());
    }

    private String validateConfigValue(String key, String value) {
        if (!EDITABLE_TOPIC_CONFIGS.contains(key)) {
            throw new IllegalArgumentException("Topic config is not editable through this API");
        }
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Topic config value is required");
        }
        if (Set.of("retention.ms", "retention.bytes", "min.insync.replicas", "max.message.bytes").contains(key)) {
            try {
                if (Long.parseLong(value) < 1) {
                    throw new IllegalArgumentException("Numeric topic config must be positive");
                }
            } catch (NumberFormatException invalidNumber) {
                throw new IllegalArgumentException("Numeric topic config is invalid", invalidNumber);
            }
        }
        if (key.equals("cleanup.policy") && !Set.of("delete", "compact", "delete,compact", "compact,delete").contains(value)) {
            throw new IllegalArgumentException("Cleanup policy is invalid");
        }
        if (key.equals("compression.type") && !Set.of("producer", "uncompressed", "gzip", "snappy", "lz4", "zstd").contains(value)) {
            throw new IllegalArgumentException("Compression type is invalid");
        }
        return value;
    }

    private <T> T await(KafkaFuture<T> future) {
        try {
            return future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new KafkaAdminUnavailableException(interrupted);
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof TopicExistsException) {
                throw new KafkaAdminConflictException(cause);
            }
            if (cause instanceof UnknownTopicOrPartitionException || cause instanceof GroupIdNotFoundException) {
                throw new KafkaAdminNotFoundException(cause);
            }
            throw new KafkaAdminUnavailableException(failure);
        } catch (TimeoutException | KafkaException failure) {
            throw new KafkaAdminUnavailableException(failure);
        }
    }
}

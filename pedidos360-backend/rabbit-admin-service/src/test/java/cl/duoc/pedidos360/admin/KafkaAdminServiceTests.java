package cl.duoc.pedidos360.admin;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.AlterConfigsResult;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DeleteTopicsResult;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.config.ConfigResource;
import org.junit.jupiter.api.Test;

class KafkaAdminServiceTests {
    @Test
    void rejectsUnsupportedTopicConfigWithoutCallingKafka() {
        AdminClient adminClient = mock(AdminClient.class);
        KafkaAdminService service = new KafkaAdminService(adminClient);

        assertThrows(IllegalArgumentException.class,
                () -> service.updateTopicConfigs("pedidos.metricas", Map.of("segment.bytes", "1024")));
        verifyNoInteractions(adminClient);
    }

    @Test
    void rejectsInvalidNumericTopicConfigWithoutCallingKafka() {
        AdminClient adminClient = mock(AdminClient.class);
        KafkaAdminService service = new KafkaAdminService(adminClient);

        assertThrows(IllegalArgumentException.class,
                () -> service.updateTopicConfigs("pedidos.metricas", Map.of("retention.ms", "0")));
        verifyNoInteractions(adminClient);
    }

    @Test
    void refusesToDeleteApplicationTopics() {
        AdminClient adminClient = mock(AdminClient.class);
        KafkaAdminService service = new KafkaAdminService(adminClient);

        for (String topic : java.util.List.of("pedidos.eventos", "pedidos.metricas", "pedidos.eventos.dlt")) {
            assertThrows(IllegalArgumentException.class, () -> service.deleteTopic(topic));
        }
        verifyNoInteractions(adminClient);
    }

    @Test
    void refusesToDeleteUnsupportedTopicConfigWithoutCallingKafka() {
        AdminClient adminClient = mock(AdminClient.class);
        KafkaAdminService service = new KafkaAdminService(adminClient);

        assertThrows(IllegalArgumentException.class,
                () -> service.deleteTopicConfig("test.topic", "segment.bytes"));
        verifyNoInteractions(adminClient);
    }

    @Test
    void deletesUserManagedTopicThroughKafkaAdminClient() throws Exception {
        AdminClient adminClient = mock(AdminClient.class);
        DeleteTopicsResult result = mock(DeleteTopicsResult.class);
        KafkaFuture<Void> completion = mock(KafkaFuture.class);
        when(adminClient.deleteTopics(List.of("test.topic"))).thenReturn(result);
        when(result.all()).thenReturn(completion);
        when(completion.get(10, TimeUnit.SECONDS)).thenReturn(null);

        new KafkaAdminService(adminClient).deleteTopic("test.topic");

        verify(adminClient).deleteTopics(List.of("test.topic"));
        verify(completion).get(10, TimeUnit.SECONDS);
    }

    @Test
    void deletesAllowlistedTopicConfigOverrideWithKafkaDeleteOperation() throws Exception {
        AdminClient adminClient = mock(AdminClient.class);
        AlterConfigsResult result = mock(AlterConfigsResult.class);
        KafkaFuture<Void> completion = mock(KafkaFuture.class);
        when(adminClient.incrementalAlterConfigs(anyMap())).thenReturn(result);
        when(result.all()).thenReturn(completion);
        when(completion.get(10, TimeUnit.SECONDS)).thenReturn(null);

        new KafkaAdminService(adminClient).deleteTopicConfig("test.topic", "retention.ms");

        verify(adminClient).incrementalAlterConfigs(argThat(changes -> {
            var operations = changes.get(new ConfigResource(ConfigResource.Type.TOPIC, "test.topic"));
            return operations != null && operations.size() == 1
                    && operations.iterator().next().opType() == AlterConfigOp.OpType.DELETE
                    && operations.iterator().next().configEntry().name().equals("retention.ms");
        }));
        verify(completion).get(10, TimeUnit.SECONDS);
    }
}

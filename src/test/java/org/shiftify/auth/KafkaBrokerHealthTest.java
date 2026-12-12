package org.shiftify.auth;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KafkaBrokerHealthTest {
    @Test
    void upWhenBrokerAnswers() {
        assertEquals("UP", indicator(KafkaFuture.completedFuture(List.of(new Node(0, "broker", 9092))))
                .health().getStatus().getCode());
    }

    @Test
    void downWhenBrokerFails() {
        var unavailable = new org.apache.kafka.common.internals.KafkaFutureImpl<Collection<Node>>();
        unavailable.completeExceptionally(new TimeoutException("broker unavailable"));

        assertEquals("DOWN", indicator(unavailable).health().getStatus().getCode());
    }

    private KafkaBrokerHealth indicator(KafkaFuture<Collection<Node>> nodes) {
        var admin = mock(Admin.class);
        var result = mock(DescribeClusterResult.class);
        when(admin.describeCluster()).thenReturn(result);
        when(result.nodes()).thenReturn(nodes);
        return new KafkaBrokerHealth(admin);
    }
}

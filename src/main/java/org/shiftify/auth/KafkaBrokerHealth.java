package org.shiftify.auth;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.common.KafkaException;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class KafkaBrokerHealth implements HealthIndicator {
    private final Admin admin;

    KafkaBrokerHealth(Admin admin) {
        this.admin = admin;
    }

    @Override
    public Health health() {
        try {
            var nodes = admin.describeCluster().nodes().get(2, TimeUnit.SECONDS);
            return nodes.isEmpty() ? Health.down().build() : Health.up().build();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return Health.down().build();
        } catch (ExecutionException | TimeoutException | KafkaException unavailable) {
            return Health.down().build();
        }
    }
}

@Configuration(proxyBeanMethods = false)
class KafkaBrokerHealthConfiguration {
    @Bean(destroyMethod = "close")
    Admin readinessAdmin(KafkaAdmin kafkaAdmin) {
        return Admin.create(kafkaAdmin.getConfigurationProperties());
    }

    @Bean("kafkaBroker")
    HealthIndicator kafkaBrokerHealth(Admin readinessAdmin) {
        return new KafkaBrokerHealth(readinessAdmin);
    }
}

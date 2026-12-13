package org.shiftify.auth;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

@Component
class EmployeeEventListener {
    private final JsonMapper json;
    private final KeycloakProvisioner provisioner;

    EmployeeEventListener(JsonMapper json, KeycloakProvisioner provisioner) {
        this.json = json;
        this.provisioner = provisioner;
    }

    @KafkaListener(topics = "${shiftify.events.employee-topic}")
    void consume(ConsumerRecord<String, String> record) {
        if (record.value() == null) {
            return;
        }
        var type = record.headers().lastHeader("type");
        if (type == null || type.value() == null) {
            throw new InvalidEmployeeEvent();
        }
        if (!"employee.created".equals(new String(type.value(), StandardCharsets.UTF_8))) {
            return;
        }

        EmployeeCreated event;
        try {
            event = json.readValue(record.value(), EmployeeCreated.class);
        } catch (JacksonException invalid) {
            throw new InvalidEmployeeEvent();
        }
        if (event == null || !event.employeeId().toString().equals(record.key())) {
            throw new InvalidEmployeeEvent();
        }
        provisioner.provision(event);
    }

    static final class InvalidEmployeeEvent extends RuntimeException {
        InvalidEmployeeEvent() {
            super("Invalid employee event");
        }
    }
}

@Configuration(proxyBeanMethods = false)
class ConsumerErrors {
    @Bean
    DefaultErrorHandler employeeEventsErrorHandler() {
        var log = LoggerFactory.getLogger(EmployeeEventListener.class);
        var handler = new DefaultErrorHandler((record, error) ->
                log.error("Skipped employee event at {}-{} offset {}: {}", record.topic(), record.partition(),
                        record.offset(), reason(error)),
                new FixedBackOff(5_000, FixedBackOff.UNLIMITED_ATTEMPTS));
        handler.addNotRetryableExceptions(EmployeeEventListener.InvalidEmployeeEvent.class,
                ProvisioningRejected.class);
        handler.setRetryListeners((record, error, attempt) ->
                log.warn("Employee event at {}-{} offset {} failed, attempt {}; retrying in 5 s: {}", record.topic(),
                        record.partition(), record.offset(), attempt, reason(error)));
        return handler;
    }

    private static @Nullable String reason(@Nullable Exception error) {
        if (error == null) {
            return null;
        }
        return (error.getCause() != null ? error.getCause() : error).getMessage();
    }
}

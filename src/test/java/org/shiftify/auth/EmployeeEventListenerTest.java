package org.shiftify.auth;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class EmployeeEventListenerTest {
    private final EmployeeCreated event = new EmployeeCreated(
            UUID.randomUUID(), "org-a", UUID.randomUUID(), "Ana", "ana@example.test",
            "employee", List.of());
    private final JsonMapper json = new JsonMapper();
    private final KeycloakProvisioner provisioner = mock(KeycloakProvisioner.class);
    private final EmployeeEventListener listener = new EmployeeEventListener(json, provisioner);

    @Test
    void acceptsCreateWithMatchingKafkaKey() {
        listener.consume(record("employee.created", event.employeeId().toString(), json.writeValueAsString(event)));

        verify(provisioner).provision(event);
    }

    @Test
    void ignoresFieldsItDoesNotUse() {
        var value = json.writeValueAsString(event).replaceFirst("\\{", "{\"seniority\":\"junior\",\"skill_ids\":[],");

        listener.consume(record("employee.created", event.employeeId().toString(), value));

        verify(provisioner).provision(event);
    }

    @Test
    void skipsFutureEventTypesAndTombstones() {
        listener.consume(record("employee.updated", event.employeeId().toString(), "{}"));
        listener.consume(record(null, event.employeeId().toString(), null));

        verifyNoInteractions(provisioner);
    }

    @Test
    void rejectsMalformedCreateOrMismatchedKey() {
        assertThrows(EmployeeEventListener.InvalidEmployeeEvent.class,
                () -> listener.consume(record("employee.created", "wrong", json.writeValueAsString(event))));
        assertThrows(EmployeeEventListener.InvalidEmployeeEvent.class,
                () -> listener.consume(record("employee.created", event.employeeId().toString(), "{}")));

        verifyNoInteractions(provisioner);
    }

    private ConsumerRecord<String, String> record(String type, String key, String body) {
        var record = new ConsumerRecord<>("staff.employee.v1", 0, 0, key, body);
        if (type != null) {
            record.headers().add("type", type.getBytes(StandardCharsets.UTF_8));
        }
        return record;
    }
}

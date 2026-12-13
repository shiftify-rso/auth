package org.shiftify.auth;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The fields of staff's employee.created v1 that auth needs; it ignores the others. */
@JsonIgnoreProperties(ignoreUnknown = true)
record EmployeeCreated(
        @JsonProperty("event_id") UUID eventId,
        @JsonProperty("org_id") String orgId,
        @JsonProperty("employee_id") UUID employeeId,
        String name,
        String email,
        String role,
        @JsonProperty("department_ids") List<UUID> departmentIds) {
    private static final Set<String> ROLES = Set.of("admin", "manager", "employee");

    EmployeeCreated {
        if (eventId == null || employeeId == null || orgId == null || orgId.isBlank()
                || name == null || name.isBlank() || email == null || email.isBlank()
                || role == null || !ROLES.contains(role) || departmentIds == null) {
            throw new IllegalArgumentException("Required employee event fields are missing or invalid");
        }
        departmentIds = List.copyOf(departmentIds);
    }
}

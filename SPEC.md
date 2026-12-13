# `auth` — Service Spec

## Purpose
- **Tier:** generic (general SPEC §10)
- **Responsibility:** Provision employee logins in Keycloak from staff events.

## Resolved open decisions
| ID | Choice | Why |
|---|---|---|
| O-auth (dev employee creation) | Confidential client `auth-provisioner` provisions users in `shiftify-dev`. Username is `staff-<employee_id>`. Keycloak sends an `UPDATE_PASSWORD` action link. | A stable username makes creation replay-safe. The user sets their own password through Keycloak. |

Production tenant layout and identity updates remain open.

## Owned data
Keycloak stores the identity, realm role and the `org_id`, `employee_id`, `department_ids` and `role` attributes. infra's realm declares them in the user profile (Keycloak drops undeclared attributes) and maps them into access tokens. The adapter verifies both identity attributes before reusing a user. A successful invite is marked on that user with the originating event ID.

## API
Actuator liveness and readiness endpoints. Readiness includes broker availability. No application HTTP API.

## Events
| Direction | Event | Contract | Notes |
|---|---|---|---|
| consumes | `employee.created` | [staff owns the v1 AsyncAPI and JSON Schema](https://github.com/shiftify-rso/staff/tree/main/contracts) | Topic `staff.employee.v1`, employee UUID key, UTF-8 `type` header and JSON value. Kafka offsets commit after processing. |

## Dependencies
| Needs | From | Mechanism | Protocol |
|---|---|---|---|
| Employee creation | staff | Consumer group `auth-employee-provisioner-v1` | Kafka |
| Identity provisioning and invite | Keycloak | Client credentials with scope `kc-admin-api` (required by the Admin API since Keycloak 26.8.2), then Admin API | HTTP |

## Failure behaviour

If Keycloak is unavailable or fails (5xx, timeouts, missing rights or realm objects), the consumer retries the same record every five seconds without committing past it. Records that can never succeed are logged by topic, partition, offset and reason, then skipped so they don't block later employees: invalid create records, Keycloak answering 400 or 409 (for example an email that already belongs to another Keycloak user), and a user that belongs to another employee or organization. Other event types and tombstones are ignored by this slice.

Account creation is idempotent through the deterministic username. Once the invitation marker is stored, replay skips role assignment and invitation. If Keycloak sends mail but the subsequent marker write fails, retry can resend the invitation. Kafka and SMTP do not provide a shared transaction. A general event inbox for future update and delete events is still pending.

## Config & secrets
| Parameter | Purpose | Default | Source | Live reload |
|---|---|---|---|---|
| `AUTH_KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap list | `localhost:9092` | Environment | Restart |
| `AUTH_KAFKA_GROUP_ID` | Consumer group | `auth-employee-provisioner-v1` | Environment | Restart |
| `AUTH_EMPLOYEE_TOPIC` | Employee events topic | `staff.employee.v1` | Environment | Restart |
| `AUTH_KEYCLOAK_BASE_URL` | Keycloak base URL including `/auth` | `http://localhost/auth` | Environment | Restart |
| `AUTH_KEYCLOAK_REALM` | Realm to manage | `shiftify-dev` | Environment | Restart |
| `AUTH_KEYCLOAK_CLIENT_ID` | Provisioning client | `auth-provisioner` | Environment | Restart |
| `AUTH_KEYCLOAK_CLIENT_SECRET` | Provisioning client credential | Required | Secret `auth-provisioner` key `client-secret` | Restart |
| `AUTH_KEYCLOAK_INVITATION_CLIENT_ID` | Client used for the post-invitation redirect | `web` | Environment | Restart |
| `AUTH_KEYCLOAK_INVITATION_REDIRECT_URI` | Allow-listed redirect after password setup | Dev: `http://localhost/` | Environment | Restart |
| `shiftify.keycloak.connect-timeout` | Keycloak connection timeout | 5 seconds | YAML | Restart |
| `shiftify.keycloak.request-timeout` | Keycloak request timeout | 10 seconds | YAML | Restart |

## Acceptance tests

Create an employee through staff, then check for one Keycloak account with the employee and organization claims and a password setup invitation. Replay the same event and confirm that the account and accepted invitation are reused. The focused service tests exercise the normal Admin API sequence, recovery after an invitation failure, rejection of an identity from another tenant, which Keycloak errors are retried and which skip the record, and that fields of `employee.created` that auth doesn't use are ignored.

## TODO
- Metrics and tracing, ConfigMap live reload, CI.
- A dead-letter topic for skipped records instead of only a log line.

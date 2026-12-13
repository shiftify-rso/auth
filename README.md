# auth

Keycloak-backed identity: provisions logins from staff events and maps JWT claims.

Part of [Shiftify](https://github.com/shiftify-rso/shiftify). See the [general spec](https://github.com/shiftify-rso/shiftify/blob/main/docs/SPEC.md).

| | |
|---|---|
| Tier | generic |
| Owns | Identity (Keycloak realm) |
| Spec | [SPEC.md](SPEC.md) |

## What it does
Consumes `employee.created` from staff's topic `staff.employee.v1`. For each new employee it creates a Keycloak user `staff-<employee id>` with the attributes `org_id`, `employee_id`, `role` and `department_ids`, assigns the realm role, and has Keycloak email a password-setup link. The dev realm in `infra` declares those attributes, maps them into access tokens, and sends email to Mailpit. Replays are safe: the same event never creates a second user or a second invite.

## Run and test
Gradle downloads JDK 25 if it isn't installed.

```sh
./gradlew test     # simulated Keycloak Admin API and Kafka records; no containers needed
```

## Local Kubernetes
From `infra`: `make up PROFILE=all SERVICES="staff auth"`. Tilt builds the JAR and deploys [the chart](chart). The client secret comes from the Secret `auth-provisioner` in `shiftify-dev`, which infra's `scripts/dev-secrets.sh` creates together with the realm client.

Create an employee through staff (`bash scripts/smoke-kind.sh` in `staff`, or the web app), then open Mailpit at `http://localhost/mail`: the invite is there. Its link sets the password; after that the employee can sign in to `http://localhost/`.

## Configuration
Settings, defaults and sources: [SPEC.md → Config & secrets](SPEC.md#config--secrets). Chart values: `image.repository`/`tag`/`digest`, `kafka.*`, `keycloak.*` (realm, client, Secret name and key, invite redirect) and `resources`. The JVM uses at most 75% of the container's memory limit.

## License
[Apache-2.0](LICENSE)

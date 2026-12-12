# auth

Keycloak-backed identity: provisions logins from staff events and maps JWT claims.

Part of [Shiftify](https://github.com/shiftify-rso/shiftify). See the [general spec](https://github.com/shiftify-rso/shiftify/blob/main/docs/SPEC.md).

| | |
|---|---|
| Tier | generic |
| Owns | Identity (Keycloak realm) |
| Spec | [SPEC.md](SPEC.md) |

## Local development

Use the `all` profile and load both services from `infra`:

```sh
make up PROFILE=all SERVICES="staff auth"
```

The Tilt build uses the Gradle wrapper and Java 25. The chart reads the client credential from the `auth-provisioner` Secret in `shiftify-dev` and uses the development Keycloak realm configured by `infra`. A successful event creates the identity and sends a Keycloak password setup link. Open Mailpit at `http://localhost/mail` to see the development invitation.

```sh
bash ./gradlew test bootJar
helm lint helm/auth -f helm/auth/values-dev.yaml
```

The tests simulate the Keycloak Admin API to check the invitation, delivery retries, and tenant ownership. See [SPEC.md](SPEC.md) for runtime settings and failure behaviour.

## License
[Apache-2.0](LICENSE)

# alert-service

Evaluates every metric against the rules, opens/auto-closes alert instances, publishes `alert.events.v1`. Read API scoped by role.

* Port: `8084` · OpenAPI: `http://localhost:8084/swagger-ui.html`
* Depends on released libraries `com.devicemon:event-contracts` and `com.devicemon:common` (GitHub Packages; for local work run `mvn install` in those repos, or `infra/scripts/build-all.sh`).
* Run the platform locally: see the `infra` repository.

```bash
mvn verify                      # unit + Testcontainers tests (Docker required)
mvn spring-boot:run             # needs Postgres, Kafka, Keycloak from infra/docker-compose.yml
```

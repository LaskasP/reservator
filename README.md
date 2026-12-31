# Reservator

Reservator is a Spring Boot modular monolith for organization-scoped sports
reservations. The target modules are `identity`, `catalog`, and `reservation`.
Track delivery and follow-up work in [GitHub Issues](https://github.com/LaskasP/reservator/issues).

Admins configure venues, resources, sports, booking policies and operating hours.
Customers browse availability and hold, complete or cancel a reservation.
Staff manage direct bookings, approval decisions, closures and attendance.
See the [project catch-up](docs/project-catch-up.md) and
[architecture guide](docs/architecture.md).

## Requirements

- JDK 26
- Docker, when running PostgreSQL locally or executing PostgreSQL integration
  tests

The Gradle wrapper is included; a separate Gradle installation is not required.

## Tests

```powershell
.\gradlew.bat test
```

```bash
./gradlew test
```

Fast behavior tests use H2. PostgreSQL migration and concurrency tests use Testcontainers and
are skipped when Docker is unavailable.

## Local PostgreSQL

Copy `.env.example` to `.env`, set the database credentials, then start
PostgreSQL:

```bash
docker compose up -d
```

Configure the Spring datasource and the OIDC issuer through environment
variables before running the application:

```text
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/mydatabase
SPRING_DATASOURCE_USERNAME=myuser
SPRING_DATASOURCE_PASSWORD=changeme
SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI=https://issuer.example.com
```

Run with `.\gradlew.bat bootRun` on Windows or `./gradlew bootRun` on
macOS/Linux.

## API documentation

With the application running:

- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

Start with [docs/index.md](docs/index.md) for the domain and API documentation.

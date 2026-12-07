# hl-invest-backend

The HL Invest API: Kotlin 2.3, Spring Boot 4, Java 21, Postgres 17.7. It owns the database
schema (Flyway), validates an Auth0 access token on every request except the health probes, and
publishes the OpenAPI contract the web app generates its types from.

Spec: `hl-investment-opportunity-spec/specs/001-platform-foundation/` (plan, data-model, contracts).

## Prerequisites

- JDK 21 (`export JAVA_HOME=$(/usr/libexec/java_home -v 21)` on macOS)
- Docker (local Postgres and Testcontainers)
- An Auth0 development tenant set up per the spec's `quickstart.md` §1, including the Post-Login
  Action in [`auth0/post-login-profile-claims.js`](auth0/post-login-profile-claims.js)

## Run locally

```sh
cp .env.example .env.local        # fill in the INVEST_AUTH_* values of your dev tenant
./gradlew bootRun --args='--spring.profiles.active=local'
curl localhost:8080/readyz        # {"status":"UP"}
```

The `local` profile starts Postgres from `compose.yaml` (random host port, disposable data) and
applies the migrations. A missing `INVEST_AUTH_*` setting stops startup and names the property.

| Endpoint | Token | Notes |
|---|---|---|
| `PUT /api/v1/users/me` | yes | Creates or refreshes the caller's profile (`baseCurrency` USD by default) |
| `GET /api/v1/jobs` | yes | Status of every scheduled worker job |
| `GET /api/v1/jobs/{jobId}/runs` | yes | Recent runs of one job, newest first |
| `GET /api/v3/api-docs` | yes | OpenAPI document; turned off on the cluster. There is no Swagger UI |
| `GET /healthz`, `GET /readyz` | no | Liveness and readiness (readiness fails while Postgres is down) |

## Quality gate

```sh
./gradlew check     # ktlint, detekt, unit + integration tests (Testcontainers), Kover coverage
```

`OpenApiExportIT` rewrites `contracts/api.yaml` on every run; commit it. CI fails when it is
stale. The frontend copies this file and runs `pnpm generate:api`.

## Schema

`src/main/resources/db/migration/` is the only source of the database schema. Never edit an
applied migration; add the next `V<n>__*.sql`. The worker (`hl-invest-worker`) copies these files
with `make sync-schema` to build its test database, and its CI fails when its copy drifts from
`main` here. The `jobs` table is reference data: a new worker job is registered by a migration
that inserts its row (`id`, `name`, `display_name`, `stale_after`, `max_duration`).

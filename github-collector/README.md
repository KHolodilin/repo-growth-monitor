# GitHub Collector

Standalone Spring Boot collector node. Accepts assigned collection jobs from the product
backend, talks to the GitHub HTTP API, and delivers typed results back. Process-local
in-memory queue and idempotency — no collector Postgres.

Wire contracts live in `collector-contracts`. Shared banner/resources live in
`shared-resources`.

## Purpose

- Accept durable job submissions from Repo Growth Monitor orchestration.
- Resolve credentials from the product vault, pace/budget GitHub calls, and collect
  assigned observations (stats, traffic, search, content, access checks, …).
- Deliver results to configured destinations and support node recovery/status probes.
- Expose actuator health/metrics on a separate management port.

## Run

From the reactor root (collector profile builds contracts + shared-resources + this module):

```bash
mvn -pl github-collector -am -Pcollector,!full package
java -jar github-collector/target/github-collector-*-boot.jar
```

Default Spring profile is `collector-node` (set by `GitHubCollectorApplication`).

Docker image: `Dockerfile.collector` (`mvn -Pcollector,!full`). Compose service `collector`
in `docker-compose.yml` / `docker-compose.mock.yml`. Local split runtime notes:
`docs/collector-combined-local.md`.

| Port | Role |
|------|------|
| `8080` | Collector HTTP API (accept, status, invalidation, …) |
| `8081` | Management / actuator (`health`, `prometheus`, …) |

Tests:

```bash
mvn -pl github-collector -am -Pcollector,!full test
```

Test-only helpers (for example `NoRedirectRestClient`) stay under `src/test` — they are not
production configuration.

## Config

Profile document: `src/main/resources/application.yml` (`on-profile: collector-node`).
Override with env / `SPRING_APPLICATION_JSON` (see Compose examples).

| Area | Keys (selected) | Notes |
|------|-----------------|-------|
| Runtime | `collector.runtime.enabled` | Master switch for node runtime |
| HTTP accept | `collector.http.*`, `collector.capacity.*` | Service-token clients, queue budgets |
| Credentials | `collector.credentials.*` | Cache TTL/size; vault `origins` + tokens |
| Execution | `collector.execution.*` | `api-base-url`, payload/page caps; `GITHUB_API_BASE_URL` |
| Pacing | `collector.github.pacing.*` / `retry.*` | Per-resource intervals and retries |
| Delivery | `collector.delivery.*` | Result destinations + retry |
| Search | `collector.search.rank-sort*` | Rank collection sort mode |
| Server | `server.port`, `management.server.port` | `8080` / `8081` by default |

No JDBC datasource is auto-configured for this node.

## Layers

Package root: `com.kholodilin.collector`. ArchUnit (`CollectorArchitectureTest`) enforces:

| Layer | Package | Role |
|-------|---------|------|
| Application | root entrypoint | `GitHubCollectorApplication` only |
| Configuration | `.configuration` | Spring `@Configuration` / `@Bean` wiring |
| Controller | `.controller` | HTTP adapters |
| Service | `.service` | Acceptance, polling, collection orchestration (`@Service`) |
| Repository | `.repository` | In-memory job/observation/idempotency stores (`@Repository`) |
| Integration | `.integration` | GitHub / credentials / delivery clients (`@Component` only) |
| Model | `.model` | Carriers, settings, domain errors |
| Security | `.security` | Service-token filters / access |
| Logging | `.logging` | MDC / correlation helpers |
| Util | `.util` | Pure helpers (no Spring stereotypes) |

Dependencies flow controller → service → repository/integration → model. Integration must
not depend on repository or service. Top-level DTO carriers belong in `model`; static
helpers belong in `util`.

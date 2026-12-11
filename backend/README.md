# Backend (Repo Growth Monitor)

Spring Boot product API and UI host. Owns PostgreSQL, Liquibase schema, planner /
orchestration toward collector nodes, auth, and domain modules (catalog, traffic, stats,
search, badges, …). Does not call the GitHub HTTP API for assigned collection — that is
the standalone `github-collector` node.

Frontend production assets are copied into `src/main/resources/static` when building the
product image (`Dockerfile`).

## Purpose

- Serve the SPA and JSON APIs for portfolio, repositories, traffic, stats, search rank,
  topics, growth events, badges, and administration.
- Plan and dispatch collection work to configured collector nodes; apply delivered
  snapshots into Postgres.
- Manage credentials vault, shared GitHub budget grants, auth (mock / GitHub OAuth / OIDC),
  and publication.

## Run

From the reactor root (backend profile pulls shared-resources, contracts, demo-seed, backend):

```bash
mvn -pl backend -am -Pbackend,!full package
java -jar backend/target/repo-growth-monitor-*.jar
```

Entrypoint: `com.kholodilin.repogrowth.RepoGrowthMonitorApplication`.

Docker product image: root `Dockerfile` (`-Pbackend,!full`). Compose service
`repo-growth-monitor` publishes host port `8080`. Management port defaults to `8081`.

| Port | Role |
|------|------|
| `8080` | Product HTTP (UI + API) |
| `8081` | Actuator / management |

Requires PostgreSQL (`spring.datasource.*`). Liquibase changelog:
`classpath:db/changelog/db.changelog-master.yaml`.

Tests:

```bash
mvn -pl backend -am -Pbackend,!full test
```

Profiles such as `cli`, `migrate`, and `web-only` have dedicated `application-*.yml`
documents under `src/main/resources`. Test wiring stays in `src/test` — do not add
test-only beans to production configuration classes.

## Config

Primary document: `src/main/resources/application.yml`. Common env overrides:

| Area | Keys / env (selected) | Notes |
|------|------------------------|-------|
| Datasource | `spring.datasource.*`, `PG*` | Postgres URL/user/password |
| Liquibase | `SPRING_LIQUIBASE_ENABLED`, `LIQUIBASE_*` | Schema migration |
| Auth | `AUTH_PROVIDER`, `AUTH_GITHUB_*`, `AUTH_OIDC_*` | Mock / GitHub / OIDC |
| App URLs | `APP_BASE_URL`, `SITE_DOMAIN`, `BADGES_BASE_URL` | Public links / badges |
| Collection planner | `collection.planner.*` | Local planner window (UTC) |
| Orchestration | `rgm.orchestration.*` | Collector nodes, tokens, recovery |
| Credentials vault | `rgm.credentials.*` | Encryption keys, default ref |
| GitHub budget | `rgm.github-budget.*` | Shared permit pools (product side) |
| Badges | `badges.*` | Rate limit, SVG caps, cache TTL |

When running alongside a collector sidecar, keep product-side GitHub fetch disabled and
point orchestration at the collector service (see `docs/collector-combined-local.md` and
Compose `SPRING_APPLICATION_JSON` examples).

## Layers

Code is grouped by **functional module** under `com.kholodilin.repogrowth`
(`catalog`, `collection`, `traffic`, `stats`, `search`, `topics`, `events`, `badges`,
`credentials`, `identity`, `portfolio`, `administration`, `common`, …). Inside each
module, ArchUnit (`BackendArchitectureTest`) enforces technical layers:

| Layer | Package segment | Role |
|-------|-----------------|------|
| Application | module root entrypoint | `RepoGrowthMonitorApplication` |
| Configuration | `.configuration` / `.config` | Spring wiring and bound properties |
| Controller | `.controller` | HTTP adapters |
| Service | `.service` | Use-cases (`@Service`) |
| Repository | `.repository` | JDBC / persistence (`@Repository`) |
| Integration | `.integration` | Outbound HTTP to collector nodes, etc. |
| Model | `.model` | Carriers, settings, domain errors |
| Security | `.security` | Filters / access rules |
| Api | `.api` (optional) | Shared API-facing types where used |
| Logging | `.logging` (optional) | Correlation helpers |
| Util | `.util` | Pure helpers (no stereotypes) |

Typical dependency direction: controller → service → repository/integration → model.
Top-level DTO carriers belong in `model`; static helpers belong in `util`. Cross-module
rules are spelled out in `BackendArchitectureTest` / `CrossModuleContracts`.

# Demo Seed

Spring Boot oneshot that loads mock SQL into Postgres. Not shipped in the production app image.

## Load order

1. **Bootstrap** — every `*.sql` under `demo-seed.bootstrap-dir` (filename order): system DDL (e.g. `demo_seed_config`)
2. **`insertConfig`** — Java `NamedParameterJdbcTemplate` binds preset / seed / counts / history / baseDate into `demo_seed_config`
3. **Demo fixtures** — every `*.sql` under `demo-seed.fixtures-dir` (filename order): params, users, catalog, publication, traffic, topics, events

Optional schema wait (`DemoSeedSchemaRepository` / `github_owner`) runs before step 1 when
`schema-wait-seconds > 0`. Public API is `DemoSeedService.run` only: wait → each bootstrap script /
`insertConfig` / each fixture script → counts. Script apply is `@Transactional` per call; a single
`insertConfig` INSERT needs no TX. Each step logs INFO start/finish and ERROR then rethrows on
failure. Shared DTOs live in `com.kholodilin.demoseed.model` (`DemoSeedSettings`, `SeedCounts`).
JDBC responsibilities are split: schema wait, config insert, script apply, and counts.

## YAML (`application.yml`)

| Key | Default | Meaning |
|-----|---------|---------|
| `demo-seed.bootstrap-dir` | `fixtures/bootstrap/` | Classpath dir of system DDL `*.sql` |
| `demo-seed.fixtures-dir` | `fixtures/demo/` | Classpath dir of demo data `*.sql` |
| `demo-seed.preset` | `${DEMO_PRESET:ui}` | `ui` or `generated` |
| `demo-seed.seed` | `${DEMO_SEED:1}` | Distribution / labeling seed |
| `demo-seed.history-days` | `${DEMO_HISTORY_DAYS:30}` | History window length |
| `demo-seed.schema-wait-seconds` | `${DEMO_SCHEMA_WAIT_SECONDS:180}` | Poll for `github_owner`; `0` skips wait |

Optional (often via env / `SPRING_APPLICATION_JSON`): `user-count`, `owner-count`, `repository-count`, `base-date`.

Datasource uses standard `spring.datasource.*` (`PGHOST` / `PGPORT` / `PGDATABASE` / credentials).

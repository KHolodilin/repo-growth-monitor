# Demo SQL fixtures

Single SQL source for integration tests and the Docker mock `demo-seed` oneshot.
Packaged only in the `demo-seed` module JAR (not in the production backend image).

## Layout

| File | Role |
|------|------|
| `*.sql` | Applied in **filename order** (discovered; README ignored) |
| `00-config-schema.sql` | `demo_seed_config` DDL (must sort first; bound insert follows) |
| `seed.sql` | Docs + harmless SELECT (sorts after numbered scripts) |
| `00-params.sql` | Validate `demo_seed_config`, formula helpers, `demo_catalog` |
| `05-users.sql` | Mock-only `demo_mock_login` catalog |
| `10-catalog.sql` | Owners + repositories (`ui` 71 repos or `generated`) |
| `20-publication.sql` | Tracking + public publication flags |
| `30-traffic-stats.sql` | Traffic / stats / contributors / referrers / paths |
| `40-search-topics.sql` | Topics, search queries, watches, ranks |
| `50-events.sql` | Growth events |

## Parameters

| Name | Meaning |
|------|---------|
| `DEMO_PRESET` | `ui` (default) or `generated` |
| `DEMO_SEED` | Distribution seed (default `1`) |
| `DEMO_USER_COUNT` | Ordinary generated users (canonical admin/user/… stay; generated only) |
| `DEMO_OWNER_COUNT` | GitHub owners (generated) |
| `DEMO_REPOSITORY_COUNT` | Total repositories (generated) |
| `DEMO_HISTORY_DAYS` | History length (default `30`) |
| `DEMO_BASE_DATE` | `YYYY-MM-DD` (IT fixed; mock stand defaults to current UTC date) |
| `DEMO_SCHEMA_WAIT_SECONDS` | Oneshot wait via `DemoSeedJdbcRepository` for backend Liquibase (`github_owner`) |

## How to load

- **IT / JDBC:** `com.kholodilin.demoseed.service.DemoSeedService` with `DemoSeedSettings`
- **Scripts:** every discovered `*.sql` under `demo-seed.fixtures-dir` (`application.yml`), catalog
  filename order only (no hardcoded script names); applied via Spring `ResourceDatabasePopulator` /
  `ScriptUtils` (EOF separator so PG `DO $$` survives)
- **Config row:** first catalog script creates `demo_seed_config`; values via `NamedParameterJdbcTemplate` right after it
- **Mock-login ITs:** point `fixtures-dir` at `fixtures/demo-users/` (subset catalog)
- **Docker mock:** `Dockerfile.demo-seed` oneshot after backend process start (waits for schema)

Compatibility target is the **current** product schema only; schema changes update these scripts in the same change.

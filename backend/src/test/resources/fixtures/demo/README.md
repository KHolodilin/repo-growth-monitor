# Demo SQL fixtures

Single SQL source for integration tests and the Docker mock stand.

## Layout

| File | Role |
|------|------|
| `seed.sql` | Ordered file list / contract (not `\ir`) |
| `00-params.sql` | Validate `demo_seed_config`, formula helpers, `demo_catalog` |
| `05-users.sql` | Mock-only `demo_mock_login` catalog |
| `10-catalog.sql` | Owners + repositories (`ui` 71 repos or `generated`) |
| `20-publication.sql` | Tracking + public publication flags |
| `30-traffic-stats.sql` | Traffic / stats / contributors / referrers / paths |
| `40-search-topics.sql` | Topics, search queries, watches, ranks |
| `50-events.sql` | Growth events |

Not part of product Liquibase. Not packaged into the production JAR (test resources only).
Docker mounts this directory read-only into the `demo-seed` oneshot.

## Parameters

| Name | Meaning |
|------|---------|
| `DEMO_PRESET` | `ui` (default) or `generated` |
| `DEMO_SEED` | Distribution seed (default `1`) |
| `DEMO_USER_COUNT` | Ordinary generated users (canonical admin/user/… stay; generated only) |
| `DEMO_OWNER_COUNT` | GitHub owners (generated) |
| `DEMO_REPOSITORY_COUNT` | Total repositories (generated) |
| `DEMO_HISTORY_DAYS` | History length (default `30`) |
| `DEMO_BASE_DATE` | Calendar base date `YYYY-MM-DD` (IT: fixed; mock stand: UTC today) |

`ui` rejects `USER/OWNER/REPOSITORY_COUNT`. System admin is not counted in `USER_COUNT`.
`newcomer` stays in `demo_mock_login` with `sync_on_boot=false` (no `app_user` until first login).

The five canonical mock logins (`admin`, `admin2`, `user`, `blocked`, `newcomer`) are always present.
`DEMO_USER_COUNT` adds that many `gen-user-*` ordinary users on top; it is not a total including the canonical five.

## Defaults when counts are omitted (`generated`)

When `DEMO_PRESET=generated` and a count is `NULL`, choose deterministically in **2..5**:

| Count | Expression |
|-------|------------|
| users | `2 + demo_stable_hash(seed, 'user_count', 'all') % 4` |
| owners | `2 + demo_stable_hash(seed, 'owner_count', 'global') % 4` |
| repositories | `max(owners, 2 + demo_stable_hash(seed, 'repo_count', 'global') % 4)` |

Explicit counts win over these ranges. The range is a default, not a hard cap (e.g. `USER_COUNT=100` is valid).

## stableHash

```
stableHash(seed, kind, key) =
  abs( reinterpret first 16 hex chars of md5(seed || unitSep || kind || unitSep || key) as signed bigint )
```

Used for generated user/owner/repo counts and per-owner share when counts are omitted.

## Runners

- **IT / JDBC:** `com.kholodilin.repogrowth.support.DemoSqlFixtureLoader`
- **Docker:** `tools/demo-seed/run.sh` via compose service `demo-seed` (image `postgres`, host `psql` not required)

Both create `demo_seed_config`, then execute the ordered files inside one transaction.
SQL errors abort with non-zero status; partial loads are rolled back.

## Re-run / parameter change

Same parameters: idempotent upserts on stable keys (`github_id`, dates, referrer/path, external_id).
Changing parameters on a filled DB updates overlapping keys; it does not wipe unrelated user data.
WireMock coverage is limited to the historical northstar mapping set — arbitrary generated names are not auto-mocked.

# Collector monitoring and recovery

RGM owns scheduling, health checks, reconciliation and assignment changes. Collector only executes accepted
work. Nodes are stateless across restarts (in-memory queue).

## Recovery sequence

1. Probe collector readiness (no PostgreSQL dependency on the collector node).
2. Reconcile lost acceptance ACKs by external attempt ID.
3. On terminal status, fetch result and apply the same ingestion as the callback path; confirm delivery.
4. A known terminal result is never recollected because callback transport failed.
5. Stuck ASSIGNED/ACCEPTED/RUNNING without progress beyond `rgm.orchestration.recovery.stalled-after`
   (default **25m**) may be reassigned to another eligible node in the same pool.

Dispatch `HTTP_RETRY` honors collector `Retry-After` (capacity 503) when scheduling the next attempt.

Authenticated recovery/backlog diagnostics live on the collector node:
`GET /internal/v1/status` (origin-scoped queue diagnostics and capabilities), plus job/result lookup and
delivery ack/retry under `/internal/v1/jobs/...`. RGM drives recovery against those endpoints when
`rgm.orchestration.recovery.enabled=true`.

Admin RGM diagnostics: `GET /api/v1/admin/collectors` (node health + active attempt summaries). Hang
repair for expired ACTIVE fixtures: `POST /api/v1/admin/collectors/hang-repair?dryRun=true` (default
dry-run; pass `requestIds` for fixtures; `dryRun=false` applies idempotent cancel/block).

## Fail-closed default

Recovery is **fail-closed**: when `rgm.orchestration.recovery.enabled` is unset or `false`, monitor /
reconcile / eligibility beans are absent and no recovery tick runs. Production and sample deploy configs
**must** set `enabled: true` (see `deploy/rgm-runtime.example.yml`). Explicit `enabled: false` remains
supported for tests and local stacks that intentionally omit recovery.

## Configuration

```yaml
rgm:
  orchestration:
    recovery:
      enabled: true
      stalled-after: 25m
      node-interval: 30s
      failure-threshold: 3
```

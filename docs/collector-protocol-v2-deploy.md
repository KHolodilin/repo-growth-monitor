# Collector protocol v2 deploy notes

`CollectorProtocol.VERSION` is **2**. Typed observation fields replace opaque GitHub JSON
previously carried in `Snapshot.metadata`.

## Incompatible with v1

- RGM and Collector nodes must roll together (or Collector first, then RGM that only accepts v2).
- In-flight v1 jobs / result deliveries fail closed with `UNSUPPORTED_VERSION` / validation errors.
- Collector **in-memory observation checkpoints** from v1 jobs are not reused: restart Collector
  processes (or let checkpoints expire with the job) so assigned work re-reads GitHub into typed
  observations.

## Do not wipe the product database

Historical traffic/stats/search/topics/events rows remain valid. Only the collector↔RGM wire and
ephemeral Collector checkpoints change. No truncate/drop of product tables is required or
authorized for this cutover.

## Operator checklist

1. Deploy Collector build that advertises `schemaVersion: 2` on `/internal/v1/status`.
2. Deploy RGM that submits `JobRequest.schemaVersion = 2` and applies typed snapshots only.
3. Restart Collector runtimes so memory checkpoints clear.
4. Confirm node readiness (`schemaVersion == 2`, accepting/execution flags as configured).
5. Re-queue any failed in-flight assignments after the roll; do not replay v1 result payloads.

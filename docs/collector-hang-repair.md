# Collector hang repair

Repair expired `ACTIVE` collection requests that no longer have live in-flight attempts (deadline
passed or work cancelled while the request shell stayed open).

## Admin API

`POST /api/v1/admin/collectors/hang-repair`

| Param | Default | Meaning |
| --- | --- | --- |
| `dryRun` | `true` | Report candidates only; no mutation |
| `requestIds` | (omit) | Optional fixture request public UUIDs; omit for a bounded scan |
| `stalledAfter` | `25m` | Progress freshness window aligned with recovery policy |
| `limit` | `100` | Cap scanned rows (max 500) |

Apply with `dryRun=false`. The operation cancels open attempts/tasks, blocks dispatch with
`HANG_REPAIR`, and cancels the request. It is idempotent on already-cancelled rows.

## Fixture proof

1. Seed an `ACTIVE` request whose attempts are past `deadline_at` (or have no live work).
2. `POST .../hang-repair?dryRun=true&requestIds=<public-id>` → `count >= 1`.
3. `POST .../hang-repair?dryRun=false&requestIds=<public-id>` → `repaired >= 1`.
4. Repeat apply → `repaired` may be 0; request stays cancelled.

Production incident response uses the same endpoint with scanned candidates after dry-run review.
Do not hard-code production request ids in automation.

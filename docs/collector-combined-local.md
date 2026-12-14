# Local split RGM / Collector runtime

| Service | Image / role |
|---|---|
| `repo-growth-monitor` | Product UI/API, planner, orchestration (`collector.runtime.enabled=false`) |
| `collector` | Standalone `github-collector` boot JAR (in-memory queue; `Dockerfile.collector`) |

They talk over the Compose network with service tokens. Host port `8080` is RGM. Collector HTTP stays internal.
PostgreSQL holds **only** the product database (`repogrowth`). There is no collector database.

## Start

```sh
python deploy/prepare-combined-local.py
docker compose -f docker-compose.yml --env-file tmp/env.combined-local.secrets.env up -d --build
python deploy/bootstrap-combined-local.py
```

`prepare-combined-local.py` writes vault/orchestration JSON into `tmp/env.combined-local.secrets.env`
(`RGM_SPRING_APPLICATION_JSON` / `COLLECTOR_SPRING_APPLICATION_JSON`). Compose passes those as
`SPRING_APPLICATION_JSON` — no `docker-compose.override.yml` file mounts.
Pretty-printed copies under `deploy/tmp/*-runtime.local.yml` remain for inspection only
(see `deploy/collector-runtime.example.yml`).
`stop_grace_period: 30s` matches Spring `server.shutdown=graceful` / `spring.lifecycle.timeout-per-shutdown-phase`.

## Smoke

1. `docker compose ps` shows postgres, repo-growth-monitor, collector.
2. RGM on `http://localhost:8080`.
3. Collector readiness: `http://collector:8081/actuator/health` from the Compose network.
4. Admin collect: RGM dispatch → collector accept → GitHub → callback → RGM receipt.

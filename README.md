# Repo Growth Monitor

[![CI](https://github.com/KHolodilin/repo-growth-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/KHolodilin/repo-growth-monitor/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/KHolodilin/repo-growth-monitor/branch/main/graph/badge.svg)](https://codecov.io/gh/KHolodilin/repo-growth-monitor)
[![Release](https://img.shields.io/github/v/release/KHolodilin/repo-growth-monitor)](https://github.com/KHolodilin/repo-growth-monitor/releases/latest)
[![Release workflow](https://img.shields.io/github/actions/workflow/status/KHolodilin/repo-growth-monitor/release.yml?label=release)](https://github.com/KHolodilin/repo-growth-monitor/actions/workflows/release.yml)
[![GHCR](https://img.shields.io/badge/GHCR-ghcr.io%2Fkholodilin%2Frepo--growth--monitor-blue)](https://github.com/KHolodilin/repo-growth-monitor/pkgs/container/repo-growth-monitor)
[![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)](https://github.com/KHolodilin/repo-growth-monitor/releases/latest)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)](https://openjdk.org)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org)
[![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)](https://react.dev)
[![TypeScript](https://img.shields.io/badge/TypeScript-7-3178C6?logo=typescript&logoColor=white)](https://www.typescriptlang.org)

Track and understand how your GitHub repositories grow over time.

**Repo Growth Monitor** is a self-hosted analytics platform that brings together repository traffic, stars, forks, search rankings, referral sources, and community activity in one dashboard.

Discover where your visitors come from, how people find your projects on GitHub, and which activities contribute to their growth. Use historical data to identify trends, measure visibility, and make informed decisions about promoting your open-source projects.

<p align="center">
  <img src="docs/hero.gif" alt="Tour of Repo Growth Monitor: portfolio, repositories, traffic, stats, search rank, topics, and growth events" width="960">
</p>

## Key Features

**Understand how your GitHub repositories grow — and what drives that growth.**

Repo Growth Monitor brings GitHub analytics into one self-hosted dashboard, helping you track visibility, discover trends, and make better decisions about growing your open-source projects.

- **📊 Repository Analytics** — Track stars, forks, watchers, and repository activity over time.
- **📈 Traffic Insights** — Analyze views, unique visitors, clones, referral sources, and popular content.
- **🔎 GitHub Search Rankings** — Monitor where your repositories appear in GitHub search results and how their positions change.
- **🏷️ Topic Analytics** — Explore GitHub topics and understand your repository's visibility in relevant niches.
- **🚀 Growth Events** — Connect repository growth with issues, pull requests, and community contributions.
- **📁 Portfolio Dashboard** — Monitor multiple repositories in one place and compare their performance.
- **🔒 Self-Hosted & Private** — Run everything locally with Docker Compose. Your historical analytics stay in your own PostgreSQL database.

**No external analytics service. No subscription. Your data, your infrastructure.**

## Quick start

A git clone, Java, and Node are not required. The first start creates an empty database.

### 1. Download a compose file and start

PowerShell:

```powershell
Invoke-WebRequest -Uri https://github.com/KHolodilin/repo-growth-monitor/releases/latest/download/docker-compose.yml -OutFile docker-compose.yml
Invoke-WebRequest -Uri https://github.com/KHolodilin/repo-growth-monitor/releases/latest/download/env.example -OutFile env.example
Copy-Item env.example .env
# set GITHUB_TOKEN — see "Create a GitHub token" below
# set POSTGRES_PASSWORD
docker compose up -d
```

bash:

```bash
curl -fsSL -o docker-compose.yml https://github.com/KHolodilin/repo-growth-monitor/releases/latest/download/docker-compose.yml
curl -fsSL -o env.example https://github.com/KHolodilin/repo-growth-monitor/releases/latest/download/env.example
cp env.example .env
# set GITHUB_TOKEN — see "Create a GitHub token" below
# set POSTGRES_PASSWORD
docker compose up -d
```

From a clone, the same files live in `deploy/`:

```bash
cp deploy/.env.example .env
# set GITHUB_TOKEN and POSTGRES_PASSWORD
docker compose -f deploy/docker-compose.yml up -d
```

Open http://localhost:8080

1. Open **Repositories** and enable tracking.
2. Click **Collect now**, or wait for the planner window (`06:00–18:00` UTC by default).
3. View the **Dashboard** and repository details.

Stop with `docker compose down`. Data stays in the `pgdata` volume. Wipe everything with
`docker compose down -v`.

To upgrade, replace `docker-compose.yml` with the file from a newer Release and run
`docker compose up -d` again. Migrations apply on startup.

### 2. Create a GitHub token

Use a [Fine-grained personal access token](https://github.com/settings/personal-access-tokens/new).
A classic PAT is not required.

1. Open [GitHub → Settings → Developer settings → Fine-grained tokens](https://github.com/settings/personal-access-tokens).
2. Click **Generate new token**.
3. Set a name and an expiration.
4. **Resource owner**: your user, or the organization that owns the repositories.
   An organization must allow fine-grained tokens in its settings.
5. **Repository access**: **Only select repositories** and pick the ones you will track,
   or **All repositories** if you want the Repositories page to list everything the token can see.
6. Under **Repository permissions**, set:

   | Permission | Access | Why |
   |---|---|---|
   | **Metadata** | Read | Required by GitHub for every fine-grained token. Often selected automatically. |
   | **Contents** | Read | Repository files, README, and releases. |
   | **Administration** | Read | GitHub Traffic: views, clones, referrers, popular paths. Without this the rest of the app works, but traffic stays empty. |
   | **Issues** | Read | Growth Events from issues. |
   | **Pull requests** | Read | Growth Events from pull requests. |

   Leave every other permission at **No access**. Account permissions stay empty.
7. Generate the token and paste it into `.env` as `GITHUB_TOKEN`. The value starts with `github_pat_`.
   GitHub shows it once.

The token is never stored in PostgreSQL and never returned by the API. Do not commit `.env`.

## Local development

### VPS / Caddy deploy pack (recommended)

See [`deploy/README.md`](deploy/README.md). Without a domain:

```bash
cd deploy
cp .env.example .env
# set GITHUB_TOKEN, POSTGRES_PASSWORD, POSTGRES_RUNTIME_PASSWORD
docker compose -f docker-compose.yml -f docker-compose.local.yml -f docker-compose.build.yml up -d --build
```

Open **http://localhost/** (Caddy). App port `8080` is not published; Actuator is `127.0.0.1:8081`.

### Production-like stack (build from source, host :8080)

Uses a Fine-grained PAT and a separate Postgres volume `pgdata_18`. This is the
contributor quick path (not the Caddy pack): `docker compose up -d --build` builds `Dockerfile` on the machine.
Release 0.4.1 publishes the same image as `ghcr.io/kholodilin/repo-growth-monitor:0.4.1`.

The image is three stages:

1. `node:26-alpine` installs the frontend and runs `npm run build`.
2. `maven:3.9-eclipse-temurin-26` compiles the backend for Java 25 and packs `frontend/dist` into the jar.
3. `eclipse-temurin:25-jre-alpine` runs that jar. The final image has no Node and no JDK.

```bash
cp .env.example .env
# set GITHUB_TOKEN — see "Create a GitHub token" above
python deploy/prepare-combined-local.py
docker compose up -d --build
# once RGM has started (local MOCK authentication only):
python deploy/bootstrap-combined-local.py
docker compose up -d --force-recreate repo-growth-monitor collector
```

Open http://localhost:8080. The stack runs separate `repo-growth-monitor` and `collector` containers
(same image, production-like roles). See [local split runtime](docs/collector-combined-local.md).
Stop with `docker compose down`.

### Mock stack (WireMock + test database)

No live GitHub token — WireMock stands in for GitHub (collector sidecar path). Isolated Postgres volume
`pgdata_mock_18`, database `repogrowth_mock`. Product compose does not set `GITHUB_API_BASE_URL`.

Fixtures include legacy `acme/*` plus deterministic owner **`northstar`** (10 repos, 30 days of
traffic/clones for period/chart regression). Manifest: `wiremock/northstar-fixture-manifest.json`.
WireMock serves GitHub; the `demo-seed` module JAR oneshot (plus `RGM_MOCK_SEED_DEMO=true` for vault/owner-admin) seeds Postgres so the public
owners directory and charts are non-empty without waiting for collect. Mock enables the credential
vault with a dummy token, sets `RGM_MOCK_ADMIN_OWNER=northstar` so Account menu Badges/Repositories
open `/admin/owners/northstar/...`, and turns on `rgm.orchestration` plus a `collector` sidecar that
calls WireMock (`GITHUB_API_BASE_URL=http://github-mock:8080`) so Admin **Collect now** / **Refresh**
work on `:8082` without a live GitHub token. Auto planner stays **off**
(`COLLECTION_PLANNER_ENABLED=false`) so the always-open mock window does not flood WireMock.

```bash
docker compose -f docker-compose.mock.yml up -d --build
```

- App: http://localhost:8082 (expect **northstar** on the public owners homepage)
- WireMock: http://localhost:8081/__admin
- Collector: internal Compose service (RGM dispatches over HTTP on the mock network)
- Test Postgres: `localhost:5433` (user/password `postgres`, db `repogrowth_mock`)

Planner window is always open. Stop with `docker compose -f docker-compose.mock.yml down`.

### Backend and frontend without Docker

Backend (Java 25, Maven):

```bash
cd backend
# PostgreSQL on localhost:5432, database repogrowth
GITHUB_TOKEN=... mvn spring-boot:run
```

Frontend (Node 26):

```bash
cd frontend
npm install
npm run dev
```

Vite proxies `/api` to `http://localhost:8080`.

## Configuration

| Variable | Description |
|---|---|
| `GITHUB_TOKEN` | Fine-grained PAT for local vault bootstrap / collector credentials. See [Create a GitHub token](#2-create-a-github-token). Product has no GitHub API base URL setting; collector uses `GITHUB_API_BASE_URL` / `collector.execution.api-base-url`. |
| `POSTGRES_PASSWORD` | Required by the downloadable Compose file. Used by Postgres and the app. |
| `SPRING_DATASOURCE_URL` | JDBC URL (set automatically in Compose). |
| `APP_TIMEZONE` | Timezone for `business_date` and the planner window. Default `UTC`. |
| `COLLECTION_PLANNER_FROM` / `TO` | Strict planning window. Default `06:00`–`18:00`. |
| `COLLECTION_WORKERS` | Parallel collection workers. Default `4`. |
| `SEARCH_WORKERS` | Search worker pool. Default `1`. |

Tokens enter the product only through the credential vault Admin APIs (or local bootstrap). Never returned by REST.

## API

- OpenAPI UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- Prometheus (optional scrape): http://localhost:8080/actuator/prometheus

## Collector module development

Shared parent `pom.xml` has no hard-wired reactor: profiles select modules. Default `-Pfull` builds `collector-contracts`, `github-collector` and `backend` (`mvn -B package`). Collector-only: `mvn -B -Pcollector,!full package`. Backend-only: `mvn -B -Pbackend,!full package` (or `mvn -B -pl backend -am test` from a full checkout).

The same image supports product and collector roles. Contributor Compose runs them as two containers with a shared PostgreSQL instance (product + collector databases). See [collector architecture](docs/collector-architecture.md) and [local split runtime](docs/collector-combined-local.md). The `web-only` profile remains a transitional single-process guard; prefer the split Compose topology for local work that should match production.

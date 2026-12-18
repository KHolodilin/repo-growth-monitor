import { expect, type APIRequestContext, type Page } from "@playwright/test";
import { execSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const repoRoot = path.resolve(__dirname, "../../..");

export const wiremockBase = process.env.E2E_WIREMOCK_URL ?? "http://localhost:8081";
export const composeFile =
  process.env.E2E_COMPOSE_FILE ?? path.join(repoRoot, "docker-compose.mock.yml");

export type RepoRow = {
  id: number;
  name: string;
  fullName?: string;
  owner: { id: number; login: string };
  trackingEnabled?: boolean;
};

export type CollectionTaskRow = {
  jobId?: string;
  type?: string;
  taskType?: string;
  state?: string;
  status?: string;
};

export type CollectionRequestStatus = {
  requestId?: string;
  state: string;
  businessDate?: string;
  tasks?: CollectionTaskRow[];
};

export type CollectionStatusPayload = {
  lastSyncAt: string | null;
  repositories: Array<{
    id: number;
    fullName: string;
    collectionStatus: string | null;
    jobs: Array<{ jobType: string; status: string; errorMessage?: string | null }>;
  }>;
};

export type TrafficHistoryPayload = {
  lastCollection?: {
    id: number;
    businessDate: string;
    status: string;
    jobs: Array<{ jobType: string; status: string; errorMessage?: string | null }>;
  } | null;
};

const E2E_MAPPING_PREFIX = "e2e-issue276-";

export async function mockGitHubLogin(
  page: Page,
  login = "admin",
  password = login,
): Promise<void> {
  await page.goto("/login");
  await page.getByRole("link", { name: /sign in with github/i }).click();
  await page.waitForURL(/\/mock\/github\/login\/oauth\/authorize/);
  await page.getByLabel(/username or email/i).fill(login);
  await page.getByLabel(/^password$/i).fill(password);
  await page.getByRole("button", { name: /^sign in$/i }).click();
  await page.waitForURL((url) => !url.pathname.includes("/mock/github"));
}

export async function csrfHeaders(page: Page): Promise<Record<string, string>> {
  const token = await page.evaluate(() => {
    const match = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/);
    return match ? decodeURIComponent(match[1]) : "";
  });
  return token ? { "X-XSRF-TOKEN": token } : {};
}

export async function listNorthstarRepos(request: APIRequestContext): Promise<RepoRow[]> {
  const res = await request.get("/api/v1/admin/repositories");
  expect(res.ok(), `admin repositories failed: ${res.status()}`).toBeTruthy();
  const rows = (await res.json()) as RepoRow[];
  return rows
    .filter((row) => row.owner.login.toLowerCase() === "northstar")
    .sort((a, b) => a.name.localeCompare(b.name));
}

export async function listOrbitRepos(request: APIRequestContext): Promise<RepoRow[]> {
  const res = await request.get("/api/v1/admin/repositories");
  expect(res.ok(), `admin repositories failed: ${res.status()}`).toBeTruthy();
  const rows = (await res.json()) as RepoRow[];
  return rows.filter((row) => row.owner.login.toLowerCase() === "orbit");
}

export async function collectRepository(
  page: Page,
  request: APIRequestContext,
  repositoryId: number,
  idempotencyKey: string,
): Promise<{ requestId: string; raw: unknown }> {
  const headers = {
    ...(await csrfHeaders(page)),
    "Content-Type": "application/json",
    "Idempotency-Key": idempotencyKey,
  };
  const res = await request.post(`/api/v1/repositories/${repositoryId}/collections`, { headers });
  expect(
    res.ok(),
    `collect failed for ${repositoryId}: ${res.status()} ${await res.text()}`,
  ).toBeTruthy();
  const body = (await res.json()) as { requestId: string };
  expect(body.requestId).toBeTruthy();
  return { requestId: body.requestId, raw: body };
}

export async function fetchCollectionRequest(
  request: APIRequestContext,
  requestId: string,
): Promise<CollectionRequestStatus> {
  const res = await request.get(`/api/v1/collection-requests/${requestId}`);
  expect(res.ok(), `collection-request ${requestId}: ${res.status()}`).toBeTruthy();
  return (await res.json()) as CollectionRequestStatus;
}

export async function fetchCollectionStatus(
  request: APIRequestContext,
  ownerLogin?: string,
): Promise<CollectionStatusPayload> {
  const url = ownerLogin
    ? `/api/v1/collection-status?owner=${encodeURIComponent(ownerLogin)}`
    : "/api/v1/collection-status";
  const res = await request.get(url);
  expect(res.ok(), `collection-status failed: ${res.status()}`).toBeTruthy();
  return (await res.json()) as CollectionStatusPayload;
}

export async function fetchTrafficHistory(
  request: APIRequestContext,
  repositoryId: number,
): Promise<TrafficHistoryPayload> {
  const res = await request.get(
    `/api/v1/repositories/${repositoryId}/traffic-history?period=7d`,
  );
  expect(res.ok(), `traffic-history ${repositoryId}: ${res.status()}`).toBeTruthy();
  return (await res.json()) as TrafficHistoryPayload;
}

export function taskType(task: CollectionTaskRow): string {
  return task.type ?? task.taskType ?? "";
}

export function taskState(task: CollectionTaskRow): string {
  return task.state ?? task.status ?? "";
}

export async function waitForRequestTasks(
  request: APIRequestContext,
  requestId: string,
  predicate: (tasks: CollectionTaskRow[]) => boolean,
  options?: { timeoutMs?: number; intervalMs?: number },
): Promise<CollectionRequestStatus> {
  const timeoutMs = options?.timeoutMs ?? 240_000;
  const intervalMs = options?.intervalMs ?? 1_500;
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    const status = await fetchCollectionRequest(request, requestId);
    const tasks = status.tasks ?? [];
    if (predicate(tasks)) {
      return status;
    }
    await new Promise((resolve) => setTimeout(resolve, intervalMs));
  }
  const last = await fetchCollectionRequest(request, requestId);
  throw new Error(
    `Timed out on request ${requestId}; last tasks=${JSON.stringify(last.tasks ?? [])}`,
  );
}

export async function waitForReposTerminal(
  request: APIRequestContext,
  repositoryIds: number[],
  options?: { timeoutMs?: number },
): Promise<void> {
  const timeoutMs = options?.timeoutMs ?? 360_000;
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    const status = await fetchCollectionStatus(request, "northstar");
    const byId = new Map(status.repositories.map((row) => [row.id, row]));
    const allSettled = repositoryIds.every((id) => {
      const row = byId.get(id);
      if (!row?.collectionStatus) {
        return false;
      }
      return !["RUNNING", "PLANNED", "WAITING"].includes(row.collectionStatus);
    });
    if (allSettled) {
      return;
    }
    await new Promise((resolve) => setTimeout(resolve, 2_000));
  }
  throw new Error(`Timed out waiting for repositories ${repositoryIds.join(",")} to settle`);
}

export async function registerWireMockMapping(
  name: string,
  mapping: Record<string, unknown>,
): Promise<string> {
  const body = {
    ...mapping,
    metadata: { name: `${E2E_MAPPING_PREFIX}${name}` },
  };
  const res = await fetch(`${wiremockBase}/__admin/mappings`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  const raw = await res.text();
  expect(res.ok, `wiremock mapping ${name}: ${res.status} ${raw}`).toBeTruthy();
  const created = (raw ? JSON.parse(raw) : {}) as { id?: string; uuid?: string };
  return created.id ?? created.uuid ?? "";
}

export async function removeIssue276WireMockMappings(): Promise<void> {
  const listRes = await fetch(`${wiremockBase}/__admin/mappings`);
  if (!listRes.ok) {
    return;
  }
  const body = (await listRes.json()) as {
    mappings?: Array<{ id?: string; uuid?: string; metadata?: { name?: string } }>;
  };
  for (const mapping of body.mappings ?? []) {
    const tag = mapping.metadata?.name ?? "";
    if (!tag.startsWith(E2E_MAPPING_PREFIX)) {
      continue;
    }
    const id = mapping.id ?? mapping.uuid;
    if (!id) {
      continue;
    }
    await fetch(`${wiremockBase}/__admin/mappings/${id}`, { method: "DELETE" });
  }
}

export async function wiremockRequestCount(
  matcher: Record<string, unknown>,
): Promise<number> {
  const res = await fetch(`${wiremockBase}/__admin/requests/count`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(matcher),
  });
  expect(res.ok).toBeTruthy();
  const body = (await res.json()) as { count: number };
  return body.count;
}

export function dockerAvailable(): boolean {
  try {
    execSync("docker info", { stdio: "ignore" });
    return true;
  } catch {
    return false;
  }
}

/**
 * Stand helper: clear in-flight work and shift today's northstar request dates so a new
 * Collect creates a fresh ACTIVE shell (CollectJoin will not coalesce onto a finished
 * same-day request). Safe no-op when Docker is unavailable.
 */
export function resetNorthstarCollectDayForE2E(): void {
  if (!dockerAvailable()) {
    return;
  }
  const sql = [
    "UPDATE collection_request SET state='CANCELLED', completed_at=COALESCE(completed_at, clock_timestamp()) WHERE state='ACTIVE';",
    "UPDATE collection_task SET state='CANCELLED', completed_at=COALESCE(completed_at, clock_timestamp()) WHERE state IN ('READY','ACCEPTED','RUNNING','RETRY');",
    "UPDATE collection_request SET business_date = business_date - INTERVAL '1 day' WHERE business_date = CURRENT_DATE AND repository_id IN (SELECT r.id FROM repository r JOIN github_owner o ON o.id=r.owner_id WHERE lower(o.login)='northstar');",
    // E01 search 403s can ban the shared mock-github identity; clear so later suites are not stranded.
    "TRUNCATE github_request_permit, github_budget_receipt, github_budget RESTART IDENTITY CASCADE;",
  ].join(" ");
  execSync(
    `docker exec -i repo-growth-mock-postgres-1 psql -U postgres -d repogrowth_mock -v ON_ERROR_STOP=1`,
    { stdio: ["pipe", "pipe", "pipe"], cwd: repoRoot, input: sql },
  );
}

export function restartCollectorContainer(): void {
  // Prefer the stand override file when present so the same image/network is reused.
  const standOverride = path.join(repoRoot, "tmp/docker-compose.mock.stand-images.yml");
  const files = fs.existsSync(standOverride)
    ? `-f "${composeFile}" -f "${standOverride}"`
    : `-f "${composeFile}"`;
  execSync(`docker compose ${files} restart collector`, {
    stdio: "pipe",
    cwd: repoRoot,
  });
}

export async function waitForCollectorHealthy(timeoutMs = 120_000): Promise<void> {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    try {
      const res = await fetch("http://localhost:8082/api/v1/collection-status");
      if (res.ok) {
        return;
      }
    } catch {
      // stack still restarting
    }
    await new Promise((resolve) => setTimeout(resolve, 2_000));
  }
  throw new Error("Timed out waiting for app after collector restart");
}

export const NORTHSTAR_E01_REPO_NAMES = [
  "pulse-board",
  "signal-router",
  "lake-ingest",
  "edge-cache",
  "schema-forge",
  "fleet-agent",
  "chart-kit",
  "rank-engine",
  "audit-ledger",
  "trust-vault",
] as const;
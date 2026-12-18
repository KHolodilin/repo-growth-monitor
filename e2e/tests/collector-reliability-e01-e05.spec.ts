import { expect, test } from "@playwright/test";
import {
  NORTHSTAR_E01_REPO_NAMES,
  collectRepository,
  dockerAvailable,
  fetchCollectionRequest,
  fetchCollectionStatus,
  fetchTrafficHistory,
  listNorthstarRepos,
  listOrbitRepos,
  mockGitHubLogin,
  registerWireMockMapping,
  removeIssue276WireMockMappings,
  restartCollectorContainer,
  resetNorthstarCollectDayForE2E,
  taskState,
  taskType,
  waitForCollectorHealthy,
  waitForReposTerminal,
  waitForRequestTasks,
  wiremockRequestCount,
  csrfHeaders,
} from "./support/collector-reliability-helpers";

test.describe.configure({ mode: "serial" });

test.describe("Issue 276 collector reliability E01–E05", () => {
  test.beforeAll(() => {
    resetNorthstarCollectDayForE2E();
  });

  test.afterEach(async () => {
    await removeIssue276WireMockMappings();
  });

  test("E01 — base metrics before search quota; auto-finishes after cooldown", async ({
    page,
  }) => {
    test.setTimeout(600_000);
    await mockGitHubLogin(page, "admin");
    const api = page.request;

    await registerWireMockMapping("e01-search-throttle", {
      priority: 1,
      request: { method: "GET", urlPath: "/search/repositories" },
      response: {
        // Primary search exhaustion (remaining=0): search/SHARED_SEARCH cooldown only.
        // A bare 403+Retry-After is a secondary identity ban and freezes core jobs too.
        status: 403,
        headers: {
          "Retry-After": "45",
          "X-RateLimit-Remaining": "0",
          "X-RateLimit-Reset": String(Math.floor(Date.now() / 1000) + 45),
          "Content-Type": "application/json",
        },
        jsonBody: { message: "e2e search limited" },
      },
    });

    const repos = await listNorthstarRepos(api);
    const targets = NORTHSTAR_E01_REPO_NAMES.map((name) => {
      const row = repos.find((repo) => repo.name === name);
      expect(row, `missing northstar repo ${name}`).toBeTruthy();
      return row!;
    });

    // Unique keys: a prior E01 run must not replay a finished request via idempotency.
    const e01Nonce = Date.now();
    const sample = targets[0]!;
    const { requestId: sampleId } = await collectRepository(
      page,
      api,
      sample.id,
      `e2e-e01-collect-${sample.id}-${e01Nonce}`,
    );
    await waitForRequestTasks(
      api,
      sampleId,
      (tasks) => {
        const statsOk = tasks.some(
          (task) =>
            ["STATS", "LANGUAGES"].includes(taskType(task)) &&
            ["SUCCEEDED", "SUCCESS"].includes(taskState(task)),
        );
        const searchOpen = tasks.some(
          (task) =>
            ["SEARCH_QUERY", "TOPIC_WATCH"].includes(taskType(task)) &&
            !["SUCCEEDED", "SUCCESS", "FAILED", "CANCELLED"].includes(taskState(task)),
        );
        return statsOk && searchOpen;
      },
      { timeoutMs: 180_000, intervalMs: 500 },
    );

    const statusMid = await fetchCollectionStatus(api, "northstar");
    const sampleRepo = statusMid.repositories.find((row) => row.id === sample.id);
    expect(sampleRepo?.collectionStatus).toMatch(/RUNNING|WAITING|PLANNED/);
    expect(
      (sampleRepo?.jobs ?? []).some((job) =>
        ["SUCCESS", "SUCCEEDED"].includes(job.status),
      ),
    ).toBeTruthy();
    expect(
      (sampleRepo?.jobs ?? []).some((job) =>
        ["SEARCH_QUERY", "TOPIC_WATCH"].includes(job.jobType),
      ),
    ).toBeTruthy();

    await page.goto("/northstar");
    await expect(page.getByText(/Collected \d+ of \d+/)).toBeVisible({ timeout: 60_000 });

    // Lift the search throttle before queuing siblings so core work is not stranded
    // behind a long shared Retry-After window.
    await removeIssue276WireMockMappings();

    const requestIds: string[] = [sampleId];
    for (const repo of targets.slice(1)) {
      const { requestId } = await collectRepository(
        page,
        api,
        repo.id,
        `e2e-e01-collect-${repo.id}-${e01Nonce}`,
      );
      requestIds.push(requestId);
    }

    await waitForReposTerminal(
      api,
      targets.map((repo) => repo.id),
      { timeoutMs: 420_000 },
    );

    const finalStatus = await fetchCollectionRequest(api, sampleId);
    expect(finalStatus.state).not.toBe("ACTIVE");
    expect(
      (finalStatus.tasks ?? []).some((task) =>
        ["SEARCH_QUERY", "TOPIC_WATCH"].includes(taskType(task)),
      ),
    ).toBeTruthy();
  });

  test("E02 — collector restart mid-collect; no zombie run or duplicate snapshot", async ({
    page,
  }) => {
    test.skip(!dockerAvailable(), "Docker required to restart collector container");
    test.setTimeout(420_000);

    await mockGitHubLogin(page, "admin");
    const api = page.request;
    const repos = await listNorthstarRepos(api);
    const names = ["pulse-board", "signal-router", "lake-ingest"] as const;
    const targets = names.map((name) => repos.find((repo) => repo.name === name)!);
    expect(targets.every(Boolean)).toBeTruthy();

    const runBefore = await Promise.all(
      targets.map((repo) => fetchTrafficHistory(api, repo.id)),
    );
    const priorRunIds = runBefore.map((body) => body.lastCollection?.id ?? null);

    const e02Nonce = Date.now();
    for (const repo of targets) {
      await collectRepository(page, api, repo.id, `e2e-e02-start-${repo.id}-${e02Nonce}`);
    }

    await expect
      .poll(
        async () => {
          const status = await fetchCollectionStatus(api, "northstar");
          return status.repositories.filter(
            (row) =>
              targets.some((target) => target.id === row.id) &&
              ["RUNNING", "WAITING", "PLANNED"].includes(row.collectionStatus ?? ""),
          ).length;
        },
        { timeout: 120_000 },
      )
      .toBeGreaterThan(0);

    restartCollectorContainer();
    await waitForCollectorHealthy();

    for (const repo of targets) {
      await collectRepository(page, api, repo.id, `e2e-e02-after-restart-${repo.id}-${Date.now()}`);
    }

    await waitForReposTerminal(
      api,
      targets.map((repo) => repo.id),
      { timeoutMs: 300_000 },
    );

    for (let index = 0; index < targets.length; index++) {
      const repo = targets[index]!;
      const history = await fetchTrafficHistory(api, repo.id);
      const run = history.lastCollection;
      expect(run, `missing lastCollection for ${repo.name}`).toBeTruthy();
      if (priorRunIds[index] != null && run!.status === "SUCCESS") {
        expect(run!.id).toBe(priorRunIds[index]);
      }
      expect(["SUCCESS", "PARTIAL"]).toContain(run!.status);
    }

    const active = await fetchCollectionStatus(api, "northstar");
    for (const repo of targets) {
      const row = active.repositories.find((entry) => entry.id === repo.id);
      expect(row?.collectionStatus).not.toMatch(/RUNNING|WAITING|PLANNED/);
    }
  });

  test("E03 — traffic refusal and topic failure surface partial result after reload", async ({
    page,
  }) => {
    test.setTimeout(360_000);
    // Use a northstar repo not exercised by E01/E02 so CollectJoin does not skip search/topic tasks.
    const e03Repo =
      "long-named-northstar-primary-leaderboard-fixture-repository-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    await registerWireMockMapping("e03-traffic-forbidden", {
      priority: 1,
      request: {
        method: "GET",
        urlPath: `/repos/northstar/${e03Repo}/traffic/views`,
      },
      response: {
        status: 403,
        headers: { "Content-Type": "application/json" },
        jsonBody: { message: "Traffic metrics are not available for this token" },
      },
    });
    await registerWireMockMapping("e03-topic-search-failure", {
      priority: 1,
      request: {
        method: "GET",
        urlPath: "/search/repositories",
        queryParameters: { q: { contains: "topic:" } },
      },
      response: {
        status: 422,
        headers: { "Content-Type": "application/json" },
        jsonBody: { message: "Validation Failed", errors: [{ code: "invalid" }] },
      },
    });

    await mockGitHubLogin(page, "admin");
    const api = page.request;
    const repos = await listNorthstarRepos(api);
    const target = repos.find((repo) => repo.name === e03Repo);
    expect(target).toBeTruthy();

    const { requestId } = await collectRepository(
      page,
      api,
      target!.id,
      `e2e-e03-long-${Date.now()}`,
    );

    await waitForReposTerminal(api, [target!.id], { timeoutMs: 300_000 });

    const history = await fetchTrafficHistory(api, target!.id);
    expect(history.lastCollection?.status).toBe("PARTIAL");
    const failedTraffic = history.lastCollection?.jobs.find(
      (job) => job.jobType === "TRAFFIC" && job.status === "FAILED",
    );
    expect(failedTraffic?.errorMessage ?? "").toMatch(
      /not available|403|forbidden|rejected the assigned collection/i,
    );

    const finalRequest = await fetchCollectionRequest(api, requestId);
    expect(finalRequest.state).not.toBe("ACTIVE");
    const failedTopic = (finalRequest.tasks ?? []).find(
      (task) =>
        taskType(task) === "TOPIC_WATCH" &&
        ["FAILED", "FAILURE"].includes(taskState(task)),
    );
    expect(failedTopic, "expected a failed TOPIC_WATCH on the collection request").toBeTruthy();
    const topicMessage = JSON.stringify(failedTopic);
    expect(topicMessage).not.toMatch(/ghp_|mock-collector|Bearer /i);

    await page.goto(`/northstar/${e03Repo}/traffic/history`);
    await expect(page.getByText(/partial|failed|not available/i).first()).toBeVisible({
      timeout: 60_000,
    });
    await page.reload();
    await expect(page.getByText(/partial|failed|not available/i).first()).toBeVisible({
      timeout: 60_000,
    });
  });

  test("E04 — two clients on shared catalog do not leak foreign collection state", async ({
    browser,
  }) => {
    test.setTimeout(240_000);

    const adminContext = await browser.newContext();
    const outsiderContext = await browser.newContext();
    const adminPage = await adminContext.newPage();
    const outsiderPage = await outsiderContext.newPage();

    await mockGitHubLogin(adminPage, "admin");
    await mockGitHubLogin(outsiderPage, "admin2");

    const adminApi = adminPage.request;
    const outsiderApi = outsiderPage.request;

    const outsiderOwners = await outsiderApi.get("/api/v1/me/admin-owners");
    expect(outsiderOwners.ok()).toBeTruthy();
    const owners = (await outsiderOwners.json()) as Array<{ login: string }>;
    expect(owners.map((owner) => owner.login.toLowerCase())).toContain("orbit");
    expect(owners.map((owner) => owner.login.toLowerCase())).not.toContain("northstar");

    // admin2 owns orbit; admin (northstar) must not see orbit in admin repositories.
    const orbitRepos = await listOrbitRepos(outsiderApi);
    const beacon = orbitRepos.find((repo) => repo.name === "beacon");
    expect(beacon, "orbit/beacon fixture").toBeTruthy();
    const adminOrbitViaAdmin = await listOrbitRepos(adminApi);
    expect(adminOrbitViaAdmin).toEqual([]);

    const northstarRepo = (await listNorthstarRepos(adminApi))[0]!;
    const northstarCollect = await collectRepository(
      adminPage,
      adminApi,
      northstarRepo.id,
      `e2e-e04-northstar-${Date.now()}`,
    );
    const sharedRepoAttempt = await outsiderApi.post(
      `/api/v1/repositories/${northstarRepo.id}/collections`,
      {
        headers: {
          ...(await csrfHeaders(outsiderPage)),
          "Idempotency-Key": `e2e-e04-same-repo-${Date.now()}`,
        },
      },
    );
    expect(sharedRepoAttempt.status()).not.toBe(201);

    const outsiderCollectAttempt = await outsiderApi.post(
      `/api/v1/repositories/${beacon!.id}/collections`,
      {
        headers: {
          ...(await csrfHeaders(outsiderPage)),
          "Idempotency-Key": `e2e-e04-orbit-${Date.now()}`,
        },
      },
    );
    expect(outsiderCollectAttempt.status()).toBe(201);
    const outsiderRequest = (await outsiderCollectAttempt.json()) as { requestId: string };

    await outsiderApi
      .get(`/api/v1/collection-requests/${northstarCollect.requestId}`)
      .then((res) => expect(res.status()).toBe(404));

    await adminApi
      .get(`/api/v1/collection-requests/${outsiderRequest.requestId}`)
      .then((res) => expect(res.status()).toBe(404));

    const outsiderStatus = await fetchCollectionStatus(outsiderApi, "orbit");
    expect(outsiderStatus.repositories.map((row) => row.fullName.toLowerCase())).toEqual(
      expect.arrayContaining([`orbit/${beacon!.name}`.toLowerCase()]),
    );
    expect(
      outsiderStatus.repositories.some((row) => row.fullName.toLowerCase().startsWith("northstar/")),
    ).toBeFalsy();

    const adminOrbitStatus = await fetchCollectionStatus(adminApi, "orbit");
    expect(adminOrbitStatus.repositories).toEqual([]);

    await adminContext.close();
    await outsiderContext.close();
  });

  test("E05 — idempotent manual slot, fresh business-date collect, bad PAT not masked", async ({
    page,
  }) => {
    test.setTimeout(420_000);

    await mockGitHubLogin(page, "admin");
    const api = page.request;
    const repos = await listNorthstarRepos(api);
    const pulse = repos.find((repo) => repo.name === "pulse-board");
    const signal = repos.find((repo) => repo.name === "signal-router");
    expect(pulse && signal).toBeTruthy();

    const manualKey = `e2e-e05-manual-slot`;
    const first = await collectRepository(page, api, pulse!.id, manualKey);
    const replay = await collectRepository(page, api, pulse!.id, manualKey);
    expect(replay.requestId).toBe(first.requestId);

    const mid = await fetchCollectionRequest(api, first.requestId);
    const taskCount = (mid.tasks ?? []).length;
    const replayAgain = await collectRepository(page, api, pulse!.id, manualKey);
    expect(replayAgain.requestId).toBe(first.requestId);
    const afterReplay = await fetchCollectionRequest(api, first.requestId);
    expect((afterReplay.tasks ?? []).length).toBe(taskCount);

    await collectRepository(page, api, signal!.id, `e2e-e05-second-repo-${Date.now()}`);
    await waitForReposTerminal(api, [pulse!.id, signal!.id], { timeoutMs: 300_000 });

    const statsHitsPulse = await wiremockRequestCount({
      method: "GET",
      urlPath: "/repos/northstar/pulse-board",
    });
    const statsHitsSignal = await wiremockRequestCount({
      method: "GET",
      urlPath: "/repos/northstar/signal-router",
    });
    expect(statsHitsPulse).toBeGreaterThan(0);
    expect(statsHitsSignal).toBeGreaterThan(0);

    const historyBefore = await fetchTrafficHistory(api, pulse!.id);
    const businessDate = historyBefore.lastCollection?.businessDate;
    expect(businessDate).toBeTruthy();

    const fresh = await collectRepository(page, api, pulse!.id, `e2e-e05-new-day-${Date.now()}`);
    expect(fresh.requestId).not.toBe(first.requestId);
    await waitForReposTerminal(api, [pulse!.id], { timeoutMs: 240_000 });
    const freshRequest = await fetchCollectionRequest(api, fresh.requestId);
    const historyAfter = await fetchTrafficHistory(api, pulse!.id);
    expect(freshRequest.businessDate).toBeTruthy();
    expect(historyAfter.lastCollection?.businessDate).toBe(freshRequest.businessDate);

    await mockGitHubLogin(page, "admin2");
    const headers = await csrfHeaders(page);
    const connRes = await page.request.get("/api/v1/admin/owners/orbit/github-access");
    expect(connRes.ok()).toBeTruthy();
    const conn = (await connRes.json()) as {
      configured: boolean;
      credential?: { version: number };
    };
    const badToken = "ghp_e2e_invalid_orbit_token";
    // Register the 401 stub immediately before the check so it cannot be wiped by earlier
    // collects/restarts, and so afterEach cleanup cannot race a late in-flight check.
    await registerWireMockMapping("e05-bad-pat", {
      priority: 1,
      request: {
        method: "GET",
        urlPath: "/user/repos",
        headers: { Authorization: { contains: badToken } },
      },
      response: {
        status: 401,
        headers: { "Content-Type": "application/json" },
        jsonBody: { message: "Bad credentials" },
      },
    });
    if (conn.configured && conn.credential) {
      const tokenRes = await page.request.put("/api/v1/admin/owners/orbit/github-access/token", {
        headers: { ...headers, "Content-Type": "application/json" },
        data: { token: badToken, expectedVersion: conn.credential.version },
      });
      expect(tokenRes.ok(), await tokenRes.text()).toBeTruthy();
    } else {
      const tokenRes = await page.request.post("/api/v1/admin/owners/orbit/github-access/token", {
        headers: { ...headers, "Content-Type": "application/json" },
        data: { token: badToken },
      });
      expect(tokenRes.ok(), await tokenRes.text()).toBeTruthy();
    }

    const checkStart = await page.request.post(
      "/api/v1/admin/owners/orbit/github-access/checks",
      { headers },
    );
    expect(checkStart.ok(), await checkStart.text()).toBeTruthy();
    const { checkId } = (await checkStart.json()) as { checkId: string };

    const started = Date.now();
    let terminal: { state: string; summary: string | null } | null = null;
    while (Date.now() - started < 180_000) {
      const res = await page.request.get(
        `/api/v1/admin/owners/orbit/github-access/checks/${checkId}`,
      );
      expect(res.ok()).toBeTruthy();
      const body = (await res.json()) as { state: string; summary: string | null };
      // PENDING/CHECKING are in-flight; do not treat PENDING as terminal.
      if (!["NOT_CHECKED", "PENDING", "CHECKING"].includes(body.state)) {
        terminal = body;
        break;
      }
      await new Promise((resolve) => setTimeout(resolve, 1_500));
    }
    expect(terminal?.state).toMatch(/FAILED|TOKEN_REJECTED|PARTIAL|PARTIAL_ACCESS/);
    expect(terminal?.summary ?? "").not.toMatch(/mock-collector|service bot|rgm/i);
  });
});
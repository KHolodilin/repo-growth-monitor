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
        status: 403,
        headers: { "Retry-After": "4", "Content-Type": "application/json" },
        jsonBody: { message: "e2e search limited" },
      },
    });

    const repos = await listNorthstarRepos(api);
    const targets = NORTHSTAR_E01_REPO_NAMES.map((name) => {
      const row = repos.find((repo) => repo.name === name);
      expect(row, `missing northstar repo ${name}`).toBeTruthy();
      return row!;
    });

    const requestIds: string[] = [];
    for (const repo of targets) {
      const { requestId } = await collectRepository(
        page,
        api,
        repo.id,
        `e2e-e01-collect-${repo.id}`,
      );
      requestIds.push(requestId);
    }

    const sampleId = requestIds[0]!;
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
      { timeoutMs: 300_000 },
    );

    const statusMid = await fetchCollectionStatus(api, "northstar");
    const sampleRepo = statusMid.repositories.find((row) => row.id === targets[0]!.id);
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

    await removeIssue276WireMockMappings();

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

    for (const repo of targets) {
      await collectRepository(page, api, repo.id, `e2e-e02-start-${repo.id}`);
    }

    await expect
      .poll(
        async () => {
          const status = await fetchCollectionStatus(api, "northstar");
          return status.repositories.filter(
            (row) =>
              targets.some((target) => target.id === row.id) &&
              row.collectionStatus === "RUNNING",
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
      expect(["SUCCESS", "PARTIAL", "FAILED"]).toContain(run!.status);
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
    await registerWireMockMapping("e03-traffic-forbidden", {
      priority: 1,
      request: { method: "GET", urlPath: "/repos/northstar/pulse-board/traffic/views" },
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
        queryParameters: { q: { contains: "topic:observability" } },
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
    const pulse = repos.find((repo) => repo.name === "pulse-board");
    expect(pulse).toBeTruthy();

    const { requestId } = await collectRepository(
      page,
      api,
      pulse!.id,
      `e2e-e03-pulse-${Date.now()}`,
    );

    await waitForReposTerminal(api, [pulse!.id], { timeoutMs: 300_000 });

    const history = await fetchTrafficHistory(api, pulse!.id);
    expect(history.lastCollection?.status).toBe("PARTIAL");
    const failedTraffic = history.lastCollection?.jobs.find(
      (job) => job.jobType === "TRAFFIC" && job.status === "FAILED",
    );
    expect(failedTraffic?.errorMessage ?? "").toMatch(/not available|403|forbidden/i);
    const failedTopic = history.lastCollection?.jobs.find(
      (job) => job.jobType === "TOPIC_WATCH" && job.status === "FAILED",
    );
    expect(failedTopic?.errorMessage).toBeTruthy();
    expect(failedTopic?.errorMessage ?? "").not.toMatch(/ghp_|mock-collector|Bearer /i);

    const finalRequest = await fetchCollectionRequest(api, requestId);
    expect(finalRequest.state).not.toBe("ACTIVE");

    await page.goto("/northstar/pulse-board/traffic/history");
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

    const orbitRepos = await listOrbitRepos(adminApi);
    const beacon = orbitRepos.find((repo) => repo.name === "beacon");
    expect(beacon, "orbit/beacon fixture").toBeTruthy();

    const outsiderOwners = await outsiderApi.get("/api/v1/me/admin-owners");
    expect(outsiderOwners.ok()).toBeTruthy();
    const owners = (await outsiderOwners.json()) as Array<{ login: string }>;
    expect(owners.map((owner) => owner.login.toLowerCase())).toContain("orbit");
    expect(owners.map((owner) => owner.login.toLowerCase())).not.toContain("northstar");

    const northstarCollect = await collectRepository(
      adminPage,
      adminApi,
      (await listNorthstarRepos(adminApi))[0]!.id,
      `e2e-e04-northstar-${Date.now()}`,
    );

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

    await registerWireMockMapping("e05-bad-pat", {
      priority: 1,
      request: {
        method: "GET",
        urlPath: "/user/repos",
        headers: { Authorization: { contains: "ghp_e2e_invalid_orbit_token" } },
      },
      response: {
        status: 401,
        headers: { "Content-Type": "application/json" },
        jsonBody: { message: "Bad credentials" },
      },
    });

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

    await collectRepository(page, api, pulse!.id, `e2e-e05-new-day-${Date.now()}`);
    await waitForReposTerminal(api, [pulse!.id], { timeoutMs: 240_000 });
    const historyAfter = await fetchTrafficHistory(api, pulse!.id);
    expect(historyAfter.lastCollection?.businessDate).toBe(businessDate);
    expect(historyAfter.lastCollection?.id).toBeTruthy();

    await mockGitHubLogin(page, "admin2");
    const headers = await csrfHeaders(page);
    const connRes = await page.request.get("/api/v1/admin/owners/orbit/github-access");
    expect(connRes.ok()).toBeTruthy();
    const conn = (await connRes.json()) as {
      configured: boolean;
      credential?: { version: number };
    };
    const badToken = "ghp_e2e_invalid_orbit_token";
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
    while (Date.now() - started < 120_000) {
      const res = await page.request.get(
        `/api/v1/admin/owners/orbit/github-access/checks/${checkId}`,
      );
      expect(res.ok()).toBeTruthy();
      const body = (await res.json()) as { state: string; summary: string | null };
      if (!["NOT_CHECKED", "CHECKING"].includes(body.state)) {
        terminal = body;
        break;
      }
      await new Promise((resolve) => setTimeout(resolve, 1_500));
    }
    expect(terminal?.state).toMatch(/FAILED|TOKEN_REJECTED|PARTIAL_ACCESS/);
    expect(terminal?.summary ?? "").not.toMatch(/mock-collector|service bot|rgm/i);
  });
});
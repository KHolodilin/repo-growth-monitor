import { describe, expect, it } from "vitest";
import {
  collectButtonLabel,
  collectionInProgress,
  headerProgress,
  rowsForCollectTarget,
  type ProgressRow,
} from "./collectProgress";

const repo = (patch: Partial<ProgressRow> = {}): ProgressRow => ({
  id: 13,
  fullName: "KHolodilin/repo",
  collectionStatus: "SUCCESS",
  jobs: [],
  ...patch,
});

describe("collect progress", () => {
  it("filters only the explicit scope, never falling back to the whole seed", () => {
    const rows = [
      repo({ id: 1, fullName: "northstar/a" }),
      repo({ id: 2, fullName: "quasar/b" }),
      repo({ id: 3, fullName: "atlas-01/core" }),
    ];
    const assigned = ["northstar", "quasar"];
    expect(rowsForCollectTarget(rows, { kind: "owner", login: "northstar" }, null)).toEqual([
      rows[0],
    ]);
    expect(
      rowsForCollectTarget(rows, { kind: "repository", fullName: "QUASAR/b" }, assigned),
    ).toEqual([rows[1]]);
    expect(rowsForCollectTarget(rows, { kind: "repository-id", id: 2 }, assigned)).toEqual([
      rows[1],
    ]);
    expect(rowsForCollectTarget(rows, { kind: "repository-id", id: 3 }, assigned)).toEqual([]);
    expect(rowsForCollectTarget(rows, null, assigned)).toEqual([]);
    expect(rowsForCollectTarget(rows, { kind: "home" }, null)).toEqual([]);
    expect(rowsForCollectTarget(rows, { kind: "home" }, assigned)).toEqual(rows.slice(0, 2));
  });

  it("names the header button by scope", () => {
    expect(collectButtonLabel(4, true)).toBe("Collect this repository");
    expect(collectButtonLabel(0, false)).toBe("Select repositories first");
    expect(collectButtonLabel(null, false)).toBe("Collect repositories");
    expect(collectButtonLabel(1, false)).toBe("Collect 1 repository");
    expect(collectButtonLabel(4, false)).toBe("Collect 4 repositories");
  });

  it("recognizes an in-progress collection", () => {
    expect(collectionInProgress(null)).toBe(false);
    expect(collectionInProgress(undefined)).toBe(false);
    expect(collectionInProgress("SUCCESS")).toBe(false);
    expect(collectionInProgress("PARTIAL")).toBe(false);
    expect(collectionInProgress("RUNNING")).toBe(true);
    expect(collectionInProgress("PLANNED")).toBe(true);
    expect(collectionInProgress("WAITING")).toBe(true);
  });

  it("counts finished repositories and keeps zero until a run is visible", () => {
    const rows = [
      repo({ collectionStatus: "SUCCESS" }),
      repo({ id: 8, fullName: "KHolodilin/other", collectionStatus: "PLANNED" }),
      repo({
        id: 9,
        fullName: "KHolodilin/third",
        collectionStatus: "RUNNING",
        jobs: [{ jobType: "TRAFFIC", status: "FAILED", errorMessage: "  rate limit  " }],
      }),
      repo({ id: 10, fullName: "KHolodilin/fourth", collectionStatus: null }),
    ];
    expect(headerProgress({ repositoryId: null, rows, watching: false })).toBe(
      "Collected 1 of 4. rate limit",
    );
    expect(
      headerProgress({
        repositoryId: null,
        rows: [
          repo({ collectionStatus: "PARTIAL" }),
          repo({ id: 8, fullName: "KHolodilin/other", collectionStatus: "RUNNING" }),
        ],
        watching: false,
      }),
    ).toBe("Collected 0 of 2. 1 partial");
    expect(
      headerProgress({
        repositoryId: null,
        rows: [
          repo({ collectionStatus: "WAITING" }),
          repo({ id: 8, fullName: "KHolodilin/other", collectionStatus: "RUNNING" }),
          repo({ id: 9, fullName: "KHolodilin/third", collectionStatus: "PARTIAL" }),
        ],
        watching: false,
      }),
    ).toBe("Collected 0 of 3. 1 waiting");
    expect(
      headerProgress({
        repositoryId: null,
        rows: [
          repo({ collectionStatus: "WAITING" }),
          repo({ id: 8, fullName: "KHolodilin/other", collectionStatus: "WAITING" }),
          repo({ id: 9, fullName: "KHolodilin/third", collectionStatus: "SUCCESS" }),
        ],
        watching: false,
      }),
    ).toBe("Collected 1 of 3. 2 waiting");
    expect(
      headerProgress({
        repositoryId: null,
        rows: rows.map((row) => ({ ...row, collectionStatus: "SUCCESS" })),
        watching: true,
      }),
    ).toBe("Collected 0 of 4");
    expect(headerProgress({ repositoryId: null, rows: [], watching: true })).toBeNull();
    expect(headerProgress({ repositoryId: null, rows, watching: false })).not.toBeNull();
    expect(
      headerProgress({
        repositoryId: null,
        rows: [repo()],
        watching: false,
      }),
    ).toBeNull();
    expect(
      headerProgress({
        repositoryId: null,
        rows: [
          repo({ collectionStatus: "RUNNING", jobs: [{ jobType: "TRAFFIC", status: "FAILED" }] }),
        ],
        watching: false,
      }),
    ).toBe("Collected 0 of 1");
  });

  it("names the repository and each job on its pages", () => {
    const row = repo({
      collectionStatus: "RUNNING",
      jobs: [
        { jobType: "TRAFFIC", status: "SUCCESS" },
        { jobType: "REFERRERS", status: "RUNNING" },
        { jobType: "POPULAR_PATHS", status: "RETRY" },
        { jobType: "REPOSITORY_STATS", status: "FAILED", errorMessage: "missing" },
        { jobType: "GROWTH_EVENTS", status: "FAILED", errorMessage: "  " },
        { jobType: "OTHER", status: "PLANNED" },
        { jobType: "CUSTOM", status: "SUCCESS" },
      ],
    });
    expect(headerProgress({ repositoryId: 13, rows: [row], watching: false })).toBe(
      "Collecting KHolodilin/repo: Traffic done, Referrers running, Popular Paths running, Repository Stats failed: missing, Growth Events failed, CUSTOM done",
    );
    expect(
      headerProgress({
        repositoryId: 13,
        rows: [
          repo({
            collectionStatus: "RUNNING",
            jobs: [
              { jobType: "TRAFFIC", status: "SUCCESS" },
              ...Array.from({ length: 10 }, () => ({ jobType: "SEARCH_QUERY", status: "SUCCESS" })),
              ...Array.from({ length: 5 }, () => ({ jobType: "SEARCH_QUERY", status: "RUNNING" })),
              ...Array.from({ length: 10 }, () => ({ jobType: "TOPIC_WATCH", status: "SUCCESS" })),
              ...Array.from({ length: 20 }, () => ({ jobType: "TOPIC_WATCH", status: "PLANNED" })),
              { jobType: "TOPIC_WATCH", status: "FAILED", errorMessage: "rate limit" },
            ],
          }),
        ],
        watching: false,
      }),
    ).toBe(
      "Collecting KHolodilin/repo: Traffic done, Search 10/15, Topics 10/31 failed: rate limit",
    );
    expect(
      headerProgress({
        repositoryId: 13,
        rows: [repo({ collectionStatus: "RUNNING", jobs: [] })],
        watching: false,
      }),
    ).toBe("Collecting KHolodilin/repo");
    expect(headerProgress({ repositoryId: 13, rows: [repo()], watching: true })).toBe(
      "Collecting KHolodilin/repo",
    );
    expect(headerProgress({ repositoryId: 99, rows: [row], watching: true })).toBe(
      "Collecting this repository",
    );
    expect(headerProgress({ repositoryId: 99, rows: [row], watching: false })).toBeNull();
    expect(
      headerProgress({
        repositoryId: 13,
        rows: [
          repo({ jobs: [{ jobType: "REFERRERS", status: "FAILED", errorMessage: "rate limit" }] }),
        ],
        watching: false,
      }),
    ).toBe("Referrers failed: rate limit");
    expect(
      headerProgress({
        repositoryId: 13,
        rows: [
          repo({
            jobs: [
              {
                jobType: "GROWTH_EVENTS",
                status: "FAILED",
                errorMessage: "Invalid GitHub search query",
              },
            ],
          }),
        ],
        watching: false,
      }),
    ).toBe("Growth Events failed: Could not load issues");
    expect(
      headerProgress({
        repositoryId: 13,
        rows: [
          repo({
            jobs: [
              {
                jobType: "GROWTH_EVENTS",
                status: "FAILED",
                errorMessage: "Could not load issues (Validation Failed)",
              },
            ],
          }),
        ],
        watching: false,
      }),
    ).toBe("Growth Events failed: Could not load issues (Validation Failed)");
    expect(headerProgress({ repositoryId: 13, rows: [repo()], watching: false })).toBeNull();
  });
});

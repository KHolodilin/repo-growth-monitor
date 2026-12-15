export const JOB_LABELS: Record<string, string> = {
  TRAFFIC: "Traffic",
  REFERRERS: "Referrers",
  POPULAR_PATHS: "Popular Paths",
  REPOSITORY_STATS: "Repository Stats",
  STATS: "Repository Stats",
  GROWTH_EVENTS: "Growth Events",
  LANGUAGES: "Languages",
  SEARCH_QUERY: "Search",
  TOPIC_WATCH: "Topics",
  DISCOVER_REPOSITORIES: "Discover",
};

export type ProgressJob = {
  jobType: string;
  status: string;
  errorMessage?: string | null;
};

export type ProgressRow = {
  id: number;
  fullName: string;
  collectionStatus: string | null;
  jobs: ProgressJob[];
};

export function collectionInProgress(status: string | null | undefined): boolean {
  return status === "RUNNING" || status === "PLANNED" || status === "WAITING";
}

/** Finished success only — PARTIAL / FAILED are terminal but not "Collected". */
export function collectionSucceeded(status: string | null | undefined): boolean {
  return status === "SUCCESS";
}

export type CollectScope =
  | { kind: "home" }
  | { kind: "owner"; login: string }
  | { kind: "repository"; fullName: string }
  | { kind: "repository-id"; id: number };

export const REPOSITORY_TRACKING_CHANGED = "repository-tracking-changed";

/** Unset scope is not a batch target; only the homepage spans all manageable owners. */
export function rowsForCollectTarget(
  rows: ProgressRow[],
  scope: CollectScope | null,
  manageableOwners: string[] | null,
): ProgressRow[] {
  if (!scope) return [];
  if (scope.kind === "owner") {
    const prefix = `${scope.login.toLowerCase()}/`;
    return rows.filter((row) => row.fullName.toLowerCase().startsWith(prefix));
  }
  if (scope.kind === "repository") {
    const fullName = scope.fullName.toLowerCase();
    return rows.filter((row) => row.fullName.toLowerCase() === fullName);
  }
  const prefixes = (manageableOwners ?? []).map((login) => `${login.toLowerCase()}/`);
  return rows.filter((row) => {
    const name = row.fullName.toLowerCase();
    return (
      (scope.kind === "home" || row.id === scope.id) &&
      prefixes.some((prefix) => name.startsWith(prefix))
    );
  });
}

export function collectButtonLabel(trackedCount: number | null, repositoryScope: boolean): string {
  if (repositoryScope) {
    return "Collect this repository";
  }
  if (trackedCount === 0) {
    return "Select repositories first";
  }
  if (trackedCount == null) {
    return "Collect repositories";
  }
  return `Collect ${trackedCount} ${trackedCount === 1 ? "repository" : "repositories"}`;
}

export function headerProgress(options: {
  repositoryId: number | null;
  rows: ProgressRow[];
  watching: boolean;
}): string | null {
  if (options.repositoryId != null) {
    return repositoryLine(
      options.rows.find((row) => row.id === options.repositoryId),
      options.watching,
    );
  }
  return portfolioLine(options.rows, options.watching);
}

function repositoryLine(row: ProgressRow | undefined, watching: boolean): string | null {
  if (!row) {
    return watching ? "Collecting this repository" : null;
  }
  const active = collectionInProgress(row.collectionStatus);
  if (watching && !active) {
    return `Collecting ${row.fullName}`;
  }
  const phrases = jobPhrases(row.jobs);
  if (active) {
    return phrases.length > 0
      ? `Collecting ${row.fullName}: ${phrases.map((phrase) => phrase.text).join(", ")}`
      : `Collecting ${row.fullName}`;
  }
  const failed = phrases.filter((phrase) => phrase.failed);
  if (failed.length === 0) {
    return null;
  }
  return failed.map((phrase) => phrase.text).join(", ");
}

function portfolioLine(rows: ProgressRow[], watching: boolean): string | null {
  if (rows.length === 0) {
    return null;
  }
  const active = rows.some((row) => collectionInProgress(row.collectionStatus));
  if (!watching && !active) {
    return null;
  }
  // While a run is visible, count only SUCCESS as collected — never PARTIAL/FAILED.
  // When watching after completion (no active rows), keep the counter at zero.
  const done = active
    ? rows.filter((row) => collectionSucceeded(row.collectionStatus)).length
    : 0;
  const partial = active
    ? rows.filter((row) => row.collectionStatus === "PARTIAL").length
    : 0;
  const base = `Collected ${done} of ${rows.length}`;
  if (!active) {
    return base;
  }
  const waiting = rows.filter((row) => row.collectionStatus === "WAITING").length;
  const failedJob = rows
    .filter((row) => collectionInProgress(row.collectionStatus))
    .flatMap((row) => row.jobs)
    .find(
      (job) => job.status === "FAILED" && collectionFailureReason(job.errorMessage, job.jobType),
    );
  const reason = failedJob
    ? collectionFailureReason(failedJob.errorMessage, failedJob.jobType)
    : null;
  if (reason) {
    return `${base}. ${reason}`;
  }
  if (waiting > 0) {
    return `${base}. ${waiting} waiting`;
  }
  if (partial > 0) {
    return `${base}. ${partial} partial`;
  }
  return base;
}

/** Stored on collection jobs when any GitHub 422 was labeled as a search failure. */
export const MISLABELED_SEARCH_ERROR = "Invalid GitHub search query";

export const GROWTH_ACTIVITY_FAILURE = "Could not load issues";

export function collectionFailureReason(
  message: string | null | undefined,
  jobType?: string,
): string | null {
  const reason = message?.trim();
  if (reason === MISLABELED_SEARCH_ERROR && jobType === "GROWTH_EVENTS") {
    return GROWTH_ACTIVITY_FAILURE;
  }
  if (!reason || reason === MISLABELED_SEARCH_ERROR) {
    return null;
  }
  return reason;
}

function jobPhrases(jobs: ProgressJob[]): { text: string; failed: boolean }[] {
  const order: string[] = [];
  const byType = new Map<string, ProgressJob[]>();
  for (const job of jobs) {
    if (!byType.has(job.jobType)) {
      order.push(job.jobType);
      byType.set(job.jobType, []);
    }
    byType.get(job.jobType)!.push(job);
  }
  return order.flatMap((jobType) => phraseForType(jobType, byType.get(jobType) ?? []));
}

/** One line per task family: singles keep done/running/failed; multiples use done/total. */
function phraseForType(jobType: string, jobs: ProgressJob[]): { text: string; failed: boolean }[] {
  const label = JOB_LABELS[jobType] ?? jobType;
  const visible = jobs.filter(
    (job) =>
      job.status === "SUCCESS" ||
      job.status === "RUNNING" ||
      job.status === "RETRY" ||
      job.status === "FAILED",
  );
  if (visible.length === 0) {
    return [];
  }
  if (jobs.length === 1) {
    const job = jobs[0];
    if (job.status === "SUCCESS") {
      return [{ text: `${label} done`, failed: false }];
    }
    if (job.status === "RUNNING" || job.status === "RETRY") {
      return [{ text: `${label} running`, failed: false }];
    }
    if (job.status === "FAILED") {
      const reason = collectionFailureReason(job.errorMessage, job.jobType);
      return [{ text: reason ? `${label} failed: ${reason}` : `${label} failed`, failed: true }];
    }
    return [];
  }
  const done = jobs.filter((job) => job.status === "SUCCESS").length;
  const failed = jobs.filter((job) => job.status === "FAILED");
  const text = `${label} ${done}/${jobs.length}`;
  if (failed.length === 0) {
    return [{ text, failed: false }];
  }
  const reason = collectionFailureReason(failed[0].errorMessage, jobType);
  return [{ text: reason ? `${text} failed: ${reason}` : `${text} failed`, failed: true }];
}

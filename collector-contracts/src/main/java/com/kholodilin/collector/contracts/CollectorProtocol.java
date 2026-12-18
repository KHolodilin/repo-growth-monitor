package com.kholodilin.collector.contracts;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Shared wire contract between RGM (product) and Collector.
 *
 * <p>Values here travel over HTTP/JSON only. They are not product DB rows, Spring beans, or places
 * to put GitHub tokens / encryption keys. Bump {@link #VERSION} when the meaning of a field changes
 * in a breaking way.
 */
public final class CollectorProtocol {
  /**
   * Current schema version accepted by both sides.
   *
   * <p>Version 2 replaces opaque GitHub JSON smuggled through {@code Snapshot} metadata with typed
   * observation records. Nodes and in-flight jobs on version 1 are incompatible.
   */
  public static final int VERSION = 2;

  private CollectorProtocol() {}

  /**
   * What kind of GitHub work this job asks Collector to do. RGM chooses the type; Collector never
   * invents work on its own.
   */
  public enum TaskType {
    /** Stars, forks, watchers, contributors and related repository facts for one day. */
    STATS,
    /** Views/visitors and clones/unique cloners traffic windows. */
    TRAFFIC,
    /** Top traffic referrers (sources). */
    REFERRERS,
    /** Top popular content paths. */
    POPULAR_PATHS,
    /** Repository activity signals used to detect growth events. */
    GROWTH_EVENTS,
    /**
     * Language → byte breakdown for one repository ({@code GET /repos/{owner}/{repo}/languages}).
     */
    LANGUAGES,
    /** Rank the tracked repository inside a saved search query. */
    SEARCH_QUERY,
    /** Rank the tracked repository inside a topic watch. */
    TOPIC_WATCH,
    /** Discover repositories visible to the credential scope (refresh board). */
    DISCOVER_REPOSITORIES,
    /**
     * Verify an owner-scoped Fine-grained PAT without importing repositories or changing credential
     * bindings. Auth + owner-repo visibility + traffic probe.
     */
    CHECK_GITHUB_ACCESS
  }

  /**
   * Typed outcome of {@link TaskType#CHECK_GITHUB_ACCESS}. Product maps this into owner check
   * state; never carries secrets or raw GitHub payloads.
   *
   * @param outcome machine code: {@code SUCCESS}, {@code NO_REPOS}, {@code TOKEN_REJECTED}, {@code
   *     PARTIAL}, {@code RATE_LIMITED}, {@code UNAVAILABLE}
   * @param summary short English message for the UI
   * @param reposChecked how many owner-connected repos were probed for traffic
   * @param trafficOk how many of those probes succeeded
   * @param authenticated whether GitHub accepted the token for identity
   */
  public record AccessCheckObservation(
      String outcome, String summary, int reposChecked, int trafficOk, boolean authenticated) {
    public AccessCheckObservation {
      text(outcome, "outcome");
      text(summary, "summary");
      if (reposChecked < 0 || trafficOk < 0)
        throw new IllegalArgumentException("counts must not be negative");
      if (trafficOk > reposChecked)
        throw new IllegalArgumentException("trafficOk cannot exceed reposChecked");
    }
  }

  /** Lifecycle of one Collector attempt for an assigned job. */
  public enum JobState {
    /** Collector took the job and will run it. */
    ACCEPTED,
    /** Work is in progress. */
    RUNNING,
    /** Temporary failure; Collector will try again later. */
    RETRY,
    /** Finished successfully; a snapshot was produced. */
    SUCCEEDED,
    /** Finished with a terminal failure; no successful snapshot. */
    FAILED,
    /** Cancelled before a terminal result (for example definition deleted). */
    CANCELLED;

    /**
     * Terminal outcomes: no further execution on this attempt. {@link #SUCCEEDED}, {@link #FAILED}
     * and {@link #CANCELLED} only.
     */
    public boolean isTerminal() {
      return this == SUCCEEDED || this == FAILED || this == CANCELLED;
    }
  }

  /** Stable machine-readable failure reasons on the wire. */
  public enum ErrorCode {
    /** Payload failed validation or required fields are missing. */
    INVALID_REQUEST,
    /** {@code schemaVersion} is not supported by this node. */
    UNSUPPORTED_VERSION,
    /** Same idempotency key was reused with a different body. */
    IDEMPOTENCY_CONFLICT,
    /** Caller failed service / node authentication. */
    AUTHENTICATION_FAILED,
    /** Authenticated, but not allowed to do this action. */
    PERMISSION_DENIED,
    /** GitHub or upstream rate limit blocked the call. */
    RATE_LIMITED,
    /** Repository, query target or related GitHub resource was not found. */
    SOURCE_NOT_FOUND,
    /** Upstream was temporarily unreachable or returned a soft outage. */
    SOURCE_UNAVAILABLE,
    /** Job deadline passed before a terminal result. */
    DEADLINE_EXCEEDED,
    /** Unexpected error inside Collector. */
    INTERNAL_ERROR
  }

  /** Named numeric metrics that may appear in a {@link Snapshot}. */
  public enum Metric {
    STARS,
    FORKS,
    WATCHERS,
    CONTRIBUTORS
  }

  /**
   * GitHub repository this job is about.
   *
   * @param githubId numeric GitHub repository id as a decimal string (not {@code owner/name})
   * @param owner GitHub login of the owner
   * @param name repository name without owner prefix
   */
  public record RepositoryTarget(String githubId, String owner, String name) {
    public RepositoryTarget {
      text(githubId, "githubId");
      text(owner, "owner");
      text(name, "name");
      if (!githubId.matches("[1-9][0-9]*"))
        throw new IllegalArgumentException("githubId must be a positive decimal string");
    }
  }

  /**
   * Frozen search/topic parameters for one job.
   *
   * <p>RGM sends these already resolved. Collector must not look up watches/queries itself. Use
   * {@link #repository()} for repository-scoped tasks that need no search settings.
   *
   * @param query GitHub search query text ({@link TaskType#SEARCH_QUERY})
   * @param topic topic name ({@link TaskType#TOPIC_WATCH})
   * @param language optional language filter for topic watches
   * @param resultLimit how many top results to keep (1..100), or {@code null} when unused
   * @param sort GitHub search sort (for example {@code stars}); blank/null means Best Match
   * @param order {@code asc} or {@code desc} when sort is set
   * @param publicOnly when {@code true}, treat the result as public-scope verified only if all rows
   *     are public
   * @param previouslyInTop when {@code true}, the last comparable success placed the tracked repo
   *     inside the requested top; when {@code false}, history shows it was absent or outside the
   *     limit; when {@code null}, history is unknown (old protocol) and confirmation stays
   *     conservative
   */
  public record Parameters(
      String query,
      String topic,
      String language,
      Integer resultLimit,
      String sort,
      String order,
      boolean publicOnly,
      Boolean previouslyInTop) {
    /** Same as the full constructor with {@code publicOnly=false} and unknown history. */
    public Parameters(
        String query,
        String topic,
        String language,
        Integer resultLimit,
        String sort,
        String order) {
      this(query, topic, language, resultLimit, sort, order, false, null);
    }

    /** Same as the full constructor with unknown previous-in-top history. */
    public Parameters(
        String query,
        String topic,
        String language,
        Integer resultLimit,
        String sort,
        String order,
        boolean publicOnly) {
      this(query, topic, language, resultLimit, sort, order, publicOnly, null);
    }

    public Parameters {
      if (resultLimit != null && (resultLimit < 1 || resultLimit > 100))
        throw new IllegalArgumentException("resultLimit must be 1..100");
      if (order != null && !List.of("asc", "desc").contains(order))
        throw new IllegalArgumentException("order must be asc or desc");
    }

    /**
     * Empty parameters for STATS / TRAFFIC / REFERRERS / PATHS / GROWTH_EVENTS / LANGUAGES /
     * DISCOVER. {@code knownPublic=false} leaves visibility UNKNOWN for source selection.
     */
    public static Parameters repository() {
      return repository(false);
    }

    /**
     * Repository-task parameters. When {@code knownPublic} is true, Collector may use public bot /
     * anonymous REST for eligible operations (TZ §5).
     */
    public static Parameters repository(boolean knownPublic) {
      return new Parameters(null, null, null, null, null, null, knownPublic, null);
    }
  }

  /**
   * One language and its observed source size in bytes from GitHub {@code /languages}.
   *
   * @param language language name as returned by GitHub
   * @param bytes non-negative byte count
   */
  public record LanguageBytes(String language, long bytes) {
    public LanguageBytes {
      text(language, "language");
      if (bytes < 0) throw new IllegalArgumentException("bytes must not be negative");
    }
  }

  /**
   * Successful language breakdown for one attempt.
   *
   * <p>{@code null} on {@link Snapshot#languages()} means the observation was not collected. An
   * empty {@link #entries()} list is a successful empty repository (no language bytes).
   *
   * @param entries language rows; may be empty
   */
  public record LanguageBytesObservation(List<LanguageBytes> entries) {
    public LanguageBytesObservation {
      entries = entries == null ? List.of() : List.copyOf(entries);
      Set<String> seen = new HashSet<>();
      for (LanguageBytes row : entries) {
        Objects.requireNonNull(row, "language entry");
        if (!seen.add(row.language())) {
          throw new IllegalArgumentException("duplicate language: " + row.language());
        }
      }
    }

    public static LanguageBytesObservation empty() {
      return new LanguageBytesObservation(List.of());
    }

    public boolean isEmpty() {
      return entries.isEmpty();
    }
  }

  /**
   * Non-secret handle that tells RGM which vault binding Collector may resolve for this job. The
   * actual GitHub token is never put on {@link JobRequest}; Collector asks for a {@link
   * CredentialLease} later.
   *
   * @param context authorization context UUID issued when the repository was bound to a credential
   * @param credentialRef stable vault ref (for example {@code github-main})
   */
  public record AuthorizationScope(String context, String credentialRef) {
    public AuthorizationScope {
      text(context, "authorization context");
      text(credentialRef, "credentialRef");
    }
  }

  /**
   * RGM → Collector: “please run this concrete attempt”.
   *
   * <p>One {@code attemptId} is one try. Retries get a new attempt while keeping the same logical
   * {@code jobId}.
   *
   * @param schemaVersion must equal {@link #VERSION}
   * @param requestId product collection request that spawned this work
   * @param jobId durable product task / job id
   * @param attemptId this specific attempt (also used as HTTP idempotency key)
   * @param type work kind
   * @param repository target repository; {@code null} for {@link TaskType#DISCOVER_REPOSITORIES}
   *     and {@link TaskType#CHECK_GITHUB_ACCESS} when no seed repository is required
   * @param businessDate calendar day the snapshot belongs to
   * @param configurationRevision hash/revision of the frozen configuration used for this job
   * @param parameters search/topic settings or {@link Parameters#repository()}; for {@link
   *     TaskType#CHECK_GITHUB_ACCESS}, {@code query} carries the resource-owner login
   * @param destinationRef where Collector should deliver the result (RGM destination)
   * @param deadlineAt stop trying after this instant
   * @param authorization vault scope for credential resolve; may be {@code null} only for legacy
   *     jobs, never for {@link TaskType#DISCOVER_REPOSITORIES} or {@link
   *     TaskType#CHECK_GITHUB_ACCESS}
   */
  public record JobRequest(
      int schemaVersion,
      UUID requestId,
      UUID jobId,
      UUID attemptId,
      TaskType type,
      RepositoryTarget repository,
      LocalDate businessDate,
      long configurationRevision,
      Parameters parameters,
      String destinationRef,
      Instant deadlineAt,
      AuthorizationScope authorization) {
    /**
     * Transitional constructor for pre-credential jobs. New execution paths should always pass an
     * explicit {@link AuthorizationScope}.
     */
    public JobRequest(
        int schemaVersion,
        UUID requestId,
        UUID jobId,
        UUID attemptId,
        TaskType type,
        RepositoryTarget repository,
        LocalDate businessDate,
        long configurationRevision,
        Parameters parameters,
        String destinationRef,
        Instant deadlineAt) {
      this(
          schemaVersion,
          requestId,
          jobId,
          attemptId,
          type,
          repository,
          businessDate,
          configurationRevision,
          parameters,
          destinationRef,
          deadlineAt,
          null);
    }

    public JobRequest {
      version(schemaVersion);
      Objects.requireNonNull(requestId);
      Objects.requireNonNull(jobId);
      Objects.requireNonNull(attemptId);
      Objects.requireNonNull(type);
      if (type == TaskType.DISCOVER_REPOSITORIES || type == TaskType.CHECK_GITHUB_ACCESS) {
        Objects.requireNonNull(authorization);
      } else {
        Objects.requireNonNull(repository);
      }
      Objects.requireNonNull(businessDate);
      Objects.requireNonNull(parameters);
      text(destinationRef, "destinationRef");
      Objects.requireNonNull(deadlineAt);
      if (configurationRevision < 0)
        throw new IllegalArgumentException("configurationRevision must not be negative");
      if (type == TaskType.SEARCH_QUERY) text(parameters.query(), "query");
      if (type == TaskType.TOPIC_WATCH) text(parameters.topic(), "topic");
      if (type == TaskType.CHECK_GITHUB_ACCESS) text(parameters.query(), "ownerLogin");
    }
  }

  /**
   * Collector → RGM: “this attempt was accepted into the local queue”.
   *
   * @param schemaVersion must equal {@link #VERSION}
   * @param collectorJobId Collector’s own public id for the queued job
   * @param jobId product job id from the request
   * @param attemptId product attempt id from the request
   * @param status always {@link JobState#ACCEPTED} on this message
   * @param acceptedAt when Collector accepted the attempt
   */
  public record JobAccepted(
      int schemaVersion,
      UUID collectorJobId,
      UUID jobId,
      UUID attemptId,
      JobState status,
      Instant acceptedAt) {
    public JobAccepted {
      version(schemaVersion);
      Objects.requireNonNull(collectorJobId);
      Objects.requireNonNull(jobId);
      Objects.requireNonNull(attemptId);
      Objects.requireNonNull(acceptedAt);
      if (status != JobState.ACCEPTED)
        throw new IllegalArgumentException("acceptance status must be ACCEPTED");
    }
  }

  /**
   * Structured failure carried on status/result messages.
   *
   * @param code stable error code
   * @param retryable whether another attempt may help
   * @param message short human-readable detail (no secrets)
   * @param retryAt earliest suggested retry instant, or {@code null}
   */
  public record Failure(ErrorCode code, boolean retryable, String message, Instant retryAt) {
    public Failure {
      Objects.requireNonNull(code);
      text(message, "message");
    }
  }

  /**
   * Current state of an attempt, for polling / diagnostics.
   *
   * @param schemaVersion must equal {@link #VERSION}
   * @param collectorJobId Collector’s public job id
   * @param jobId product job id
   * @param attemptId product attempt id
   * @param status current {@link JobState}
   * @param updatedAt last local state change
   * @param resultId public result id when a terminal result exists; otherwise {@code null}
   * @param failure present on failed states when known
   */
  public record JobStatus(
      int schemaVersion,
      UUID collectorJobId,
      UUID jobId,
      UUID attemptId,
      JobState status,
      Instant updatedAt,
      UUID resultId,
      Failure failure) {
    public JobStatus {
      version(schemaVersion);
      Objects.requireNonNull(collectorJobId);
      Objects.requireNonNull(jobId);
      Objects.requireNonNull(attemptId);
      Objects.requireNonNull(status);
      Objects.requireNonNull(updatedAt);
    }
  }

  /**
   * One calendar day of GitHub traffic counts. A {@code null} count means “not observed”, not zero.
   */
  public record TrafficDay(
      LocalDate date, Long views, Long visitors, Long clones, Long uniqueCloners) {
    public TrafficDay {
      Objects.requireNonNull(date);
    }
  }

  /**
   * One referrer or popular-path row from GitHub traffic.
   *
   * @param key stable identity (referrer site or path)
   * @param title optional display title; may be blank
   * @param views view count for the observation window
   * @param visitors unique visitor count for the observation window
   */
  public record SourceObservation(String key, String title, long views, long visitors) {
    public SourceObservation {
      text(key, "key");
    }
  }

  /**
   * One row from a search/topic ranking list. Product applies these typed fields without re-parsing
   * GitHub search JSON.
   *
   * @param githubId numeric GitHub repository id as a decimal string
   * @param fullName {@code owner/name}
   * @param position 1-based place in the result list
   * @param stars stars at observation time
   * @param forks forks at observation time
   * @param ownerLogin owner login when known; may be blank
   * @param language primary language or {@code null}
   * @param description repository description or {@code null}
   * @param htmlUrl repository HTML URL or {@code null}
   * @param createdAt GitHub created_at or {@code null}
   * @param updatedAt GitHub updated_at or {@code null}
   * @param pushedAt GitHub pushed_at or {@code null}
   * @param knownPublic {@code true} only when GitHub confirmed {@code private=false}
   */
  public record RankedRepository(
      String githubId,
      String fullName,
      int position,
      long stars,
      long forks,
      String ownerLogin,
      String language,
      String description,
      String htmlUrl,
      Instant createdAt,
      Instant updatedAt,
      Instant pushedAt,
      boolean knownPublic) {
    public RankedRepository {
      text(githubId, "githubId");
      text(fullName, "fullName");
      if (position < 1) throw new IllegalArgumentException("position must be positive");
      ownerLogin = ownerLogin == null ? "" : ownerLogin;
    }
  }

  /** Owner identity observed on a repository. */
  public record OwnerObservation(
      String githubId, String login, String type, String avatarUrl, String htmlUrl) {
    public OwnerObservation {
      text(githubId, "githubId");
      text(login, "login");
    }
  }

  /**
   * Typed repository facts for product apply (stats, discovery, growth). Collector extracts these
   * from GitHub; product never sees GitHub wire JSON.
   */
  public record RepositoryObservation(
      String githubId,
      String name,
      String fullName,
      String description,
      boolean privateRepository,
      String visibility,
      String defaultBranch,
      String language,
      boolean fork,
      boolean archived,
      long stars,
      Long watchers,
      long forks,
      long openIssues,
      String htmlUrl,
      Instant createdAt,
      Instant updatedAt,
      Instant pushedAt,
      OwnerObservation owner,
      List<String> topics,
      String homepage,
      String licenseKey) {
    public RepositoryObservation {
      text(githubId, "githubId");
      text(name, "name");
      text(fullName, "fullName");
      topics = topics == null ? null : List.copyOf(topics);
    }

    /** False when the source did not return a topics field. An empty list is an explicit clear. */
    public boolean topicsFetched() {
      return topics != null;
    }

    public String resolvedVisibility() {
      if (visibility != null && !visibility.isBlank()) return visibility.trim().toUpperCase();
      return privateRepository ? "PRIVATE" : "PUBLIC";
    }

    public List<String> topicsOrEmpty() {
      if (topics == null) {
        return List.of();
      }
      return topics.stream()
          .filter(name -> name != null && !name.isBlank())
          .map(String::trim)
          .distinct()
          .sorted()
          .toList();
    }

    public boolean hasHomepage() {
      return homepage != null && !homepage.isBlank();
    }

    public boolean hasLicense() {
      return licenseKey != null && !licenseKey.isBlank();
    }

    public long githubIdAsLong() {
      return Long.parseLong(githubId);
    }
  }

  /** README content decoded by Collector. */
  public record ReadmeObservation(String name, String sha, String text) {}

  /** Community-profile file presence flags (not raw GitHub community JSON). */
  public record CommunityFilesObservation(
      boolean hasReadme,
      boolean hasLicense,
      boolean hasCodeOfConduct,
      boolean hasContributing,
      boolean hasIssueTemplate,
      boolean hasPullRequestTemplate) {
    public static CommunityFilesObservation empty() {
      return new CommunityFilesObservation(false, false, false, false, false, false);
    }
  }

  /** Social preview / Open Graph observation. */
  public record SocialPreviewObservation(
      Boolean usesCustomOpenGraphImage, String openGraphImageUrl) {}

  /** Issue observation for growth-event detection. */
  public record IssueObservation(
      long id,
      String title,
      String state,
      String htmlUrl,
      Instant createdAt,
      String actorLogin,
      String actorType,
      boolean pullRequest,
      boolean goodFirstIssue) {}

  /** Pull-request observation for growth-event detection. */
  public record PullObservation(
      long id,
      String title,
      String htmlUrl,
      Instant createdAt,
      Instant mergedAt,
      String actorLogin,
      String actorType,
      boolean merged) {}

  /** Release observation for stats / growth. */
  public record ReleaseObservation(
      long id,
      boolean draft,
      String tagName,
      String name,
      String htmlUrl,
      Instant publishedAt,
      Instant createdAt) {
    public Instant timestamp() {
      return publishedAt != null ? publishedAt : createdAt;
    }
  }

  /** Contributor row with optional type (User/Bot). */
  public record ContributorObservation(String login, String type) {}

  /**
   * A raw activity item Collector observed (issues, releases, etc.). RGM decides later which of
   * these become product growth events. Prefer typed issue/pull/release lists on {@link Snapshot}
   * for current collectors; this list remains for optional forward-compatible events.
   */
  public record EventObservation(
      String externalId,
      String type,
      Instant eventAt,
      String title,
      String description,
      String url) {
    public EventObservation {
      text(externalId, "externalId");
      text(type, "type");
      Objects.requireNonNull(eventAt);
      text(title, "title");
    }
  }

  /**
   * Successful observation payload for one attempt.
   *
   * <p>Lists and maps are always non-null (possibly empty). Missing numeric observations stay
   * {@code null} rather than becoming invented zeros. GitHub wire JSON must not appear here —
   * Collector fills typed observations only ({@link #VERSION} ≥ 2).
   */
  public record Snapshot(
      Instant observedAt,
      boolean complete,
      Map<Metric, Long> metrics,
      List<String> contributorLogins,
      List<TrafficDay> traffic,
      List<SourceObservation> sources,
      List<RankedRepository> rankings,
      Long totalResults,
      Integer trackedPosition,
      RepositoryObservation repository,
      List<RepositoryObservation> discoveredRepositories,
      ReadmeObservation readme,
      CommunityFilesObservation community,
      Instant latestCommitAt,
      ReleaseObservation latestRelease,
      boolean releaseFetched,
      boolean securityPolicyPresent,
      boolean issueTemplatePresent,
      SocialPreviewObservation socialPreview,
      List<IssueObservation> issues,
      List<PullObservation> pulls,
      List<ReleaseObservation> releases,
      List<ContributorObservation> contributors,
      Instant readmeCommittedAt,
      Boolean publicScopeVerified,
      int sourceWindowPages,
      List<EventObservation> events,
      LanguageBytesObservation languages,
      AccessCheckObservation accessCheck) {
    public Snapshot {
      Objects.requireNonNull(observedAt);
      metrics = Map.copyOf(metrics);
      traffic = List.copyOf(traffic);
      sources = List.copyOf(sources);
      rankings = List.copyOf(rankings);
      discoveredRepositories =
          discoveredRepositories == null ? List.of() : List.copyOf(discoveredRepositories);
      issues = issues == null ? List.of() : List.copyOf(issues);
      pulls = pulls == null ? List.of() : List.copyOf(pulls);
      releases = releases == null ? List.of() : List.copyOf(releases);
      contributors = contributors == null ? List.of() : List.copyOf(contributors);
      events = events == null ? List.of() : List.copyOf(events);
      contributorLogins = contributorLogins == null ? null : List.copyOf(contributorLogins);
      if (sourceWindowPages < 0)
        throw new IllegalArgumentException("sourceWindowPages must not be negative");
    }

    /** Minimal snapshot for traffic / sources / metrics-only tasks and tests. */
    public static Snapshot of(
        Instant observedAt,
        boolean complete,
        Map<Metric, Long> metrics,
        List<String> contributorLogins,
        List<TrafficDay> traffic,
        List<SourceObservation> sources,
        List<RankedRepository> rankings,
        Long totalResults,
        Integer trackedPosition) {
      return new Snapshot(
          observedAt,
          complete,
          metrics,
          contributorLogins,
          traffic,
          sources,
          rankings,
          totalResults,
          trackedPosition,
          null,
          List.of(),
          null,
          null,
          null,
          null,
          false,
          false,
          false,
          null,
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          null,
          null,
          0,
          List.of(),
          null,
          null);
    }
  }

  /**
   * Collector → RGM: terminal result for one attempt. Exactly one of {@link #snapshot} or {@link
   * #failure} is set, matching {@link #status}.
   *
   * @param schemaVersion must equal {@link #VERSION}
   * @param eventId unique delivery event id (idempotent ingest key)
   * @param resultId Collector result id
   * @param collectorJobId Collector job id
   * @param jobId product job id
   * @param attemptId product attempt id
   * @param type task type that produced this result
   * @param repositoryGithubId repository GitHub id as decimal string; {@code null} for {@link
   *     TaskType#DISCOVER_REPOSITORIES} and {@link TaskType#CHECK_GITHUB_ACCESS}
   * @param status {@link JobState#SUCCEEDED} or {@link JobState#FAILED}
   * @param snapshot present only on success
   * @param failure present only on failure
   */
  public record ResultDelivery(
      int schemaVersion,
      UUID eventId,
      UUID resultId,
      UUID collectorJobId,
      UUID jobId,
      UUID attemptId,
      TaskType type,
      String repositoryGithubId,
      JobState status,
      Snapshot snapshot,
      Failure failure) {
    public ResultDelivery {
      version(schemaVersion);
      Objects.requireNonNull(eventId);
      Objects.requireNonNull(resultId);
      Objects.requireNonNull(collectorJobId);
      Objects.requireNonNull(jobId);
      Objects.requireNonNull(attemptId);
      Objects.requireNonNull(type);
      if (type != TaskType.DISCOVER_REPOSITORIES && type != TaskType.CHECK_GITHUB_ACCESS)
        text(repositoryGithubId, "repositoryGithubId");
      if (status == JobState.SUCCEEDED) {
        Objects.requireNonNull(snapshot);
        if (failure != null) throw new IllegalArgumentException("successful result has no failure");
      } else if (status == JobState.FAILED || status == JobState.CANCELLED) {
        Objects.requireNonNull(failure);
        if (snapshot != null) throw new IllegalArgumentException("failed result has no snapshot");
      } else
        throw new IllegalArgumentException(
            "result must be terminal SUCCEEDED, FAILED or CANCELLED");
    }
  }

  /**
   * Collector → RGM: “give me the GitHub token for this assigned attempt”. Body carries only
   * job/attempt ids; RGM looks up the frozen authorization scope itself.
   */
  public record CredentialRequest(int schemaVersion, UUID jobId, UUID attemptId) {
    public CredentialRequest {
      version(schemaVersion);
      Objects.requireNonNull(jobId);
      Objects.requireNonNull(attemptId);
    }
  }

  /**
   * Short-lived GitHub token lease returned by RGM.
   *
   * <p>Never persist or log the token. Cache entries must be keyed by context + credential ref +
   * version so rotation or rebinding cannot reuse the wrong secret.
   *
   * @param schemaVersion must equal {@link #VERSION}
   * @param authorizationContext binding context from {@link AuthorizationScope}
   * @param credentialRef vault ref
   * @param credentialVersion current credential version string
   * @param token GitHub token (secret)
   * @param expiresAt hard token expiry, or {@code null} if unknown
   * @param cacheValidUntil how long Collector may keep this lease in memory
   * @param quotaIdentity identity used for shared GitHub rate-limit budgeting
   */
  public record CredentialLease(
      int schemaVersion,
      String authorizationContext,
      String credentialRef,
      String credentialVersion,
      String token,
      Instant expiresAt,
      Instant cacheValidUntil,
      String quotaIdentity) {
    /** Same as the full constructor with an unclassified quota identity. */
    public CredentialLease(
        int schemaVersion,
        String authorizationContext,
        String credentialRef,
        String credentialVersion,
        String token,
        Instant expiresAt,
        Instant cacheValidUntil) {
      this(
          schemaVersion,
          authorizationContext,
          credentialRef,
          credentialVersion,
          token,
          expiresAt,
          cacheValidUntil,
          "github:unclassified");
    }

    public CredentialLease {
      quotaIdentity = quotaIdentity == null ? "github:unclassified" : quotaIdentity;
      version(schemaVersion);
      text(authorizationContext, "authorizationContext");
      text(credentialRef, "credentialRef");
      text(credentialVersion, "credentialVersion");
      text(token, "token");
      Objects.requireNonNull(cacheValidUntil);
      if (expiresAt != null && cacheValidUntil.isAfter(expiresAt))
        throw new IllegalArgumentException("cache lease exceeds token expiry");
    }

    /** Hides the token from logs and debugger toString dumps. */
    @Override
    public String toString() {
      return "CredentialLease[REDACTED]";
    }
  }

  private static void version(int value) {
    if (value != VERSION) throw new IllegalArgumentException("Unsupported schemaVersion: " + value);
  }

  private static void text(String value, String name) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(name + " must not be blank");
  }
}

package com.kholodilin.collector.contracts;

import static com.kholodilin.collector.contracts.CollectorProtocol.*;
import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CollectorProtocolTest {
  private final JsonMapper mapper = JsonMapper.builder().build();
  private final UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private final Instant at = Instant.parse("2026-11-09T00:00:00Z");

  private JobRequest request(int version, TaskType type, Parameters parameters) {
    boolean needsAuth =
        type == TaskType.DISCOVER_REPOSITORIES || type == TaskType.CHECK_GITHUB_ACCESS;
    return request(
        version,
        type,
        needsAuth && type == TaskType.CHECK_GITHUB_ACCESS
            ? null
            : new RepositoryTarget("9007199254740993", "Owner", "repo"),
        type == TaskType.CHECK_GITHUB_ACCESS
            ? new Parameters("Owner", null, null, null, null, null)
            : parameters,
        needsAuth ? scope() : null);
  }

  private JobRequest request(
      int version,
      TaskType type,
      RepositoryTarget repository,
      Parameters parameters,
      AuthorizationScope authorization) {
    return new JobRequest(
        version,
        id,
        id,
        id,
        type,
        repository,
        LocalDate.parse("2026-11-09"),
        1,
        parameters,
        "rgm-primary",
        at.plusSeconds(3600),
        authorization);
  }

  private AuthorizationScope scope() {
    return new AuthorizationScope(id.toString(), "github-main");
  }

  @Test
  void requestsRoundTripWithStringGithubIdentityAndNoCredentials() {
    for (TaskType type : TaskType.values()) {
      var value =
          request(
              VERSION, type, new Parameters("language:Java", "java", "Java", 50, "stars", "desc"));
      var json = mapper.writeValueAsString(value);
      assertThat(mapper.readValue(json, JobRequest.class)).isEqualTo(value);
      assertThat(json).doesNotContain("token", "callbackUrl");
      if (type == TaskType.CHECK_GITHUB_ACCESS) {
        assertThat(json).contains("Owner").contains("credential");
      } else {
        assertThat(json).contains("9007199254740993");
        if (type != TaskType.DISCOVER_REPOSITORIES) assertThat(json).doesNotContain("credential");
      }
    }
  }

  @Test
  void checkGithubAccessRequiresAuthorizationAndOwnerLogin() {
    assertThatThrownBy(() ->
            request(VERSION, TaskType.CHECK_GITHUB_ACCESS, null, Parameters.repository(), null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() ->
            request(VERSION, TaskType.CHECK_GITHUB_ACCESS, null, Parameters.repository(), scope()))
        .isInstanceOf(IllegalArgumentException.class);
    var value =
        request(
            VERSION,
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            new Parameters("northstar", null, null, null, null, null),
            scope());
    assertThat(value.repository()).isNull();
    assertThat(mapper.readValue(mapper.writeValueAsString(value), JobRequest.class))
        .isEqualTo(value);
  }

  @Test
  void discoverRequestRoundTripsWithoutRepositoryButWithAuthorization() {
    var value =
        request(VERSION, TaskType.DISCOVER_REPOSITORIES, null, Parameters.repository(), scope());
    assertThat(value.repository()).isNull();
    assertThat(mapper.readValue(mapper.writeValueAsString(value), JobRequest.class))
        .isEqualTo(value);
  }

  @Test
  void rejectsMissingRepositoryExceptForDiscoverAndDiscoverWithoutAuthorization() {
    assertThatThrownBy(
            () -> request(VERSION, TaskType.STATS, null, Parameters.repository(), scope()))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() ->
            request(VERSION, TaskType.DISCOVER_REPOSITORIES, null, Parameters.repository(), null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() ->
            request(
                VERSION,
                TaskType.DISCOVER_REPOSITORIES,
                new RepositoryTarget("1", "owner", "repo"),
                Parameters.repository(),
                null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() ->
            request(
                VERSION,
                TaskType.CHECK_GITHUB_ACCESS,
                new RepositoryTarget("1", "owner", "repo"),
                new Parameters("owner", null, null, null, null, null),
                null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void rejectsUnsupportedVersionAndMissingTaskInputs() {
    assertThatThrownBy(() -> request(1, TaskType.STATS, Parameters.repository()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> request(VERSION, TaskType.SEARCH_QUERY, Parameters.repository()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> request(VERSION, TaskType.TOPIC_WATCH, Parameters.repository()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Parameters(null, null, null, 101, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Parameters(null, null, null, 10, null, "random"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new RepositoryTarget("0", "owner", "repo"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new RepositoryTarget("1", " ", "repo"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void jobStateMarksOnlySucceededFailedCancelledAsTerminal() {
    assertThat(JobState.SUCCEEDED.isTerminal()).isTrue();
    assertThat(JobState.FAILED.isTerminal()).isTrue();
    assertThat(JobState.CANCELLED.isTerminal()).isTrue();
    assertThat(JobState.ACCEPTED.isTerminal()).isFalse();
    assertThat(JobState.RUNNING.isTerminal()).isFalse();
    assertThat(JobState.RETRY.isTerminal()).isFalse();
  }

  @Test
  void acceptedStatusAndCredentialLeaseRoundTripWithoutLoggingSecrets() {
    var accepted = new JobAccepted(VERSION, id, id, id, JobState.ACCEPTED, at);
    assertThat(mapper.readValue(mapper.writeValueAsString(accepted), JobAccepted.class))
        .isEqualTo(accepted);
    assertThatThrownBy(() -> new JobAccepted(VERSION, id, id, id, JobState.RUNNING, at))
        .isInstanceOf(IllegalArgumentException.class);
    var lease =
        new CredentialLease(
            VERSION,
            "scope",
            "ref",
            "3",
            "secret-test",
            at.plusSeconds(7200),
            at.plusSeconds(3600));
    assertThat(lease.toString()).doesNotContain("secret-test");
    assertThat(mapper.readValue(mapper.writeValueAsString(lease), CredentialLease.class))
        .isEqualTo(lease);
    assertThatThrownBy(
            () -> new CredentialLease(VERSION, "scope", "ref", "3", "token", at, at.plusSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class);
    var resolve = new CredentialRequest(VERSION, id, id);
    assertThat(mapper.readValue(mapper.writeValueAsString(resolve), CredentialRequest.class))
        .isEqualTo(resolve);
  }

  @Test
  void resultRoundTripPreservesMissingObservationsAndDefensiveCopies() {
    var traffic = new ArrayList<TrafficDay>();
    traffic.add(new TrafficDay(LocalDate.parse("2026-11-08"), 0L, null, 1L, 1L));
    var snapshot =
        Snapshot.of(
            at,
            false,
            Map.of(Metric.STARS, 12L),
            null,
            traffic,
            List.of(new SourceObservation("/issues", "Issues", 3, 2)),
            List.of(
                new RankedRepository(
                    "12",
                    "other/repo",
                    1,
                    5,
                    2,
                    "other",
                    "Java",
                    "demo",
                    null,
                    null,
                    null,
                    null,
                    true)),
            8L,
            null);
    traffic.clear();
    assertThat(snapshot.traffic()).hasSize(1);
    assertThat(snapshot.contributorLogins()).isNull();
    assertThat(snapshot.traffic().getFirst().visitors()).isNull();
    assertThat(snapshot.repository()).isNull();
    assertThat(snapshot.discoveredRepositories()).isEmpty();
    var withEvents =
        new Snapshot(
            at,
            false,
            Map.of(Metric.STARS, 12L),
            null,
            snapshot.traffic(),
            snapshot.sources(),
            snapshot.rankings(),
            8L,
            null,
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
            List.of(new EventObservation("event1", "RELEASE", at, "Release", null, null)),
            null,
            null);
    var result =
        new ResultDelivery(
            VERSION,
            id,
            id,
            id,
            id,
            id,
            TaskType.STATS,
            "12",
            JobState.SUCCEEDED,
            withEvents,
            null);
    assertThat(mapper.readValue(mapper.writeValueAsString(result), ResultDelivery.class))
        .isEqualTo(result);
    var failure = new Failure(ErrorCode.RATE_LIMITED, true, "Rate limited", at);
    var failed =
        new ResultDelivery(
            VERSION, id, id, id, id, id, TaskType.STATS, "12", JobState.FAILED, null, failure);
    assertThat(mapper.readValue(mapper.writeValueAsString(failed), ResultDelivery.class))
        .isEqualTo(failed);
    assertThatThrownBy(() ->
            new ResultDelivery(
                VERSION, id, id, id, id, id, TaskType.STATS, "12", JobState.RUNNING, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new ResultDelivery(
                VERSION,
                id,
                id,
                id,
                id,
                id,
                TaskType.STATS,
                "12",
                JobState.SUCCEEDED,
                withEvents,
                failure))
        .isInstanceOf(IllegalArgumentException.class);
    var discovered =
        new ResultDelivery(
            VERSION,
            id,
            id,
            id,
            id,
            id,
            TaskType.DISCOVER_REPOSITORIES,
            null,
            JobState.SUCCEEDED,
            withEvents,
            null);
    assertThat(discovered.repositoryGithubId()).isNull();
    assertThat(mapper.readValue(mapper.writeValueAsString(discovered), ResultDelivery.class))
        .isEqualTo(discovered);
    assertThatThrownBy(() ->
            new ResultDelivery(
                VERSION,
                id,
                id,
                id,
                id,
                id,
                TaskType.STATS,
                null,
                JobState.SUCCEEDED,
                withEvents,
                null))
        .isInstanceOf(IllegalArgumentException.class);
    var status = new JobStatus(VERSION, id, id, id, JobState.RETRY, at, null, failure);
    assertThat(mapper.readValue(mapper.writeValueAsString(status), JobStatus.class))
        .isEqualTo(status);
  }

  @Test
  void currentVersionIsTwo() {
    assertThat(VERSION).isEqualTo(2);
  }

  @Test
  void typedSnapshotNormalizesNullCollectionsAndRejectsNegativePages() {
    var snapshot =
        new Snapshot(
            at,
            true,
            Map.of(),
            List.of("a"),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            null,
            null,
            null);
    assertThat(snapshot.discoveredRepositories()).isEmpty();
    assertThat(snapshot.issues()).isEmpty();
    assertThat(snapshot.pulls()).isEmpty();
    assertThat(snapshot.releases()).isEmpty();
    assertThat(snapshot.contributors()).isEmpty();
    assertThat(snapshot.events()).isEmpty();
    assertThat(snapshot.contributorLogins()).containsExactly("a");
    assertThatThrownBy(() ->
            new Snapshot(
                at, true, Map.of(), null, List.of(), List.of(), List.of(), null, null, null,
                List.of(), null, null, null, null, false, false, false, null, List.of(), List.of(),
                List.of(), List.of(), null, null, -1, List.of(), null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sourceWindowPages");
  }

  @Test
  void languageBytesObservationDistinguishesEmptyFromMissingAndRejectsInvalidRows() {
    var java = new LanguageBytes("Java", 0L);
    var python = new LanguageBytes("Python", 12L);
    assertThat(java.language()).isEqualTo("Java");
    assertThat(java.bytes()).isZero();
    assertThatThrownBy(() -> new LanguageBytes(" ", 1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("language");
    assertThatThrownBy(() -> new LanguageBytes("Java", -1L))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("bytes");

    var empty = LanguageBytesObservation.empty();
    assertThat(empty.isEmpty()).isTrue();
    assertThat(empty.entries()).isEmpty();
    assertThat(new LanguageBytesObservation(null).entries()).isEmpty();

    var observed = new LanguageBytesObservation(List.of(java, python));
    assertThat(observed.isEmpty()).isFalse();
    assertThat(observed.entries()).containsExactly(java, python);
    assertThatThrownBy(
            () -> new LanguageBytesObservation(List.of(java, new LanguageBytes("Java", 9L))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("duplicate language");
    assertThatThrownBy(() -> new LanguageBytesObservation(Arrays.asList(java, null)))
        .isInstanceOf(NullPointerException.class);

    var withLanguages =
        new Snapshot(
            at, true, Map.of(), null, List.of(), List.of(), List.of(), null, null, null, List.of(),
            null, null, null, null, false, false, false, null, List.of(), List.of(), List.of(),
            List.of(), null, null, 0, List.of(), observed, null);
    assertThat(withLanguages.languages()).isEqualTo(observed);
    assertThat(
            Snapshot.of(at, true, Map.of(), null, List.of(), List.of(), List.of(), null, null)
                .languages())
        .isNull();
    assertThat(mapper.readValue(mapper.writeValueAsString(withLanguages), Snapshot.class))
        .isEqualTo(withLanguages);
  }

  @Test
  void observationRecordsCoverValidationHelpersAndAccessCheck() {
    var owner =
        new OwnerObservation("1", "Owner", "User", "https://avatar", "https://github.com/Owner");
    assertThatThrownBy(() -> new OwnerObservation(" ", "Owner", null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new OwnerObservation("1", " ", null, null, null))
        .isInstanceOf(IllegalArgumentException.class);

    var repo =
        new RepositoryObservation(
            "12",
            "repo",
            "Owner/repo",
            "desc",
            false,
            " public ",
            "main",
            "Java",
            false,
            false,
            3L,
            1L,
            2L,
            0L,
            "https://github.com/Owner/repo",
            at,
            at,
            at,
            owner,
            Arrays.asList(" beta ", " ", "alpha", "beta"),
            " https://example.com ",
            " mit ");
    assertThat(repo.resolvedVisibility()).isEqualTo("PUBLIC");
    assertThat(repo.topicsOrEmpty()).containsExactly("alpha", "beta");
    assertThat(repo.hasHomepage()).isTrue();
    assertThat(repo.hasLicense()).isTrue();
    assertThat(repo.githubIdAsLong()).isEqualTo(12L);
    assertThat(
            new RepositoryObservation(
                    "12",
                    "repo",
                    "Owner/repo",
                    null,
                    true,
                    null,
                    null,
                    null,
                    false,
                    false,
                    0L,
                    null,
                    0L,
                    0L,
                    null,
                    null,
                    null,
                    null,
                    owner,
                    null,
                    " ",
                    "")
                .resolvedVisibility())
        .isEqualTo("PRIVATE");
    assertThat(
            new RepositoryObservation(
                    "12",
                    "repo",
                    "Owner/repo",
                    null,
                    false,
                    " ",
                    null,
                    null,
                    false,
                    false,
                    0L,
                    null,
                    0L,
                    0L,
                    null,
                    null,
                    null,
                    null,
                    owner,
                    List.of(),
                    null,
                    null)
                .resolvedVisibility())
        .isEqualTo("PUBLIC");
    assertThatThrownBy(() ->
            new RepositoryObservation(
                " ",
                "repo",
                "Owner/repo",
                null,
                false,
                null,
                null,
                null,
                false,
                false,
                0L,
                null,
                0L,
                0L,
                null,
                null,
                null,
                null,
                owner,
                null,
                null,
                null))
        .isInstanceOf(IllegalArgumentException.class);

    var access = new AccessCheckObservation("SUCCESS", "ok", 2, 1, true);
    assertThat(access.authenticated()).isTrue();
    assertThatThrownBy(() -> new AccessCheckObservation(" ", "ok", 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AccessCheckObservation("SUCCESS", " ", 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AccessCheckObservation("SUCCESS", "ok", -1, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AccessCheckObservation("SUCCESS", "ok", 1, -1, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AccessCheckObservation("SUCCESS", "ok", 1, 2, false))
        .isInstanceOf(IllegalArgumentException.class);

    assertThat(CommunityFilesObservation.empty().hasReadme()).isFalse();
    assertThat(new ReadmeObservation("README.md", "sha", "# hi").text()).isEqualTo("# hi");
    assertThat(new SocialPreviewObservation(true, "https://img").openGraphImageUrl())
        .isEqualTo("https://img");
    assertThat(
            new IssueObservation(1L, "title", "open", "u", at, "actor", "User", false, true)
                .goodFirstIssue())
        .isTrue();
    assertThat(new PullObservation(2L, "pr", "u", at, at, "actor", "User", true).merged()).isTrue();
    var release = new ReleaseObservation(3L, false, "v1", "n", "u", at, at.minusSeconds(1));
    assertThat(release.timestamp()).isEqualTo(at);
    assertThat(new ReleaseObservation(3L, true, "v1", "n", "u", null, at).timestamp())
        .isEqualTo(at);
    assertThat(new ContributorObservation("alice", "User").login()).isEqualTo("alice");

    var cancelled =
        new ResultDelivery(
            VERSION,
            id,
            id,
            id,
            id,
            id,
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            JobState.FAILED,
            null,
            new Failure(ErrorCode.SOURCE_UNAVAILABLE, false, "x", at));
    assertThat(cancelled.repositoryGithubId()).isNull();
  }

  @Test
  void protocolRecordsRejectBlankTextAndBoundaryValues() {
    assertThatThrownBy(() -> new RepositoryTarget("1", "owner", " "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new JobRequest(
                VERSION,
                id,
                id,
                id,
                TaskType.STATS,
                new RepositoryTarget("1", "owner", "repo"),
                LocalDate.parse("2026-11-09"),
                -1,
                Parameters.repository(),
                "rgm-primary",
                at.plusSeconds(60)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            new JobRequest(
                    VERSION,
                    id,
                    id,
                    id,
                    TaskType.STATS,
                    new RepositoryTarget("1", "owner", "repo"),
                    LocalDate.parse("2026-11-09"),
                    0,
                    Parameters.repository(),
                    "rgm-primary",
                    at.plusSeconds(60))
                .configurationRevision())
        .isZero();
    assertThat(new Parameters(null, null, null, 1, null, null).resultLimit()).isEqualTo(1);
    assertThat(new Parameters(null, null, null, 100, null, null).resultLimit()).isEqualTo(100);
    assertThatThrownBy(() -> new Parameters(null, null, null, 0, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RankedRepository(
                " ", "other/repo", 1, 1, 0, null, null, null, null, null, null, null, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RankedRepository(
                "12", " ", 1, 1, 0, null, null, null, null, null, null, null, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new RankedRepository(
                "12", "other/repo", 0, 1, 0, null, null, null, null, null, null, null, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            new RankedRepository(
                    "12", "other/repo", 1, 1, 0, null, null, null, null, null, null, null, false)
                .ownerLogin())
        .isEmpty();
    assertThatThrownBy(() -> new EventObservation(" ", "RELEASE", at, "title", null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new EventObservation("e1", " ", at, "title", null, null))
        .isInstanceOf(IllegalArgumentException.class);
    var lease =
        new CredentialLease(VERSION, "scope", "ref", "3", "token", null, at.plusSeconds(10), null);
    assertThat(lease.quotaIdentity()).isEqualTo("github:unclassified");
    assertThat(lease.toString()).isEqualTo("CredentialLease[REDACTED]");
    assertThatThrownBy(() -> new CredentialLease(VERSION, " ", "ref", "3", "token", null, at))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CredentialLease(1, "scope", "ref", "3", "token", null, at))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new ResultDelivery(
                1,
                id,
                id,
                id,
                id,
                id,
                TaskType.STATS,
                "12",
                JobState.SUCCEEDED,
                Snapshot.of(at, true, Map.of(), null, List.of(), List.of(), List.of(), null, null),
                null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() ->
            new ResultDelivery(
                VERSION,
                id,
                id,
                id,
                id,
                id,
                TaskType.STATS,
                "12",
                JobState.FAILED,
                Snapshot.of(at, true, Map.of(), null, List.of(), List.of(), List.of(), null, null),
                new Failure(ErrorCode.SOURCE_UNAVAILABLE, false, "x", null)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** U32 — a current assignment round-trips, and a credential lease never prints its secret. */
  @Test
  void legacyAssignmentRoundTripsWithoutPrintingSecrets() {
    var value = request(VERSION, TaskType.STATS, Parameters.repository());
    String json = mapper.writeValueAsString(value);
    assertThat(json).doesNotContain("ghp_").doesNotContain("Authorization");
    assertThat(mapper.readValue(json, JobRequest.class)).isEqualTo(value);
    String secret = "ghp_u32SecretMustNotLeak";
    var lease = new CredentialLease(VERSION, "scope", "ref", "3", secret, null, at, null);
    assertThat(lease.toString()).doesNotContain(secret).isEqualTo("CredentialLease[REDACTED]");
  }
}

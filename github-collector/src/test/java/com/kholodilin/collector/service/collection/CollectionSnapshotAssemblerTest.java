package com.kholodilin.collector.service.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.IssueObservation;
import com.kholodilin.collector.model.github.PullObservation;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CollectionSnapshotAssemblerTest {
  ObservationCheckpoint checkpoint = mock(ObservationCheckpoint.class);
  CollectionSnapshotAssembler assembler = new CollectionSnapshotAssembler(checkpoint);
  CollectionContext context = new CollectionContext("rgm", 42);

  @Test
  void projectsTypedDraftFieldsOntoTheCollectorSnapshotContract() {
    Instant observed = Instant.parse("2030-01-02T03:04:05Z");
    when(checkpoint.observedAt(context)).thenReturn(observed);

    CollectionDraft draft = new CollectionDraft();
    draft.metrics.put(Metric.STARS, 9L);
    draft.contributorLogins = List.of("alice");
    draft.repository =
        new RepositoryObservation(
            "202",
            "repo",
            "owner/repo",
            "desc",
            false,
            "public",
            "main",
            "Java",
            false,
            false,
            9,
            2L,
            1,
            0,
            "https://github.com/owner/repo",
            Instant.parse("2020-01-01T00:00:00Z"),
            Instant.parse("2020-01-02T00:00:00Z"),
            Instant.parse("2020-01-03T00:00:00Z"),
            new RepositoryObservation.OwnerObservation(
                "1", "owner", "User", "https://avatar", "https://github.com/owner"),
            List.of("java"),
            "https://example.com",
            "mit");
    draft.discovered =
        List.of(
            new RepositoryObservation(
                "303",
                "other",
                "owner/other",
                null,
                false,
                null,
                null,
                null,
                false,
                false,
                0,
                null,
                0,
                0,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                null,
                null));
    draft.readme = ReadmeObservation.of("README.md", "sha", "hello");
    draft.community = new CommunityFilesObservation(true, true, true, true, true, false, true);
    draft.latestCommit =
        new CommitObservation(true, Instant.parse("2030-01-01T00:00:00Z"), List.of());
    draft.latestRelease =
        new ReleaseObservation(
            true,
            7L,
            false,
            "v1",
            "One",
            "https://release",
            Instant.parse("2030-01-01T01:00:00Z"),
            Instant.parse("2030-01-01T00:30:00Z"));
    draft.releaseFetched = true;
    draft.securityPolicyPresent = true;
    draft.issueTemplatePresent = false;
    draft.socialPreview = new SocialPreview(true, true, "https://og");
    draft.issues =
        List.of(
            new IssueObservation(
                11L,
                "Bug",
                "open",
                "https://issue",
                Instant.parse("2030-01-01T02:00:00Z"),
                "alice",
                "User",
                false,
                true));
    draft.pulls =
        List.of(
            new PullObservation(
                12L,
                "Fix",
                "https://pull",
                Instant.parse("2030-01-01T03:00:00Z"),
                Instant.parse("2030-01-01T04:00:00Z"),
                "bob",
                "User",
                true));
    draft.releases =
        List.of(
            draft.latestRelease,
            ReleaseObservation.absent(),
            new ReleaseObservation(
                true,
                8L,
                true,
                "v2",
                "Two",
                "https://r2",
                null,
                Instant.parse("2030-01-05T00:00:00Z")));
    draft.contributors = List.of(new ContributorPage.ContributorEntry("carol", "User"));
    draft.readmeCommit =
        new CommitObservation(true, Instant.parse("2029-12-31T00:00:00Z"), List.of());
    draft.publicScopeVerified = true;
    draft.sourceWindowPages = 2;
    draft.accessCheck = new CollectorProtocol.AccessCheckObservation("SUCCESS", "ok", 2, 1, true);

    CollectorProtocol.Snapshot snapshot = assembler.toSnapshot(context, draft);

    assertThat(snapshot.observedAt()).isEqualTo(observed);
    assertThat(snapshot.complete()).isTrue();
    assertThat(snapshot.metrics()).containsEntry(Metric.STARS, 9L);
    assertThat(snapshot.contributorLogins()).containsExactly("alice");
    assertThat(snapshot.repository().owner().login()).isEqualTo("owner");
    assertThat(snapshot.repository().topics()).containsExactly("java");
    assertThat(snapshot.repository().licenseKey()).isEqualTo("mit");
    assertThat(snapshot.discoveredRepositories()).hasSize(1);
    assertThat(snapshot.discoveredRepositories().getFirst().owner()).isNull();
    assertThat(snapshot.readme().name()).isEqualTo("README.md");
    assertThat(snapshot.readme().text()).isEqualTo("hello");
    assertThat(snapshot.community().hasContributing()).isTrue();
    assertThat(snapshot.community().hasIssueTemplate()).isFalse();
    assertThat(snapshot.latestCommitAt()).isEqualTo(Instant.parse("2030-01-01T00:00:00Z"));
    assertThat(snapshot.latestRelease().tagName()).isEqualTo("v1");
    assertThat(snapshot.releaseFetched()).isTrue();
    assertThat(snapshot.securityPolicyPresent()).isTrue();
    assertThat(snapshot.socialPreview().openGraphImageUrl()).isEqualTo("https://og");
    assertThat(snapshot.issues())
        .singleElement()
        .extracting(
            CollectorProtocol.IssueObservation::id,
            CollectorProtocol.IssueObservation::goodFirstIssue)
        .containsExactly(11L, true);
    assertThat(snapshot.pulls())
        .singleElement()
        .extracting(
            CollectorProtocol.PullObservation::id, CollectorProtocol.PullObservation::merged)
        .containsExactly(12L, true);
    assertThat(snapshot.releases())
        .extracting(CollectorProtocol.ReleaseObservation::id)
        .containsExactly(7L, 8L);
    assertThat(snapshot.contributors())
        .singleElement()
        .extracting(CollectorProtocol.ContributorObservation::login)
        .isEqualTo("carol");
    assertThat(snapshot.readmeCommittedAt()).isEqualTo(Instant.parse("2029-12-31T00:00:00Z"));
    assertThat(snapshot.publicScopeVerified()).isTrue();
    assertThat(snapshot.sourceWindowPages()).isEqualTo(2);
    assertThat(snapshot.accessCheck().outcome()).isEqualTo("SUCCESS");
    assertThat(snapshot.events()).isEmpty();
  }

  @Test
  void nullOrAbsentOptionalObservationsStayNullOnTheSnapshot() {
    when(checkpoint.observedAt(context)).thenReturn(Instant.parse("2030-01-01T00:00:00Z"));
    CollectionDraft draft = new CollectionDraft();
    draft.readme = ReadmeObservation.absent();
    draft.community = CommunityFilesObservation.absent();
    draft.socialPreview = SocialPreview.unused();
    draft.latestRelease = ReleaseObservation.absent();
    draft.latestCommit = CommitObservation.absent();

    CollectorProtocol.Snapshot snapshot = assembler.toSnapshot(context, draft);

    assertThat(snapshot.repository()).isNull();
    assertThat(snapshot.readme()).isNull();
    assertThat(snapshot.community()).isNull();
    assertThat(snapshot.socialPreview()).isNull();
    assertThat(snapshot.latestRelease()).isNull();
    assertThat(snapshot.latestCommitAt()).isNull();
    assertThat(snapshot.readmeCommittedAt()).isNull();
    assertThat(snapshot.issues()).isEmpty();
    assertThat(snapshot.pulls()).isEmpty();
    assertThat(snapshot.releases()).isEmpty();
    assertThat(snapshot.contributors()).isEmpty();
  }
}

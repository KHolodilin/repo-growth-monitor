package com.kholodilin.repogrowth.badges.service.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.LanguagesBadgeSettings;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.badges.service.BadgePublicFilter;
import com.kholodilin.repogrowth.badges.service.BadgePublicationDependencyResolver;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import com.kholodilin.repogrowth.stats.service.LanguageSnapshotReadService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MostUsedLanguagesAssemblerTest {
  private static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

  private PublicationService publication;
  private LanguageSnapshotReadService reader;
  private MostUsedLanguagesAssembler assembler;

  @BeforeEach
  void setUp() {
    publication = mock(PublicationService.class);
    reader = mock(LanguageSnapshotReadService.class);
    assembler =
        new MostUsedLanguagesAssembler(
            new BadgePublicationDependencyResolver(mock(RepositoryService.class)),
            new BadgePublicFilter(publication),
            reader,
            new LanguagesBadgeSettings(Duration.ofHours(48)),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void readsOnlyEligibleRepositoriesAndKeepsHiddenOnesOutOfTotalsAndCoverage() {
    Repository eligible = repo(1, 101, true);
    Repository eligibleFork = repo(2, 102, true, true, true);
    Repository untracked = repo(3, 103, false);
    Repository dashboardOff = repo(4, 104, true);
    Repository statsOff = repo(5, 105, true);
    allow(1, true, true);
    allow(2, true, true);
    allow(3, true, true);
    allow(4, false, true);
    allow(5, true, false);
    when(reader.latestSuccessByRepositoryIds(anyCollection()))
        .thenReturn(
            Map.of(
                1L, snap(1, NOW, "Java", 100),
                2L, snap(2, NOW, "Go", 50),
                3L, snap(3, NOW, "Huge", 9_000_000),
                4L, snap(4, NOW, "Huge", 9_000_000),
                5L, snap(5, NOW, "Huge", 9_000_000)));

    MostUsedLanguagesData data =
        assembler.assemble(
            List.of(eligible, eligibleFork, untracked, dashboardOff, statsOff),
            MostUsedLanguagesConfig.defaults());

    assertThat(data.languages()).extracting(LanguageShareItem::name).containsExactly("Java", "Go");
    assertThat(data.coveredRepositories()).isEqualTo(2);
    assertThat(data.eligibleRepositories()).isEqualTo(2);
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.COMPLETE);
    @SuppressWarnings("unchecked")
    ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
    verify(reader).latestSuccessByRepositoryIds(ids.capture());
    assertThat(ids.getValue()).containsExactlyInAnyOrder(1L, 2L);
  }

  @Test
  void countsEachGithubRepositoryOnce() {
    Repository first = repo(1, 500, true);
    Repository duplicate = repo(2, 500, true);
    allow(1, true, true);
    allow(2, true, true);
    when(reader.latestSuccessByRepositoryIds(anyCollection()))
        .thenReturn(Map.of(1L, snap(1, NOW, "Java", 10), 2L, snap(2, NOW, "Java", 10)));

    MostUsedLanguagesData data =
        assembler.assemble(List.of(first, duplicate), MostUsedLanguagesConfig.defaults());

    assertThat(data.eligibleRepositories()).isEqualTo(1);
    assertThat(data.languages().getFirst().bytes()).isEqualTo(10L);
  }

  @Test
  void missingSnapshotMakesCoveragePartialWithoutCountingZero() {
    allow(1, true, true);
    allow(2, true, true);
    when(reader.latestSuccessByRepositoryIds(anyCollection()))
        .thenReturn(Map.of(1L, snap(1, NOW, "Java", 10)));

    MostUsedLanguagesData data =
        assembler.assemble(
            List.of(repo(1, 1, true), repo(2, 2, true)), MostUsedLanguagesConfig.defaults());

    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.PARTIAL);
    assertThat(data.coveredRepositories()).isEqualTo(1);
    assertThat(data.eligibleRepositories()).isEqualTo(2);
  }

  @Test
  void noEligibleRepositoriesSkipsStorageRead() {
    allow(3, true, true);
    MostUsedLanguagesData data =
        assembler.assemble(List.of(repo(3, 3, false)), MostUsedLanguagesConfig.defaults());
    assertThat(data.status()).isEqualTo(LanguagesBadgeStatus.EMPTY);
    assertThat(data.eligibleRepositories()).isZero();
    verify(reader, never()).latestSuccessByRepositoryIds(anyCollection());
  }

  @Test
  void usesConfiguredTopCount() {
    allow(1, true, true);
    when(reader.latestSuccessByRepositoryIds(anyCollection()))
        .thenReturn(
            Map.of(
                1L,
                new RepositoryLanguageSnapshot(
                    1,
                    1,
                    "o",
                    NOW,
                    false,
                    NOW,
                    List.of(
                        new RepositoryLanguageBytes("A", 4),
                        new RepositoryLanguageBytes("B", 3),
                        new RepositoryLanguageBytes("C", 2),
                        new RepositoryLanguageBytes("D", 1)))));
    MostUsedLanguagesData data =
        assembler.assemble(List.of(repo(1, 1, true)), new MostUsedLanguagesConfig(3, true));
    assertThat(data.languages()).hasSize(3);
    assertThat(data.other().bytes()).isEqualTo(1L);
  }

  private void allow(long id, boolean dashboard, boolean stats) {
    when(publication.allows(id, PublicationService.Module.DASHBOARD)).thenReturn(dashboard);
    when(publication.allows(id, PublicationService.Module.STATS)).thenReturn(stats);
  }

  private static RepositoryLanguageSnapshot snap(
      long repo, Instant at, String language, long bytes) {
    return new RepositoryLanguageSnapshot(
        repo,
        repo,
        "o" + repo,
        at,
        false,
        at,
        List.of(new RepositoryLanguageBytes(language, bytes)));
  }

  private static Repository repo(long id, long githubId, boolean tracking) {
    return repo(id, githubId, tracking, false, false);
  }

  private static Repository repo(
      long id, long githubId, boolean tracking, boolean fork, boolean archived) {
    return new Repository(
        id,
        githubId,
        1L,
        "r" + id,
        "owner/r" + id,
        "",
        "PUBLIC",
        "main",
        "Java",
        fork,
        archived,
        1,
        1,
        1,
        0,
        1,
        tracking,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        null,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}

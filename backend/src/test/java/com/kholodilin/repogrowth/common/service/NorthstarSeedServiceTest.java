package com.kholodilin.repogrowth.common.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.model.northstar.NorthstarCatalogEntry;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarFixtureGenerator;
import com.kholodilin.repogrowth.common.model.northstar.NorthstarRepoSpec;
import com.kholodilin.repogrowth.common.repository.NorthstarSeedRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NorthstarSeedServiceTest {

  private NorthstarSeedRepository repository;
  private NorthstarSeedService service;
  private NorthstarFixtureGenerator generator;

  @BeforeEach
  void setUp() {
    repository = mock(NorthstarSeedRepository.class);
    generator = new NorthstarFixtureGenerator();
    Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    service = new NorthstarSeedService(repository, generator, clock);
    when(repository.upsertOwner(anyLong(), any())).thenReturn(501L);
    when(repository.upsertRepository(anyLong(), any(), any())).thenReturn(901L);
    when(repository.upsertSearchQuery(anyLong(), any(), any())).thenReturn(701L);
    when(repository.upsertTopicWatch(anyLong(), any(), any())).thenReturn(801L);
  }

  @Test
  void seedsOneRepoWithShortTrafficWindowWithoutFullCatalog() {
    NorthstarRepoSpec spec = generator.northstarRepos().getFirst();
    NorthstarCatalogEntry entry =
        new NorthstarCatalogEntry(
            NorthstarFixtureGenerator.OWNER_GITHUB_ID,
            NorthstarFixtureGenerator.OWNER_LOGIN,
            spec,
            0);

    service.seedEntry(entry, 3);

    verify(repository).upsertOwner(NorthstarFixtureGenerator.OWNER_GITHUB_ID, "northstar");
    verify(repository).upsertRepository(eq(501L), eq(spec), any());
    verify(repository).publishAndTrack(901L, true, Instant.parse("2026-12-01T12:00:00Z"));
    verify(repository, times(3)).upsertTrafficDay(eq(901L), any());
    verify(repository, times(3)).upsertStatsDay(eq(901L), any());
    verify(repository, times(3)).replaceContributorDay(eq(901L), any());
    verify(repository, times(3 * generator.referrers().size()))
        .upsertReferrerSnapshot(eq(901L), any());
    verify(repository, times(3 * 4)).upsertPathSnapshot(eq(901L), any());
    verify(repository, times(2)).upsertSearchQuery(eq(901L), any(), any());
    verify(repository, times(2 * 3)).upsertRankDay(eq(901L), eq(701L), eq(false), any());
    verify(repository).replaceRepositoryTopics(901L, spec.topics());
    verify(repository, times(6)).upsertTopicWatch(eq(901L), any(), any());
    verify(repository, times(6 * 3)).upsertRankDay(eq(901L), eq(801L), eq(true), any());
    verify(repository, times(8)).insertGrowthEvent(eq(901L), any());
  }

  @Test
  void seedsPrivateRepoWithoutPublishingPublicFlags() {
    NorthstarRepoSpec privateRepo =
        generator.northstarRepos().stream()
            .filter(NorthstarRepoSpec::privateRepo)
            .findFirst()
            .orElseThrow();
    service.seedCatalog(
        List.of(
            new NorthstarCatalogEntry(
                NorthstarFixtureGenerator.OWNER_GITHUB_ID,
                NorthstarFixtureGenerator.OWNER_LOGIN,
                privateRepo,
                4)),
        1);

    verify(repository).publishAndTrack(901L, false, Instant.parse("2026-12-01T12:00:00Z"));
  }

  @Test
  void reusesOwnerIdAcrossTwoReposAndSkipsContributorsForOrbit() {
    List<NorthstarRepoSpec> orbit =
        List.of(
            new NorthstarRepoSpec(
                NorthstarFixtureGenerator.ORBIT_REPO_GITHUB_ID_BASE,
                NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN,
                "beacon",
                false,
                "Go",
                42,
                4,
                3,
                1,
                List.of("ops", "alerts")),
            new NorthstarRepoSpec(
                NorthstarFixtureGenerator.ORBIT_REPO_GITHUB_ID_BASE + 1,
                NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN,
                "relay",
                false,
                "TypeScript",
                28,
                3,
                2,
                0,
                List.of("events", "queue")));
    service.seedCatalog(
        List.of(
            new NorthstarCatalogEntry(
                NorthstarFixtureGenerator.ORBIT_OWNER_GITHUB_ID,
                NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN,
                orbit.get(0),
                10),
            new NorthstarCatalogEntry(
                NorthstarFixtureGenerator.ORBIT_OWNER_GITHUB_ID,
                NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN,
                orbit.get(1),
                11)),
        2);

    verify(repository, times(1))
        .upsertOwner(
            NorthstarFixtureGenerator.ORBIT_OWNER_GITHUB_ID,
            NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN);
    verify(repository, times(2)).upsertRepository(eq(501L), any(), any());
    verify(repository, never()).replaceContributorDay(anyLong(), any());
    verify(repository, atLeastOnce()).publishAndTrack(anyLong(), anyBoolean(), any());
  }
}

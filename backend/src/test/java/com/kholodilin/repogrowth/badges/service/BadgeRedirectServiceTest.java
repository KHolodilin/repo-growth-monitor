package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeClickTracker;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BadgeRedirectServiceTest {
  @Test
  void buildsServerSideDestinationsWithoutOpenRedirect() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    RepositoryService repositories = mock(RepositoryService.class);
    BadgeClickTracker clicks = mock(BadgeClickTracker.class);
    Bucket bucket =
        Bucket.builder()
            .addLimit(
                Bandwidth.builder().capacity(100).refillGreedy(100, Duration.ofMinutes(1)).build())
            .build();
    BadgeRedirectService service =
        new BadgeRedirectService(
            badges,
            clicks,
            new AppSettings("UTC", "https://app.example", null),
            new BadgesSettings(null, 100, Duration.ofMinutes(1), 1000, 30),
            bucket,
            new BadgeRedirectDestination(repositories));

    when(repositories.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "owner", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
    when(repositories.get(7L))
        .thenReturn(
            new Repository(
                7L,
                7L,
                1L,
                "repo",
                "owner/repo",
                "",
                "PUBLIC",
                "main",
                "Java",
                false,
                false,
                1,
                1,
                1,
                0,
                0,
                true,
                Instant.EPOCH,
                Instant.EPOCH,
                Instant.EPOCH,
                Instant.EPOCH,
                null,
                null,
                Instant.EPOCH,
                Instant.EPOCH));

    BadgeRecord profile =
        new BadgeRecord(
            1L,
            "p1",
            1L,
            null,
            null,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("p1")).thenReturn(Optional.of(profile));
    assertThat(service.redirect("p1", false).toString()).isEqualTo("https://app.example/owner");

    BadgeRecord repoBadge =
        new BadgeRecord(
            2L,
            "r1",
            1L,
            7L,
            null,
            BadgeType.REPOSITORY,
            BadgeTheme.LIGHT,
            Period.D7,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("r1")).thenReturn(Optional.of(repoBadge));
    assertThat(service.redirect("r1", false).toString())
        .isEqualTo("https://app.example/owner/repo");

    BadgeRecord portfolio =
        new BadgeRecord(
            3L,
            "g1",
            1L,
            null,
            null,
            BadgeType.PORTFOLIO_GROWTH,
            BadgeTheme.LIGHT,
            Period.D90,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findByPublicId("g1")).thenReturn(Optional.of(portfolio));
    assertThat(service.redirect("g1", false).toString())
        .isEqualTo("https://app.example/owner?tab=stats&period=90d");
  }
}

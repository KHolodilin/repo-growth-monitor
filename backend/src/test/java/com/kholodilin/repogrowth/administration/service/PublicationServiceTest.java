package com.kholodilin.repogrowth.administration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.OwnerObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.repogrowth.administration.model.PublicPathResolution;
import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository.PublicationRow;
import com.kholodilin.repogrowth.administration.service.BadgePublicationImpactPort.AffectedBadge;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PublicationServiceTest {

  PublicationJdbcRepository publication;
  PublicPathResolver paths;
  BadgePublicationImpactPort badges;
  CatalogSnapshotApply catalog;
  PublicationService service;
  Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

  @BeforeEach
  void setUp() {
    publication = mock(PublicationJdbcRepository.class);
    paths = mock(PublicPathResolver.class);
    badges = mock(BadgePublicationImpactPort.class);
    catalog = mock(CatalogSnapshotApply.class);
    service =
        new PublicationService(
            publication,
            new PublicationSettings(Duration.ofDays(7)),
            catalog,
            badges,
            paths,
            JsonMapper.builder().build(),
            clock);
  }

  @Test
  void eligibleAndAllowsDelegateToRepository() {
    when(publication.eligibleOwnerLogins(1L, Duration.ofDays(7))).thenReturn(List.of("acme"));
    assertThat(service.eligible(1L)).isTrue();
    when(publication.eligibleOwnerLogins(2L, Duration.ofDays(7))).thenReturn(List.of("api"));
    assertThat(service.eligible(2L)).isFalse();

    when(publication.allowedOwnerLogins(1L, PublicationModule.TRAFFIC, Duration.ofDays(7)))
        .thenReturn(List.of("acme"));
    assertThat(service.allows(1L, PublicationService.Module.TRAFFIC)).isTrue();
    assertThat(service.allows(1L, PublicationAccess.Module.TRAFFIC)).isTrue();

    when(publication.allowedOwnerLogins(3L, PublicationModule.TRAFFIC, Duration.ofDays(7)))
        .thenReturn(List.of());
    assertThat(service.allows(3L, PublicationService.Module.TRAFFIC)).isFalse();
    assertThat(service.allows(3L, PublicationAccess.Module.TRAFFIC)).isFalse();
    when(publication.allowedOwnerLogins(4L, PublicationModule.STATS, Duration.ofDays(7)))
        .thenReturn(List.of("not-a-valid-owner-route!!!"));
    assertThat(service.allows(4L, PublicationModule.STATS)).isFalse();
  }

  @Test
  void filterReadableSkipsNullAndDeniedIds() {
    when(publication.allowedOwnerLogins(1L, PublicationModule.STATS, Duration.ofDays(7)))
        .thenReturn(List.of("acme"));
    when(publication.allowedOwnerLogins(2L, PublicationModule.STATS, Duration.ofDays(7)))
        .thenReturn(List.of());
    assertThat(
            service.filterReadable(
                java.util.Arrays.asList(1L, 2L, null), PublicationAccess.Module.STATS))
        .containsExactly(1L);
    assertThat(service.filterReadable(null, PublicationAccess.Module.STATS)).isEmpty();
  }

  @Test
  void resolvePathAndLegacyDelegateToResolver() {
    PublicPathResolution resolution = new PublicPathResolution(3L, 4L, "/acme/demo", false);
    when(paths.resolve(eq("/acme/demo"), any())).thenReturn(resolution);
    assertThat(service.resolvePath("/acme/demo")).isEqualTo(resolution);
    assertThat(service.resolve("/acme/demo").canonicalPath()).isEqualTo("/acme/demo");
    assertThat(service.resolveLegacy("/acme/demo").canonicalPath()).isEqualTo("/acme/demo");
  }

  @Test
  void publishValidatesAndUpdatesFlags() {
    Map<String, Object> locked = new LinkedHashMap<>();
    locked.put("login", "acme");
    locked.put("visibility", "PUBLIC");
    locked.put("visibility_verified_at", clock.instant().minus(Duration.ofHours(1)));
    when(publication.lockRepositoryPublicationRow(9L)).thenReturn(Optional.of(locked));
    PublicationPolicy policy = new PublicationPolicy(true, true, false, false, false, false);
    service.publish(9L, policy);
    verify(publication).updatePublicationFlags(9L, true, true, false, false, false, false);

    locked.put("login", "api");
    assertThatThrownBy(() -> service.publish(9L, policy))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("reserved");
  }

  @Test
  void verifyRejectsInvalidVisibilityOrFutureObservation() {
    assertThatThrownBy(() -> service.verify(1L, 1L, "HIDDEN", clock.instant()))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.verify(1L, 1L, "PUBLIC", clock.instant().plusSeconds(60)))
        .isInstanceOf(ApiException.class);
    when(publication.updateVisibilityIfFresher(1L, 1L, "PUBLIC", clock.instant())).thenReturn(true);
    assertThat(service.verify(1L, 1L, "PUBLIC", clock.instant())).isTrue();
  }

  @Test
  void metadataUpsertsOwnerWhenVerificationPasses() {
    when(publication.updateVisibilityIfFresher(anyLong(), anyLong(), any(), any()))
        .thenReturn(false);
    service.metadata(5L, observation("acme", "demo"), clock.instant());
    verify(catalog, never()).upsertOwnerReturningId(any());

    when(publication.updateVisibilityIfFresher(eq(5L), eq(99L), eq("PUBLIC"), eq(clock.instant())))
        .thenReturn(true);
    when(catalog.upsertOwnerReturningId(any())).thenReturn(10L);
    service.metadata(5L, observation("acme", "demo"), clock.instant());
    verify(publication).updateRepositoryOwnerAndName(10L, "demo", 5L, 99L);
  }

  @Test
  void adminPublicationComputesEffectiveFlagsAndBlockReasons() {
    PublicationRow blocked =
        new PublicationRow(
            1L, 2L, "/acme/demo", "api", 3L, true, true, true, true, true, true, "PRIVATE", null);
    when(publication.publicationAdminRow(1L)).thenReturn(Optional.of(blocked));
    var admin = service.adminPublication(1L);
    assertThat(admin.publishable()).isFalse();
    assertThat(admin.effective().dashboard()).isFalse();
    assertThat(admin.blockReasons()).isNotEmpty();

    PublicationRow publishable =
        new PublicationRow(
            1L,
            2L,
            "/acme/demo",
            "acme",
            4L,
            true,
            true,
            false,
            false,
            false,
            false,
            "PUBLIC",
            clock.instant().minus(Duration.ofHours(2)));
    when(publication.publicationAdminRow(1L)).thenReturn(Optional.of(publishable));
    var ready = service.adminPublication(1L);
    assertThat(ready.publishable()).isTrue();
    assertThat(ready.effective().traffic()).isTrue();
    assertThat(ready.effective().stats()).isFalse();
  }

  @Test
  void impactAndApplyRequireOwnerRevisionAndStableFingerprint() {
    PublicationRow row =
        new PublicationRow(
            7L,
            20L,
            "/acme/demo",
            "acme",
            2L,
            false,
            false,
            false,
            false,
            false,
            false,
            "PUBLIC",
            clock.instant().minus(Duration.ofHours(1)));
    when(publication.publicationAdminRow(7L)).thenReturn(Optional.of(row));
    PublicationPolicy proposed = new PublicationPolicy(true, false, false, false, false, false);
    when(badges.findAffected(eq(20L), eq(7L), any(), eq(proposed), eq(false)))
        .thenReturn(List.of());
    var impact = service.impact(7L, 20L, proposed, 2L);
    assertThat(impact.revision()).isEqualTo(2L);
    assertThat(impact.fingerprint()).isNotBlank();

    assertThatThrownBy(() -> service.impact(7L, 99L, proposed, 2L))
        .isInstanceOf(ApiException.class);

    when(badges.findAffected(eq(20L), eq(7L), any(), eq(proposed), eq(true))).thenReturn(List.of());
    Map<String, Object> locked = new LinkedHashMap<>();
    locked.put("login", "acme");
    locked.put("visibility", "PUBLIC");
    locked.put("visibility_verified_at", clock.instant().minus(Duration.ofHours(1)));
    when(publication.lockRepositoryPublicationRow(7L)).thenReturn(Optional.of(locked));
    var apply = service.apply(7L, proposed, 2L, impact.fingerprint(), List.of(), 1L, 20L, "req-1");
    assertThat(apply.publication().publishable()).isTrue();
    verify(badges).unpublish(List.of(), 1L, "req-1");
  }

  @Test
  void applyRejectsChangedImpactFingerprint() {
    PublicationRow row =
        new PublicationRow(
            7L,
            20L,
            "/acme/demo",
            "acme",
            2L,
            false,
            false,
            false,
            false,
            false,
            false,
            "PUBLIC",
            clock.instant().minus(Duration.ofHours(1)));
    when(publication.publicationAdminRow(7L)).thenReturn(Optional.of(row));
    PublicationPolicy proposed = new PublicationPolicy(true, false, false, false, false, false);
    AffectedBadge badge =
        new AffectedBadge(1L, "b-1", "Badge", "shield", 3L, Set.of(PublicationModule.TRAFFIC));
    when(badges.findAffected(eq(20L), eq(7L), any(), eq(proposed), anyBoolean()))
        .thenReturn(List.of(badge));
    var impact = service.impact(7L, 20L, proposed, 2L);
    assertThatThrownBy(() ->
            service.apply(
                7L, proposed, 2L, "stale", List.of(badge.confirmation()), 1L, 20L, "req-2"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("impact changed");
    assertThat(impact.affectedBadges()).hasSize(1);
  }

  @Test
  void remainingAdminAndApplyGuardsCoverRevisionPolicyAndConfirmations() {
    PublicationRow row =
        new PublicationRow(
            7L,
            20L,
            "/acme/demo",
            "acme",
            2L,
            true,
            true,
            true,
            true,
            true,
            true,
            "PUBLIC",
            clock.instant().minus(Duration.ofHours(1)));
    when(publication.publicationAdminRow(7L)).thenReturn(Optional.of(row));
    PublicationPolicy proposed = new PublicationPolicy(false, false, false, false, false, false);
    when(badges.findAffected(eq(20L), eq(7L), any(), eq(proposed), anyBoolean()))
        .thenReturn(List.of());
    assertThatThrownBy(() -> service.impact(7L, 20L, proposed, 9L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("revision");
    assertThatThrownBy(() -> service.impact(7L, 20L, null, 2L))
        .isInstanceOf(ApiException.class);

    var impact = service.impact(7L, 20L, proposed, 2L);
    assertThatThrownBy(
            () -> service.apply(7L, proposed, 9L, impact.fingerprint(), List.of(), 1L, 20L, "req"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("revision");
    assertThatThrownBy(
            () ->
                service.apply(
                    7L, proposed, 2L, impact.fingerprint(), null, 1L, 20L, "x".repeat(129)))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Request ID");

    Map<String, Object> locked = new LinkedHashMap<>();
    locked.put("login", "acme");
    locked.put("visibility", "PUBLIC");
    locked.put("visibility_verified_at", clock.instant().minus(Duration.ofHours(1)));
    when(publication.lockRepositoryPublicationRow(7L)).thenReturn(Optional.of(locked));
    var applied =
        service.apply(7L, proposed, 2L, impact.fingerprint(), null, 1L, 20L, null);
    verify(publication).updatePublicationFlags(7L, false, false, false, false, false, false);
    assertThat(applied.publication().revision()).isEqualTo(2L);
  }

  @Test
  void blockReasonsCoverFutureAndExpiredVerification() {
    PublicationRow future =
        new PublicationRow(
            1L,
            2L,
            "/acme/demo",
            "acme",
            3L,
            true,
            false,
            false,
            false,
            false,
            false,
            "PUBLIC",
            clock.instant().plus(Duration.ofHours(1)));
    when(publication.publicationAdminRow(1L)).thenReturn(Optional.of(future));
    assertThat(service.adminPublication(1L).blockReasons())
        .contains(com.kholodilin.repogrowth.administration.model.PublicationAdminView.BlockReason
            .VISIBILITY_VERIFICATION_IN_FUTURE);

    PublicationRow expired =
        new PublicationRow(
            1L,
            2L,
            "/acme/demo",
            "acme",
            3L,
            true,
            false,
            false,
            false,
            false,
            false,
            "PUBLIC",
            clock.instant().minus(Duration.ofDays(30)));
    when(publication.publicationAdminRow(1L)).thenReturn(Optional.of(expired));
    assertThat(service.adminPublication(1L).blockReasons())
        .contains(com.kholodilin.repogrowth.administration.model.PublicationAdminView.BlockReason
            .VISIBILITY_VERIFICATION_EXPIRED);
  }

  @Test
  void metadataSkipsOwnerUpdateWhenRemoteOwnerMissing() {
    when(publication.updateVisibilityIfFresher(eq(5L), eq(99L), eq("PUBLIC"), eq(clock.instant())))
        .thenReturn(true);
    RepositoryObservation remote = observation("acme", "demo");
    RepositoryObservation withoutOwner =
        new RepositoryObservation(
            remote.githubId(),
            remote.name(),
            remote.fullName(),
            remote.description(),
            remote.privateRepository(),
            remote.visibility(),
            remote.defaultBranch(),
            remote.language(),
            remote.fork(),
            remote.archived(),
            remote.stars(),
            remote.watchers(),
            remote.forks(),
            remote.openIssues(),
            remote.htmlUrl(),
            remote.createdAt(),
            remote.updatedAt(),
            remote.pushedAt(),
            null,
            remote.topics(),
            remote.homepage(),
            remote.licenseKey());
    service.metadata(5L, withoutOwner, clock.instant());
    verify(catalog, never()).upsertOwnerReturningId(any());
    assertThatThrownBy(() -> service.verify(1L, 1L, "PUBLIC", null))
        .isInstanceOf(ApiException.class);
    assertThat(service.filterReadable(List.of(), PublicationAccess.Module.STATS)).isEmpty();
  }

  @Test
  void policyAndModuleAliasesRoundTrip() {
    PublicationService.Policy policy =
        PublicationService.Policy.from(
            new PublicationPolicy(true, false, true, false, true, false));
    assertThat(policy.toModel().stats()).isTrue();
    assertThat(PublicationService.Module.GROWTH_EVENTS.toModel().name()).isEqualTo("GROWTH_EVENTS");
    assertThat(service.allows(1L, PublicationService.Module.DASHBOARD)).isFalse();
  }

  private static RepositoryObservation observation(String owner, String name) {
    return new RepositoryObservation(
        "99",
        name,
        owner + "/" + name,
        "d",
        false,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10L,
        2L,
        1L,
        0L,
        "https://github.com/" + owner + "/" + name,
        Instant.parse("2026-01-01T00:00:00Z"),
        Instant.parse("2026-11-01T00:00:00Z"),
        Instant.parse("2026-11-01T00:00:00Z"),
        new OwnerObservation("10", owner, "User", null, null),
        List.of(),
        null,
        null);
  }
}

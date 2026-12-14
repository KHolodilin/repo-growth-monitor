package com.kholodilin.repogrowth.administration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.model.PublicPathResolution;
import com.kholodilin.repogrowth.administration.repository.PublicationJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PublicPathResolverTest {

  PublicationJdbcRepository publication;
  PublicPathResolver resolver;

  @BeforeEach
  void setUp() {
    publication = mock(PublicationJdbcRepository.class);
    resolver = new PublicPathResolver(publication, new PublicationSettings(Duration.ofDays(7)));
  }

  @Test
  void rejectsInvalidPaths() {
    assertThatThrownBy(() -> resolver.resolve("acme", id -> true)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> resolver.resolve("/api", id -> true)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> resolver.resolve("/acme/bad name", id -> true))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void resolvesOwnerPathWithCanonicalRedirect() {
    Map<String, Object> owner = ownerRow(10L, "Acme");
    when(publication.findOwnersByLogin("acme")).thenReturn(List.of(owner));
    when(publication.countEligibleRepositories(10L, Duration.ofDays(7))).thenReturn(2L);
    PublicPathResolution resolution = resolver.resolve("/acme", id -> true);
    assertThat(resolution.ownerId()).isEqualTo(10L);
    assertThat(resolution.repositoryId()).isNull();
    assertThat(resolution.canonicalPath()).isEqualTo("/Acme");
    assertThat(resolution.redirect()).isTrue();
  }

  @Test
  void resolvesRepositoryThroughAliasWhenCurrentOwnerMissing() {
    when(publication.findOwnersByLogin("legacy")).thenReturn(List.of());
    when(publication.findOwnersByAlias("legacy")).thenReturn(List.of(ownerRow(12L, "acme")));
    when(publication.findRepositoryIdsByPathAlias("legacy", "demo")).thenReturn(List.of(55L));
    when(publication.repositoryCanonicalPathParts(55L))
        .thenReturn(Map.of("owner_id", 12L, "login", "acme", "name", "demo"));
    PublicPathResolution resolution = resolver.resolve("/legacy/demo", id -> id == 55L);
    assertThat(resolution.repositoryId()).isEqualTo(55L);
    assertThat(resolution.canonicalPath()).isEqualTo("/acme/demo");
  }

  @Test
  void prefersCurrentOwnerRepositoryLookupOverAlias() {
    when(publication.findOwnersByLogin("acme")).thenReturn(List.of(ownerRow(10L, "acme")));
    when(publication.findRepositoryIdsByOwnerAndName(10L, "demo")).thenReturn(List.of(77L));
    when(publication.repositoryCanonicalPathParts(77L))
        .thenReturn(Map.of("owner_id", 10L, "login", "acme", "name", "demo"));
    PublicPathResolution resolution = resolver.resolve("/acme/demo", id -> true);
    assertThat(resolution.repositoryId()).isEqualTo(77L);
    assertThat(resolution.redirect()).isFalse();
  }

  @Test
  void fallsBackToOwnerScopedAliasLookup() {
    when(publication.findOwnersByLogin("old")).thenReturn(List.of());
    when(publication.findOwnersByAlias("old")).thenReturn(List.of(ownerRow(15L, "northstar")));
    when(publication.findRepositoryIdsByPathAlias(anyString(), anyString())).thenReturn(List.of());
    when(publication.findRepositoryIdsByOwnerAndName(15L, "pulse")).thenReturn(List.of());
    when(publication.findRepositoryIdsByOwnerAndAliasName(15L, "pulse")).thenReturn(List.of(88L));
    when(publication.repositoryCanonicalPathParts(88L))
        .thenReturn(Map.of("owner_id", 15L, "login", "northstar", "name", "pulse-board"));
    PublicPathResolution resolution = resolver.resolve("/old/pulse", id -> true);
    assertThat(resolution.repositoryId()).isEqualTo(88L);
    assertThat(resolution.canonicalPath()).isEqualTo("/northstar/pulse-board");
  }

  @Test
  void trailingSlashOwnerMissAndReservedCanonicalLoginAreRejected() {
    assertThatThrownBy(() -> resolver.resolve(null, id -> true)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> resolver.resolve("/acme/demo/extra", id -> true))
        .isInstanceOf(ApiException.class);
    when(publication.findOwnersByLogin("ghost")).thenReturn(List.of());
    when(publication.findOwnersByAlias("ghost")).thenReturn(List.of());
    assertThatThrownBy(() -> resolver.resolve("/ghost", id -> true))
        .isInstanceOf(ApiException.class);

    when(publication.findOwnersByLogin("acme")).thenReturn(List.of(ownerRow(10L, "acme")));
    when(publication.countEligibleRepositories(10L, Duration.ofDays(7))).thenReturn(0L);
    assertThatThrownBy(() -> resolver.resolve("/acme/", id -> true))
        .isInstanceOf(ApiException.class);

    when(publication.findOwnersByLogin("acme")).thenReturn(List.of(ownerRow(10L, "api")));
    when(publication.countEligibleRepositories(10L, Duration.ofDays(7))).thenReturn(3L);
    assertThatThrownBy(() -> resolver.resolve("/acme", id -> true))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void currentOwnerWithoutRepositoryDoesNotFallThroughWhenLookupEmpty() {
    when(publication.findOwnersByLogin("acme")).thenReturn(List.of(ownerRow(10L, "acme")));
    when(publication.findRepositoryIdsByOwnerAndName(10L, "missing")).thenReturn(List.of());
    when(publication.findRepositoryIdsByPathAlias("acme", "missing")).thenReturn(List.of());
    assertThatThrownBy(() -> resolver.resolve("/acme/missing", id -> true))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void aliasOwnerFallsBackToCanonicalRepositoryName() {
    when(publication.findOwnersByLogin("old")).thenReturn(List.of());
    when(publication.findOwnersByAlias("old")).thenReturn(List.of(ownerRow(15L, "northstar")));
    when(publication.findRepositoryIdsByPathAlias("old", "pulse")).thenReturn(List.of());
    when(publication.findRepositoryIdsByOwnerAndName(15L, "pulse")).thenReturn(List.of(88L));
    when(publication.repositoryCanonicalPathParts(88L))
        .thenReturn(Map.of("owner_id", 15L, "login", "northstar", "name", "pulse"));
    PublicPathResolution resolution = resolver.resolve("/old/pulse", id -> true);
    assertThat(resolution.repositoryId()).isEqualTo(88L);
    assertThat(resolution.redirect()).isTrue();
  }

  @Test
  void requiresSingleEligibleRepositoryMatch() {
    when(publication.findOwnersByLogin("acme")).thenReturn(List.of(ownerRow(10L, "acme")));
    when(publication.findRepositoryIdsByOwnerAndName(10L, "demo")).thenReturn(List.of(1L, 2L));
    assertThatThrownBy(() -> resolver.resolve("/acme/demo", id -> true))
        .isInstanceOf(ApiException.class);
    when(publication.findRepositoryIdsByOwnerAndName(10L, "demo")).thenReturn(List.of(1L));
    assertThatThrownBy(() -> resolver.resolve("/acme/demo", id -> false))
        .isInstanceOf(ApiException.class);
  }

  private static Map<String, Object> ownerRow(long id, String login) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", id);
    row.put("login", login);
    return row;
  }
}

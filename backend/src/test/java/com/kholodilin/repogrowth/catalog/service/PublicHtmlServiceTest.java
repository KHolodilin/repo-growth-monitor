package com.kholodilin.repogrowth.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.repository.PublicHtmlJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PublicHtmlServiceTest {

  PublicationAccess policy;
  PublicHtmlJdbcRepository reads;
  PublicHtmlService service;

  @BeforeEach
  void setUp() {
    policy = mock(PublicationAccess.class);
    reads = mock(PublicHtmlJdbcRepository.class);
    service = new PublicHtmlService(policy, new PublicationSettings(Duration.ofHours(24)), reads);
  }

  @Test
  void resolveDelegatesToPolicy() {
    var resolved = new PublicationAccess.Resolved(1L, 2L, "/acme/demo", false);
    when(policy.resolve("/acme/demo")).thenReturn(resolved);
    assertThat(service.resolve("/acme/demo")).isSameAs(resolved);
  }

  @Test
  void scopeUsesModuleFlagAndAge() {
    when(policy.resolve("/acme/demo"))
        .thenReturn(new PublicationAccess.Resolved(9L, 13L, "/acme/demo", false));
    when(reads.scopedRepositoryIds(
            9L, 13L, "public_traffic_enabled", Duration.ofHours(24).toMillis()))
        .thenReturn(List.of(13L));
    assertThat(service.scope("acme", "demo", PublicationAccess.Module.TRAFFIC))
        .containsExactly(13L);

    when(policy.resolve("/acme"))
        .thenReturn(new PublicationAccess.Resolved(9L, null, "/acme", false));
    when(reads.scopedRepositoryIds(eq(9L), eq(null), eq("public_dashboard_enabled"), anyLong()))
        .thenReturn(List.of(13L, 14L));
    assertThat(service.scope("acme", null, PublicationAccess.Module.DASHBOARD))
        .containsExactly(13L, 14L);
  }

  @Test
  void scopeCoversAllModuleFlagsAndThrowsWhenEmpty() {
    when(policy.resolve(anyString()))
        .thenReturn(new PublicationAccess.Resolved(1L, 2L, "/o/r", false));
    when(reads.scopedRepositoryIds(anyLong(), anyLong(), anyString(), anyLong()))
        .thenReturn(List.of(2L));

    for (PublicationAccess.Module module : PublicationAccess.Module.values()) {
      assertThat(service.scope("o", "r", module)).containsExactly(2L);
    }
    verify(reads)
        .scopedRepositoryIds(1L, 2L, "public_stats_enabled", Duration.ofHours(24).toMillis());
    verify(reads)
        .scopedRepositoryIds(1L, 2L, "public_search_enabled", Duration.ofHours(24).toMillis());
    verify(reads)
        .scopedRepositoryIds(1L, 2L, "public_topics_enabled", Duration.ofHours(24).toMillis());
    verify(reads)
        .scopedRepositoryIds(
            1L, 2L, "public_growth_events_enabled", Duration.ofHours(24).toMillis());

    when(reads.scopedRepositoryIds(anyLong(), anyLong(), anyString(), anyLong()))
        .thenReturn(List.of());
    assertThatThrownBy(() -> service.scope("o", "r", PublicationAccess.Module.DASHBOARD))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Page not found");
  }

  @Test
  void validateDefinitionRequiresParentInDashboardScope() {
    when(policy.resolve("/acme/demo"))
        .thenReturn(new PublicationAccess.Resolved(1L, 13L, "/acme/demo", false));
    when(reads.parentDefinitionOrRun(false, 55L, false))
        .thenReturn(List.of(Map.of("repository_id", 13L, "definition", 55L)));
    when(policy.allows(13L, PublicationAccess.Module.SEARCH)).thenReturn(true);
    when(reads.scopedRepositoryIds(
            1L, 13L, "public_dashboard_enabled", Duration.ofHours(24).toMillis()))
        .thenReturn(List.of(13L));

    service.validateDefinition("acme", "demo", false, 55L);

    when(reads.scopedRepositoryIds(anyLong(), anyLong(), anyString(), anyLong()))
        .thenReturn(List.of(99L));
    assertThatThrownBy(() -> service.validateDefinition("acme", "demo", false, 55L))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void parentRejectsMissingRowsAndIneligibleModules() {
    when(reads.parentDefinitionOrRun(true, 7L, false)).thenReturn(List.of());
    assertThatThrownBy(() -> service.validateDefinition("acme", "demo", true, 7L))
        .isInstanceOf(ApiException.class);

    when(policy.resolve(anyString()))
        .thenReturn(new PublicationAccess.Resolved(1L, 13L, "/acme/demo", false));
    when(reads.parentDefinitionOrRun(true, 8L, false))
        .thenReturn(List.of(Map.of("repository_id", 13L, "definition", 8L)));
    when(policy.allows(13L, PublicationAccess.Module.TOPICS)).thenReturn(false);
    assertThatThrownBy(() -> service.validateDefinition("acme", "demo", true, 8L))
        .isInstanceOf(ApiException.class);

    when(reads.parentDefinitionOrRun(false, 9L, false))
        .thenReturn(List.of(Map.of("repository_id", 13L, "definition", 9L)));
    when(policy.allows(13L, PublicationAccess.Module.SEARCH)).thenReturn(false);
    assertThatThrownBy(() -> service.validateDefinition("acme", "demo", false, 9L))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void validateTopicRejectsBlankMissingAndReturnsId() {
    assertThatThrownBy(() -> service.validateTopic("acme", "demo", " "))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.validateTopic("acme", "demo", null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.validateTopic("acme", "demo", "x".repeat(201)))
        .isInstanceOf(ApiException.class);

    when(policy.resolve("/acme/demo"))
        .thenReturn(new PublicationAccess.Resolved(1L, 13L, "/acme/demo", false));
    when(reads.scopedRepositoryIds(
            1L, 13L, "public_topics_enabled", Duration.ofHours(24).toMillis()))
        .thenReturn(List.of(13L));
    when(reads.topicWatchByTopic(List.of(13L), "java")).thenReturn(List.of());
    assertThatThrownBy(() -> service.validateTopic("acme", "demo", "java"))
        .isInstanceOf(ApiException.class);

    when(reads.topicWatchByTopic(List.of(13L), "java")).thenReturn(List.of(Map.of("id", 42)));
    assertThat(service.validateTopic("acme", "demo", "java")).isEqualTo(42L);
  }
}

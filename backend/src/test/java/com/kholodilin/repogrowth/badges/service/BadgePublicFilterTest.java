package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.catalog.model.Repository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BadgePublicFilterTest {
  @Test
  void filtersDashboardBeforeTrafficSubset() {
    PublicationService publication = mock(PublicationService.class);
    BadgePublicFilter filter = new BadgePublicFilter(publication);
    Repository a = repo(1);
    Repository b = repo(2);
    when(publication.allows(1L, PublicationService.Module.DASHBOARD)).thenReturn(true);
    when(publication.allows(2L, PublicationService.Module.DASHBOARD)).thenReturn(false);
    when(publication.allows(1L, PublicationService.Module.TRAFFIC)).thenReturn(false);
    when(publication.allows(1L, PublicationService.Module.STATS)).thenReturn(false);

    assertThat(filter.filterDashboard(List.of(a, b))).containsExactly(a);
    assertThat(filter.filterForMetric(List.of(a, b), BadgeMetric.VIEWS)).isEmpty();
    when(publication.allows(1L, PublicationService.Module.TRAFFIC)).thenReturn(true);
    assertThat(filter.filterForMetric(List.of(a, b), BadgeMetric.VIEWS)).containsExactly(a);
    assertThat(filter.filterForMetric(List.of(a, b), BadgeMetric.STARS)).isEmpty();
    assertThat(filter.filterForMetric(List.of(a, b), BadgeMetric.STARS_GAINED)).isEmpty();
    when(publication.allows(1L, PublicationService.Module.STATS)).thenReturn(true);
    assertThat(filter.filterForMetric(List.of(a, b), BadgeMetric.STARS)).containsExactly(a);
    assertThat(filter.filterForMetric(List.of(a, b), BadgeMetric.STARS_GAINED)).containsExactly(a);
    assertThat(filter.filterForMetric(List.of(a, b), null)).containsExactly(a);
    assertThat(filter.ids(List.of(a, b))).containsExactly(1L, 2L);
    assertThat(filter.allowsDashboard(1L)).isTrue();
    assertThat(filter.allowsTraffic(1L)).isTrue();
    assertThat(filter.allowsStats(1L)).isTrue();
  }

  private static Repository repo(long id) {
    return new Repository(
        id,
        id,
        9L,
        "r" + id,
        "o/r" + id,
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
        Instant.EPOCH);
  }
}

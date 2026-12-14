package com.kholodilin.repogrowth.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.model.PublishedOwnerDirectoryRow;
import com.kholodilin.repogrowth.catalog.repository.OwnerDirectoryReadModel;
import com.kholodilin.repogrowth.catalog.repository.PublicHtmlJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OwnerDirectoryServiceTest {

  OwnerDirectoryReadModel readModel;
  PublicHtmlJdbcRepository htmlReads;
  OwnerDirectoryService service;

  @BeforeEach
  void setUp() {
    readModel = mock(OwnerDirectoryReadModel.class);
    htmlReads = mock(PublicHtmlJdbcRepository.class);
    service =
        new OwnerDirectoryService(
            readModel, htmlReads, new PublicationSettings(Duration.ofHours(12)));
  }

  @Test
  void listMapsOwnerRows() {
    when(readModel.list("acme"))
        .thenReturn(List.of(new OwnerDirectoryReadModel.OwnerRow(1L, "acme", List.of(13L, 14L))));
    assertThat(service.list("acme"))
        .containsExactly(new OwnerDirectoryService.OwnerRow(1L, "acme", List.of(13L, 14L)));
  }

  @Test
  void directoryValidatesSortOrderOffsetAndLimit() {
    assertThatThrownBy(() -> service.directory("unknown", "asc", 0, 10))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.directory("owner", "sideways", 0, 10))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.directory("owner", "asc", -1, 10))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.directory("owner", "asc", 10001, 10))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.directory("owner", "asc", 0, 0))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.directory("owner", "asc", 0, 101))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void directoryPagesTypedRowsAndDropsTheLookaheadRow() {
    PublishedOwnerDirectoryRow first = row(11L, "acme");
    PublishedOwnerDirectoryRow second = row(12L, "beta");
    PublishedOwnerDirectoryRow third = row(13L, "gamma");
    when(htmlReads.ownersDirectory(
            eq("login"), eq("asc"), eq(0L), eq(3), eq(Duration.ofHours(12).toMillis()), anySet()))
        .thenReturn(List.of(first, second, third));

    OwnerDirectoryService.DirectoryPage page = service.directory("owner", "asc", 0, 2);
    assertThat(page.items()).containsExactly(first, second);
    assertThat(page.nextCursor()).isEqualTo("2");

    when(htmlReads.ownersDirectory(
            anyString(), anyString(), anyLong(), anyInt(), anyLong(), anySet()))
        .thenReturn(List.of(first));
    OwnerDirectoryService.DirectoryPage last = service.directory("stars", "desc", 5, 10);
    assertThat(last.nextCursor()).isNull();
    assertThat(last.items()).containsExactly(first);
  }

  private static PublishedOwnerDirectoryRow row(long ownerId, String login) {
    return new PublishedOwnerDirectoryRow(
        ownerId, login, "USER", "/" + login, 2L, 11L, null, null, true, null, null);
  }
}

package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.CollectionRequestJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.search.service.SearchCollectionSupport;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

class CollectionRequestServiceRefreshTest {

  @Test
  void refreshWithoutAVaultNeverBuildsAnUnauthorizedDiscoverJob() {
    CollectionRequestJdbcRepository requests = mock(CollectionRequestJdbcRepository.class);
    when(requests.discoverySeedRepositoryIds()).thenReturn(List.of());
    CollectionRequestService service =
        new CollectionRequestService(
            requests,
            mock(PlatformTransactionManager.class),
            mock(OrchestrationSettings.class),
            mock(CatalogSnapshotApply.class),
            mock(SearchCollectionSupport.class),
            mock(TopicWatchSync.class),
            mock(GrowthEventApply.class),
            mock(JsonMapper.class),
            new CollectorSearchSettings("best_match", "desc"));

    assertThatThrownBy(() -> service.refresh(LocalDate.of(2026, 11, 22)))
        .isInstanceOf(ApiException.class)
        .hasMessage("Configure a credential before refreshing repositories");
  }
}

package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CollectionRequestGuardsTest {
  private final CollectionRequests requests = mock(CollectionRequests.class);
  private final CollectionRequestGuards guards = new CollectionRequestGuards(requests);

  @Test
  void supersedeSkippedWhenNotActive() {
    assertThat(guards.supersedeIfExpired(1L, false)).isFalse();
    verify(requests, never()).hasLiveInFlightWork(anyLong());
  }

  @Test
  void supersedeSkippedWhenLiveInFlight() {
    when(requests.hasLiveInFlightWork(9L)).thenReturn(true);
    assertThat(guards.supersedeIfExpired(9L, true)).isFalse();
    verify(requests, never()).forceCancelRequest(anyLong());
  }

  @Test
  void supersedeCancelsOpenTasksAndRequest() {
    UUID attempt = UUID.randomUUID();
    when(requests.hasLiveInFlightWork(9L)).thenReturn(false);
    when(requests.openTasksForRequest(9L)).thenReturn(List.of(new OpenCollectionTask(3L, attempt)));

    assertThat(guards.supersedeIfExpired(9L, true)).isTrue();

    verify(requests).cancelAttempt(attempt);
    verify(requests).blockDispatch(attempt, OrchestrationStates.LAST_ERROR_DEADLINE);
    verify(requests).cancelTask(3L);
    verify(requests).forceCancelRequest(9L);
  }

  @Test
  void skipExistingSucceeded() {
    LatestCollectionTask existing = new LatestCollectionTask(1L, "SUCCEEDED", null, null);
    assertThat(CollectionRequestGuards.skipExisting(existing, null)).isTrue();
  }

  @Test
  void skipExistingOpenMatchingAuthority() {
    UUID ctx = UUID.randomUUID();
    LatestCollectionTask existing = new LatestCollectionTask(1L, "READY", null, ctx);
    AuthorizationScope authority = new AuthorizationScope(ctx.toString(), "github-main");
    assertThat(CollectionRequestGuards.skipExisting(existing, authority)).isTrue();
  }

  @Test
  void skipExistingOpenMismatchedAuthority() {
    LatestCollectionTask existing = new LatestCollectionTask(1L, "READY", null, UUID.randomUUID());
    AuthorizationScope authority =
        new AuthorizationScope(UUID.randomUUID().toString(), "github-main");
    assertThat(CollectionRequestGuards.skipExisting(existing, authority)).isFalse();
  }

  @Test
  void skipExistingClosedState() {
    LatestCollectionTask existing = new LatestCollectionTask(1L, "FAILED", null, null);
    assertThat(CollectionRequestGuards.skipExisting(existing, null)).isFalse();
  }

  @Test
  void skipExistingNullAuthorityMatchesNullContext() {
    LatestCollectionTask existing = new LatestCollectionTask(1L, "RUNNING", null, null);
    assertThat(CollectionRequestGuards.skipExisting(existing, null)).isTrue();
  }
}

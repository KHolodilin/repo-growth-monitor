package com.kholodilin.repogrowth.collection.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.repository.CollectionCredentialCancellations;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CollectionWorkCancellerImplTest {

  CollectionCredentialCancellations cancellations;
  CollectionRequests requests;
  CollectionRequestCreation creation;
  CollectionWorkCancellerImpl canceller;

  @BeforeEach
  void setUp() {
    cancellations = mock(CollectionCredentialCancellations.class);
    requests = mock(CollectionRequests.class);
    creation = mock(CollectionRequestCreation.class);
    canceller = new CollectionWorkCancellerImpl(cancellations, requests, creation);
  }

  @Test
  void cancelForCredentialRefCancelsAttemptsBlocksDispatchThenTasksAndRequests() {
    canceller.cancelForCredentialRef("owner-2");
    var inOrder = org.mockito.Mockito.inOrder(cancellations);
    inOrder.verify(cancellations).cancelActiveAttemptsForCredentialRef("owner-2");
    inOrder.verify(cancellations).blockDispatchForCredentialRef("owner-2");
    inOrder.verify(cancellations).cancelActiveTasksForCredentialRef("owner-2");
    inOrder.verify(cancellations).cancelActiveRequestsForCredentialRef("owner-2");
    verifyNoMoreInteractions(cancellations);
  }

  @Test
  void cancelForOwnerRepositoriesBlocksDispatchAfterAttempts() {
    canceller.cancelForOwnerRepositories(9L);
    var inOrder = org.mockito.Mockito.inOrder(cancellations);
    inOrder.verify(cancellations).cancelActiveAttemptsForOwnerRepositories(9L);
    inOrder.verify(cancellations).blockDispatchForOwnerRepositories(9L);
    inOrder.verify(cancellations).cancelActiveTasksForOwnerRepositories(9L);
    inOrder.verify(cancellations).cancelActiveRequestsForOwnerRepositories(9L);
    verifyNoMoreInteractions(cancellations);
  }

  @Test
  void replaceStaleRepositoryWorkClosesOpenTasksAndRequeues() {
    UUID attempt = UUID.randomUUID();
    when(requests.openTasksForRepository(8L))
        .thenReturn(List.of(new OpenCollectionTask(11L, attempt)));

    canceller.replaceStaleRepositoryWork(8L);

    verify(requests).advisoryLock(8L);
    verify(requests).cancelAttempt(attempt);
    verify(requests).blockDispatch(attempt, "STALE_BINDING");
    verify(requests).cancelTask(11L);
    verify(creation).requeueActiveRepository(8L);
  }
}

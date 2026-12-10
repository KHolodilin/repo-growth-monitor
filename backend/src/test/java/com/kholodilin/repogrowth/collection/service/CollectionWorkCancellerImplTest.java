package com.kholodilin.repogrowth.collection.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.kholodilin.repogrowth.collection.repository.CollectionCredentialCancelJdbcRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CollectionWorkCancellerImplTest {

  CollectionCredentialCancelJdbcRepository cancellations;
  CollectionWorkCancellerImpl canceller;

  @BeforeEach
  void setUp() {
    cancellations = mock(CollectionCredentialCancelJdbcRepository.class);
    canceller = new CollectionWorkCancellerImpl(cancellations);
  }

  @Test
  void cancelForCredentialRefCancelsAttemptsTasksAndRequestsInOrder() {
    canceller.cancelForCredentialRef("owner-2");
    var inOrder = org.mockito.Mockito.inOrder(cancellations);
    inOrder.verify(cancellations).cancelActiveAttemptsForCredentialRef("owner-2");
    inOrder.verify(cancellations).cancelActiveTasksForCredentialRef("owner-2");
    inOrder.verify(cancellations).cancelActiveRequestsForCredentialRef("owner-2");
    verifyNoMoreInteractions(cancellations);
  }

  @Test
  void cancelForOwnerRepositoriesLeavesUnrelatedCredentialRefsUntouched() {
    canceller.cancelForOwnerRepositories(9L);
    verify(cancellations).cancelActiveAttemptsForOwnerRepositories(9L);
    verify(cancellations).cancelActiveTasksForOwnerRepositories(9L);
    verify(cancellations).cancelActiveRequestsForOwnerRepositories(9L);
    verifyNoMoreInteractions(cancellations);
  }
}

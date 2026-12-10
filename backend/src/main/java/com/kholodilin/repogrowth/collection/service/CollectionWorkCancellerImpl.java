package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.repository.CollectionCredentialCancelJdbcRepository;
import com.kholodilin.repogrowth.credentials.service.CollectionWorkCanceller;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Collection-owned implementation of credential-driven work cancellation. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class CollectionWorkCancellerImpl implements CollectionWorkCanceller {
  private final CollectionCredentialCancelJdbcRepository cancellations;

  @Override
  public void cancelForCredentialRef(String credentialRef) {
    cancellations.cancelActiveAttemptsForCredentialRef(credentialRef);
    cancellations.cancelActiveTasksForCredentialRef(credentialRef);
    cancellations.cancelActiveRequestsForCredentialRef(credentialRef);
  }

  @Override
  public void cancelForOwnerRepositories(long ownerId) {
    cancellations.cancelActiveAttemptsForOwnerRepositories(ownerId);
    cancellations.cancelActiveTasksForOwnerRepositories(ownerId);
    cancellations.cancelActiveRequestsForOwnerRepositories(ownerId);
  }
}

package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.repository.CollectionCredentialCancellations;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.credentials.service.CollectionWorkCanceller;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Collection-owned implementation of credential-driven work cancellation. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(
    name = {"rgm.credentials.enabled", "rgm.orchestration.enabled"},
    havingValue = "true")
public class CollectionWorkCancellerImpl implements CollectionWorkCanceller {
  private final CollectionCredentialCancellations cancellations;
  private final CollectionRequests requests;
  private final CollectionRequestCreation creation;

  @Override
  public void cancelForCredentialRef(String credentialRef) {
    cancellations.cancelActiveAttemptsForCredentialRef(credentialRef);
    cancellations.blockDispatchForCredentialRef(credentialRef);
    cancellations.cancelActiveTasksForCredentialRef(credentialRef);
    cancellations.cancelActiveRequestsForCredentialRef(credentialRef);
  }

  @Override
  public void cancelForOwnerRepositories(long ownerId) {
    cancellations.cancelActiveAttemptsForOwnerRepositories(ownerId);
    cancellations.blockDispatchForOwnerRepositories(ownerId);
    cancellations.cancelActiveTasksForOwnerRepositories(ownerId);
    cancellations.cancelActiveRequestsForOwnerRepositories(ownerId);
  }

  @Override
  public void replaceStaleRepositoryWork(long repositoryId) {
    requests.advisoryLock(repositoryId);
    for (var task : requests.openTasksForRepository(repositoryId)) {
      requests.cancelAttempt(task.currentAttemptId());
      requests.blockDispatch(task.currentAttemptId(), "STALE_BINDING");
      requests.cancelTask(task.id());
    }
    creation.requeueActiveRepository(repositoryId);
  }
}

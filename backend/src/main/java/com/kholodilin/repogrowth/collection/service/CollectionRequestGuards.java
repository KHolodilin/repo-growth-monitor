package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import java.util.Objects;

/** Shared request/task guards used while creating or requeueing collection work. */
final class CollectionRequestGuards {
  private final CollectionRequests requests;

  CollectionRequestGuards(CollectionRequests requests) {
    this.requests = requests;
  }

  /**
   * @return true when the request was superseded and Collect should recreate
   */
  boolean supersedeIfExpired(long requestId, boolean active) {
    if (!active || requests.hasLiveInFlightWork(requestId)) {
      return false;
    }
    for (OpenCollectionTask task : requests.openTasksForRequest(requestId)) {
      if (task.currentAttemptId() != null) {
        requests.cancelAttempt(task.currentAttemptId());
        requests.blockDispatch(task.currentAttemptId(), OrchestrationStates.LAST_ERROR_DEADLINE);
      }
      requests.cancelTask(task.id());
    }
    requests.forceCancelRequest(requestId);
    return true;
  }

  static boolean skipExisting(LatestCollectionTask existing, AuthorizationScope authority) {
    if ("SUCCEEDED".equals(existing.state())) {
      return true;
    }
    if (!OrchestrationStates.OPEN_TASK.contains(existing.state())) {
      return false;
    }
    if (authority == null) {
      return existing.authorizationContext() == null;
    }
    return authority.context().equals(Objects.toString(existing.authorizationContext(), ""));
  }
}

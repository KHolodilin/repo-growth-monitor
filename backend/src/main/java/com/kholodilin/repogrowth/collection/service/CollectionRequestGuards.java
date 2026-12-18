package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import java.util.Objects;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Shared request/task guards used while creating or requeueing collection work. */
final class CollectionRequestGuards {
  private static final JsonMapper JSON = JsonMapper.builder().build();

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
    return skipExisting(existing, authority, true, true);
  }

  /** An open task from another business day finishes; a new Collect must not cancel it. */
  static boolean keepOpenWorkOnAnotherDay(
      LatestCollectionTask existing,
      java.time.LocalDate taskDate,
      java.time.LocalDate requestDate) {
    return !taskDate.equals(requestDate)
        && OrchestrationStates.OPEN_TASK.contains(existing.state());
  }

  static boolean skipSameWork(
      LatestCollectionTask existing,
      AuthorizationScope authority,
      java.time.LocalDate taskDate,
      java.time.LocalDate requestDate,
      String storedParameters,
      String nextParameters) {
    boolean sameDate = taskDate.equals(requestDate);
    boolean sameParameters = sameParameters(storedParameters, nextParameters);
    return skipExisting(existing, authority, sameDate, sameParameters);
  }

  /**
   * Postgres {@code jsonb} text and Jackson text differ by spacing and key order. A repeat Collect
   * of the same parameters must not cancel the task that is already stored.
   */
  static boolean sameParameters(String stored, String next) {
    if (stored == null || stored.equals(next)) {
      return true;
    }
    if (next == null) {
      return false;
    }
    try {
      JsonNode left = JSON.readTree(stored);
      JsonNode right = JSON.readTree(next);
      return left.equals(right);
    } catch (JacksonException ex) {
      return false;
    }
  }

  /**
   * A finished or still-open task blocks a new one only for the same business date, the same
   * parameters, and the same credential. A later day or an edited query must be stored again.
   */
  static boolean skipExisting(
      LatestCollectionTask existing,
      AuthorizationScope authority,
      boolean sameBusinessDate,
      boolean sameParameters) {
    if (!sameBusinessDate || !sameParameters) {
      return false;
    }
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

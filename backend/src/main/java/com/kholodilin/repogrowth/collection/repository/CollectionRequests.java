package com.kholodilin.repogrowth.collection.repository;

import com.kholodilin.repogrowth.collection.model.ActiveCollectionRequestRef;
import com.kholodilin.repogrowth.collection.model.ActiveRequestScheduleRow;
import com.kholodilin.repogrowth.collection.model.CancellableSearchTaskRow;
import com.kholodilin.repogrowth.collection.model.ExistingCollectionRequest;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OpenCollectionTask;
import com.kholodilin.repogrowth.collection.model.RepositoryWithOwner;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Collection-internal persistence port for requests, tasks, attempts, and dispatch envelopes. */
public interface CollectionRequests {
  List<Long> discoverySeedRepositoryIds();

  List<String> activeCredentialRefs();

  void advisoryLock(Object key);

  List<ActiveCollectionRequestRef> activeCredentialDiscovery(String credentialRef);

  long countDiscoverTasks(long requestId);

  Long insertCredentialRequest(UUID publicId, LocalDate date, String credentialRef);

  Long insertDiscoverTask(
      UUID taskId,
      long requestId,
      String targetKey,
      String parametersJson,
      String frozenJson,
      long revision,
      UUID attemptId,
      UUID authorizationContext,
      String credentialRef);

  Long insertAccessCheckTask(
      UUID taskId,
      long requestId,
      String targetKey,
      String parametersJson,
      String frozenJson,
      long revision,
      UUID attemptId,
      UUID authorizationContext,
      String credentialRef);

  List<Map<String, Object>> activeCredentialAccessCheck(String credentialRef);

  void insertAttempt(UUID attemptId, long taskId, long nodeId);

  void insertDispatch(UUID attemptId, String endpoint, String payload, Instant deadline);

  void insertDispatchForNode(UUID attemptId, long nodeId, String payload, Instant deadline);

  String firstDispatchPayload(long requestId);

  long nodeIdForAttempt(UUID attemptId);

  Long insertDiscoverTaskWithRepository(
      UUID taskId,
      long requestId,
      long repositoryId,
      long revision,
      UUID attemptId,
      UUID authorizationContext,
      String credentialRef);

  String nodeEndpoint(long nodeId);

  Optional<RepositoryWithOwner> repositoryWithOwner(long repositoryId);

  Optional<ExistingCollectionRequest> existingRequest(long repositoryId, String triggerKey);

  /**
   * True when the request still has an in-flight attempt ({@code ASSIGNED}/{@code ACCEPTED}/{@code
   * RUNNING}) whose dispatch deadline is in the future. Stale ACTIVE shells without live work must
   * not absorb Collect coalesce.
   */
  boolean hasLiveInFlightWork(long requestId);

  String lockRequestState(long requestId);

  Long insertRepositoryRequest(
      UUID publicId, long repositoryId, String triggerType, String triggerKey, LocalDate date);

  Long insertTask(
      UUID taskId,
      long requestId,
      long repositoryId,
      String taskType,
      String targetKey,
      String parametersJson,
      String frozenJson,
      long revision,
      UUID attemptId);

  void setTaskAuthorization(UUID context, String credentialRef, long taskId);

  Long upsertCollectorNode(String key, String pool, String endpoint);

  long countTasks(long requestId, String taskType, String targetKey);

  Optional<LatestCollectionTask> latestTask(long requestId, String taskType, String targetKey);

  List<OpenCollectionTask> openTasksForRepository(long repositoryId);

  List<OpenCollectionTask> openTasksForRequest(long requestId);

  List<ActiveRequestScheduleRow> activeRequest(long repositoryId);

  /** Force-close an ACTIVE request after its open tasks were cancelled (zombie ACTIVE). */
  void forceCancelRequest(long requestId);

  List<LocalDate> incompatibleSearchTipDates(long repositoryId, LocalDate from, LocalDate to);

  boolean needsStarsRepair(long queryId, LocalDate tip);

  List<Long> searchTaskRequestIds(long queryId);

  void lockRequest(long requestId);

  List<CancellableSearchTaskRow> openSearchTasks(long requestId, long queryId);

  void cancelTask(Object taskId);

  void cancelAttempt(Object attemptId);

  void blockDispatch(Object attemptId, String lastError);

  void cancelRequestIfIdle(long requestId);

  List<UUID> taskPublicIds(long requestId);

  boolean searchPublic(long queryId);

  boolean topicsPublic(long repositoryId);
}

package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.collection.model.CollectionTaskSpec;
import com.kholodilin.repogrowth.collection.model.ExistingCollectionRequest;
import com.kholodilin.repogrowth.collection.model.LatestCollectionTask;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.model.RepositoryWithOwner;
import com.kholodilin.repogrowth.collection.repository.CollectionRequests;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService.Created;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.search.service.SearchCollectionSupport;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates or coalesces repository collection requests. Invoked inside the caller's {@code
 * tx.execute} so advisory locks and inserts stay one transaction.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectionRequestCreation {
  public record AssignedNode(long id, OrchestrationSettings.Node node) {}

  private final CollectionRequests requests;
  private final OrchestrationSettings settings;
  private final SearchCollectionSupport searchQueries;
  private final TopicWatchSync watchSync;
  private final GrowthEventApply growthEvents;
  private final JsonMapper json;
  private final CollectorSearchSettings search;
  private final CollectionCredentialGate credentialGate;
  private final java.time.Clock clock;

  public Created create(
      long repositoryId,
      LocalDate date,
      String triggerKey,
      boolean refresh,
      List<CollectionTaskSpec> requested,
      AuthorizationScope authorityOverride) {
    requests.advisoryLock(repositoryId);
    // Serialize creation without blocking history writers under the request lock.
    var repository =
        requests
            .repositoryWithOwner(repositoryId)
            .orElseThrow(() -> ApiException.notFound("Repository not found"));
    var existing = requests.existingRequest(repositoryId, triggerKey);
    if (existing.isPresent()) {
      Created coalesced =
          coalesce(
              repositoryId,
              date,
              triggerKey,
              refresh,
              requested,
              authorityOverride,
              existing.get());
      if (coalesced != null) {
        return coalesced;
      }
    }
    return insertNew(
        repositoryId, date, triggerKey, refresh, requested, authorityOverride, repository);
  }

  private Created coalesce(
      long repositoryId,
      LocalDate date,
      String triggerKey,
      boolean refresh,
      List<CollectionTaskSpec> requested,
      AuthorizationScope authorityOverride,
      ExistingCollectionRequest row) {
    long request = row.id();
    LocalDate existingDate = row.businessDate();
    boolean triggerHit = row.matchesTrigger(triggerKey);
    boolean active = row.isActive();
    // One ACTIVE per repository — attach cross-day search tip repairs onto it with dated target
    // keys.
    if (!triggerHit && !active) {
      return null;
    }
    UUID publicId = row.publicId();
    Created redirected =
        attachActiveWork(
            repositoryId,
            date,
            triggerKey,
            refresh,
            requested,
            authorityOverride,
            request,
            publicId,
            existingDate);
    if (redirected != null) {
      return redirected;
    }
    return response(request, publicId, true);
  }

  private Created attachActiveWork(
      long repositoryId,
      LocalDate date,
      String triggerKey,
      boolean refresh,
      List<CollectionTaskSpec> requested,
      AuthorizationScope authorityOverride,
      long request,
      UUID publicId,
      LocalDate existingDate) {
    if (requested == null && !refresh) {
      Created redirected =
          attachDefaults(
              repositoryId, date, triggerKey, request, publicId, existingDate, authorityOverride);
      if (redirected != null) {
        return redirected;
      }
    }
    if (requested != null) {
      Created redirected = attachRequested(repositoryId, date, request, existingDate, requested);
      if (redirected != null) {
        return redirected;
      }
    }
    if (refresh) {
      return attachDiscoverRefresh(repositoryId, date, request);
    }
    return null;
  }

  private Created attachDefaults(
      long repositoryId,
      LocalDate date,
      String triggerKey,
      long request,
      UUID publicId,
      LocalDate existingDate,
      AuthorizationScope authorityOverride) {
    String state = requests.lockRequestState(request);
    if (!"ACTIVE".equals(state)) {
      if (triggerKey != null) {
        return response(request, publicId, true);
      }
      // Recreate when the remembered request is no longer ACTIVE.
      return recreateInactiveRequest(repositoryId, date, authorityOverride);
    }
    watchSync.sync(repositoryId);
    for (var type :
        List.of(
            TaskType.STATS,
            TaskType.TRAFFIC,
            TaskType.REFERRERS,
            TaskType.POPULAR_PATHS,
            TaskType.GROWTH_EVENTS,
            TaskType.LANGUAGES))
      append(
          request,
          repositoryId,
          new CollectionTaskSpec(type, "repository", Parameters.repository(), date),
          date);
    for (var query : searchQueries.listByRepository(repositoryId))
      if (query.enabled())
        append(
            request,
            repositoryId,
            datedSearchSpec(query.id(), searchParameters(query), date, existingDate),
            date);
    for (var watch : watchSync.listByRepository(repositoryId))
      if (watch.enabled())
        append(
            request,
            repositoryId,
            new CollectionTaskSpec(
                TaskType.TOPIC_WATCH,
                "watch:" + watch.id(),
                new Parameters(
                    watch.searchQuery(),
                    watch.topic(),
                    watch.language(),
                    watch.resultLimit(),
                    watch.sort(),
                    watch.sortOrder(),
                    topicsPublic(watch.repositoryId())),
                date),
            date);
    return null;
  }

  private Created attachRequested(
      long repositoryId,
      LocalDate date,
      long request,
      LocalDate existingDate,
      List<CollectionTaskSpec> requested) {
    String state = requests.lockRequestState(request);
    if (!state.equals("ACTIVE")) return create(repositoryId, date, null, false, requested, null);
    for (var spec : requested) {
      LocalDate taskDate = spec.dateOr(date);
      append(request, repositoryId, datedSpec(spec, taskDate, existingDate), taskDate);
    }
    return null;
  }

  private Created attachDiscoverRefresh(long repositoryId, LocalDate date, long request) {
    String state = requests.lockRequestState(request);
    if (!state.equals("ACTIVE")) return create(repositoryId, date, null, true, null, null);
    if (requests.countDiscoverTasks(request) == 0) {
      enqueueDiscover(repositoryId, date, request);
    }
    return null;
  }

  private void enqueueDiscover(long repositoryId, LocalDate date, long request) {
    var parent = json.readValue(requests.firstDispatchPayload(request), JobRequest.class);
    var taskId = UUID.randomUUID();
    var attemptId = UUID.randomUUID();
    AuthorizationScope authority = credentialGate.scope(repositoryId);
    if (authority == null) throw discoveryCredentialRequired();
    var payload =
        new JobRequest(
            CollectorProtocol.VERSION,
            parent.requestId(),
            taskId,
            attemptId,
            TaskType.DISCOVER_REPOSITORIES,
            parent.repository(),
            date,
            parent.configurationRevision(),
            Parameters.repository(),
            parent.destinationRef(),
            clock.instant().plus(settings.jobTimeout()),
            authority);
    Long nodeId = requests.nodeIdForAttempt(parent.attemptId());
    Long task =
        requests.insertDiscoverTaskWithRepository(
            taskId,
            request,
            repositoryId,
            payload.configurationRevision(),
            attemptId,
            UUID.fromString(authority.context()),
            authority.credentialRef());
    requests.insertAttempt(attemptId, task, nodeId);
    requests.insertDispatch(
        attemptId,
        requests.nodeEndpoint(nodeId),
        json.writeValueAsString(payload),
        payload.deadlineAt());
  }

  private Created insertNew(
      long repositoryId,
      LocalDate date,
      String triggerKey,
      boolean refresh,
      List<CollectionTaskSpec> requested,
      AuthorizationScope authorityOverride,
      RepositoryWithOwner repository) {
    String owner = repository.ownerLogin();
    String githubId = Long.toString(repository.githubId());
    AuthorizationScope authorization =
        resolveAuthorization(repositoryId, refresh, authorityOverride);
    // Stable spread within a pool. Repeated sends use the persisted assignment, never re-route.
    AssignedNode assigned = ensureCollectorNode(settings.poolFor(owner, githubId), githubId);
    Long nodeId = assigned.id();
    UUID requestId = UUID.randomUUID();
    Long request =
        requests.insertRepositoryRequest(
            requestId, repositoryId, triggerKey == null ? "MANUAL" : "SCHEDULED", triggerKey, date);
    var target = new RepositoryTarget(githubId, owner, repository.name());
    watchSync.sync(repositoryId);
    Map<String, Boolean> growthSettings = growthSettings(repositoryId);
    List<CollectionTaskSpec> specs = resolveSpecs(repositoryId, date, refresh, requested);
    Instant deadline =
        clock
            .instant()
            .plus(settings.jobTimeout())
            .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    for (var spec : specs) {
      enqueueTask(
          repositoryId,
          date,
          authorization,
          assigned,
          nodeId,
          requestId,
          request,
          target,
          growthSettings,
          deadline,
          spec);
    }
    return response(request, requestId, false);
  }

  private AuthorizationScope resolveAuthorization(
      long repositoryId, boolean refresh, AuthorizationScope authorityOverride) {
    AuthorizationScope authorization =
        authorityOverride != null ? authorityOverride : credentialGate.scope(repositoryId);
    if ((refresh || authorityOverride != null) && authorization == null) {
      throw discoveryCredentialRequired();
    }
    return authorization;
  }

  private Map<String, Boolean> growthSettings(long repositoryId) {
    Map<String, Boolean> growthSettings = new TreeMap<>();
    for (var setting : growthEvents.ensureDefaults(repositoryId))
      growthSettings.put(setting.eventType(), setting.enabled());
    return growthSettings;
  }

  private List<CollectionTaskSpec> resolveSpecs(
      long repositoryId, LocalDate date, boolean refresh, List<CollectionTaskSpec> requested) {
    if (requested != null) {
      List<CollectionTaskSpec> specs = new ArrayList<>();
      for (var spec : requested) specs.add(datedSpec(spec, spec.dateOr(date), date));
      return specs;
    }
    if (refresh) {
      return List.of(
          new CollectionTaskSpec(
              TaskType.DISCOVER_REPOSITORIES, "repository", Parameters.repository(), date));
    }
    List<CollectionTaskSpec> specs = new ArrayList<>();
    for (var type :
        List.of(
            TaskType.STATS,
            TaskType.TRAFFIC,
            TaskType.REFERRERS,
            TaskType.POPULAR_PATHS,
            TaskType.GROWTH_EVENTS,
            TaskType.LANGUAGES))
      specs.add(new CollectionTaskSpec(type, "repository", Parameters.repository(), date));
    for (var query : searchQueries.listByRepository(repositoryId))
      if (query.enabled())
        specs.add(datedSearchSpec(query.id(), searchParameters(query), date, date));
    for (var watch : watchSync.listByRepository(repositoryId))
      if (watch.enabled())
        specs.add(
            new CollectionTaskSpec(
                TaskType.TOPIC_WATCH,
                "watch:" + watch.id(),
                new Parameters(
                    watch.searchQuery(),
                    watch.topic(),
                    watch.language(),
                    watch.resultLimit(),
                    watch.sort(),
                    watch.sortOrder(),
                    topicsPublic(watch.repositoryId())),
                date));
    return specs;
  }

  private void enqueueTask(
      long repositoryId,
      LocalDate date,
      AuthorizationScope authorization,
      AssignedNode assigned,
      Long nodeId,
      UUID requestId,
      Long request,
      RepositoryTarget target,
      Map<String, Boolean> growthSettings,
      Instant deadline,
      CollectionTaskSpec spec) {
    LocalDate taskDate = spec.dateOr(date);
    UUID taskId = UUID.randomUUID(), attemptId = UUID.randomUUID();
    String parameters = json.writeValueAsString(spec.parameters());
    Map<String, Object> frozenConfiguration = new TreeMap<>();
    frozenConfiguration.put("repository", target);
    frozenConfiguration.put("parameters", spec.parameters());
    frozenConfiguration.put(
        "growthEventSettings", spec.type() == TaskType.GROWTH_EVENTS ? growthSettings : Map.of());
    if (authorization != null) frozenConfiguration.put("authorization", authorization);
    String frozen = json.writeValueAsString(frozenConfiguration);
    long revision = revision(spec.type() + spec.key() + frozen);
    Long task =
        requests.insertTask(
            taskId,
            request,
            repositoryId,
            spec.type().name(),
            spec.key(),
            parameters,
            frozen,
            revision,
            attemptId);
    if (authorization != null)
      requests.setTaskAuthorization(
          UUID.fromString(authorization.context()), authorization.credentialRef(), task);
    requests.insertAttempt(attemptId, task, nodeId);
    var envelope =
        new JobRequest(
            CollectorProtocol.VERSION,
            requestId,
            taskId,
            attemptId,
            spec.type(),
            target,
            taskDate,
            revision,
            spec.parameters(),
            settings.destinationRef(),
            deadline,
            authorization);
    requests.insertDispatch(
        attemptId,
        OrchestrationSettings.endpoint(assigned.node()),
        json.writeValueAsString(envelope),
        deadline);
  }

  public AssignedNode ensureCollectorNode(String pool, String routingKey) {
    var candidates =
        settings.nodes().stream()
            .filter(
                n -> n.enabled() && n.pool().equals(pool) && credentialGate.nodeEligible(n.key()))
            .sorted(Comparator.comparing(OrchestrationSettings.Node::key))
            .toList();
    if (candidates.isEmpty())
      throw ApiException.serviceUnavailable("No collector is configured for the repository pool");
    var node = candidates.get(Math.floorMod(routingKey.hashCode(), candidates.size()));
    Long id =
        requests.upsertCollectorNode(node.key(), node.pool(), OrchestrationSettings.endpoint(node));
    return new AssignedNode(id, node);
  }

  public void requeueActiveRepository(long repositoryId) {
    requests.advisoryLock(repositoryId);
    var active = requests.activeRequest(repositoryId);
    if (active.isEmpty()) {
      return;
    }
    long request = active.getFirst().id();
    requests.lockRequest(request);
    if (!"ACTIVE".equals(requests.lockRequestState(request))) {
      return;
    }
    LocalDate date = active.getFirst().businessDate();
    watchSync.sync(repositoryId);
    for (var type :
        List.of(
            TaskType.STATS,
            TaskType.TRAFFIC,
            TaskType.REFERRERS,
            TaskType.POPULAR_PATHS,
            TaskType.GROWTH_EVENTS,
            TaskType.LANGUAGES))
      append(
          request,
          repositoryId,
          new CollectionTaskSpec(type, "repository", Parameters.repository(), date),
          date);
    for (var query : searchQueries.listByRepository(repositoryId))
      if (query.enabled())
        append(
            request,
            repositoryId,
            datedSearchSpec(query.id(), searchParameters(query), date, date),
            date);
    for (var watch : watchSync.listByRepository(repositoryId))
      if (watch.enabled())
        append(
            request,
            repositoryId,
            new CollectionTaskSpec(
                TaskType.TOPIC_WATCH,
                "watch:" + watch.id(),
                new Parameters(
                    watch.searchQuery(),
                    watch.topic(),
                    watch.language(),
                    watch.resultLimit(),
                    watch.sort(),
                    watch.sortOrder(),
                    topicsPublic(watch.repositoryId())),
                date),
            date);
  }

  public void append(long request, long repository, CollectionTaskSpec spec, LocalDate date) {
    var existing = requests.latestTask(request, spec.type().name(), spec.key());
    if (existing.isPresent() && skipExisting(existing.get(), credentialGate.scope(repository))) {
      return;
    }
    if (existing.isPresent() && OrchestrationStates.OPEN_TASK.contains(existing.get().state())) {
      requests.cancelAttempt(existing.get().currentAttemptId());
      requests.blockDispatch(existing.get().currentAttemptId(), "STALE_BINDING");
      requests.cancelTask(existing.get().id());
    }
    var parent = json.readValue(requests.firstDispatchPayload(request), JobRequest.class);
    var authority = credentialGate.scope(repository);
    var taskId = UUID.randomUUID();
    var attemptId = UUID.randomUUID();
    Map<String, Object> configuration = new TreeMap<>();
    configuration.put("repository", parent.repository());
    configuration.put("parameters", spec.parameters());
    if (authority != null) configuration.put("authorization", authority);
    Map<String, Boolean> growthEventSettings = new TreeMap<>();
    if (spec.type() == TaskType.GROWTH_EVENTS)
      for (var setting : growthEvents.ensureDefaults(repository))
        growthEventSettings.put(setting.eventType(), setting.enabled());
    configuration.put("growthEventSettings", growthEventSettings);
    String frozen = json.writeValueAsString(configuration);
    long revision = revision(spec.type() + spec.key() + frozen);
    var envelope =
        new JobRequest(
            CollectorProtocol.VERSION,
            parent.requestId(),
            taskId,
            attemptId,
            spec.type(),
            parent.repository(),
            date,
            revision,
            spec.parameters(),
            parent.destinationRef(),
            clock.instant().plus(settings.jobTimeout()),
            authority);
    long node = requests.nodeIdForAttempt(parent.attemptId());
    long task =
        requests.insertTask(
            taskId,
            request,
            repository,
            spec.type().name(),
            spec.key(),
            json.writeValueAsString(spec.parameters()),
            frozen,
            revision,
            attemptId);
    if (authority != null)
      requests.setTaskAuthorization(
          UUID.fromString(authority.context()), authority.credentialRef(), task);
    requests.insertAttempt(attemptId, task, node);
    requests.insertDispatchForNode(
        attemptId, node, json.writeValueAsString(envelope), envelope.deadlineAt());
  }

  private static boolean skipExisting(LatestCollectionTask existing, AuthorizationScope authority) {
    if ("SUCCEEDED".equals(existing.state())) {
      return true;
    }
    if (!OrchestrationStates.OPEN_TASK.contains(existing.state())) {
      return false;
    }
    if (authority == null) {
      return existing.authorizationContext() == null;
    }
    return existing.authorizationContext() != null
        && authority.context().equals(existing.authorizationContext().toString());
  }

  CollectionTaskSpec datedSearchSpec(
      long queryId, Parameters parameters, LocalDate taskDate, LocalDate requestDate) {
    return new CollectionTaskSpec(
        TaskType.SEARCH_QUERY,
        CollectionRequestService.searchTargetKey(queryId, taskDate, requestDate),
        parameters,
        taskDate);
  }

  CollectionTaskSpec datedSpec(CollectionTaskSpec spec, LocalDate taskDate, LocalDate requestDate) {
    if (spec.type() != TaskType.SEARCH_QUERY)
      return new CollectionTaskSpec(spec.type(), spec.key(), spec.parameters(), taskDate);
    return datedSearchSpec(
        CollectionRequestService.targetId(spec.key()), spec.parameters(), taskDate, requestDate);
  }

  private Created recreateInactiveRequest(
      long repositoryId, LocalDate date, AuthorizationScope authorityOverride) {
    return create(repositoryId, date, null, false, null, authorityOverride);
  }

  public Created response(long id, UUID publicId, boolean coalesced) {
    return new Created(publicId, requests.taskPublicIds(id), coalesced);
  }

  public boolean topicsPublic(long id) {
    return requests.topicsPublic(id);
  }

  boolean searchPublic(long id) {
    return requests.searchPublic(id);
  }

  Parameters searchParameters(com.kholodilin.repogrowth.search.model.SearchQuery query) {
    return new Parameters(
        query.query(),
        null,
        null,
        query.resultLimit(),
        search.githubSort(),
        search.githubOrder(),
        searchPublic(query.id()));
  }

  public static ApiException discoveryCredentialRequired() {
    return ApiException.validation("Configure a credential before refreshing repositories");
  }

  static long revision(String snapshot) {
    try {
      return ByteBuffer.wrap(
                  MessageDigest.getInstance("SHA-256")
                      .digest(snapshot.getBytes(StandardCharsets.UTF_8)))
              .getLong()
          & Long.MAX_VALUE;
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}

package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.catalog.service.CatalogSnapshotApply;
import com.kholodilin.repogrowth.catalog.service.RepositoryTrackingCommands;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.model.OrchestrationStates;
import com.kholodilin.repogrowth.collection.repository.CollectionRequestJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.events.service.GrowthEventApply;
import com.kholodilin.repogrowth.search.service.SearchCancellation;
import com.kholodilin.repogrowth.search.service.SearchCollectionSupport;
import com.kholodilin.repogrowth.topics.service.TopicWatchSync;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectionRequestService implements RepositoryTrackingCommands, SearchCancellation {
  public record Created(UUID requestId, List<UUID> taskIds, boolean coalesced) {
    public Created {
      taskIds = List.copyOf(taskIds);
    }
  }

  public record ScheduledCounts(int repositories, int queries, int watches) {}

  private record Spec(TaskType type, String key, Parameters parameters, LocalDate date) {
    Spec(TaskType type, String key, Parameters parameters) {
      this(type, key, parameters, null);
    }

    LocalDate dateOr(LocalDate fallback) {
      return date != null ? date : fallback;
    }
  }

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.kholodilin.repogrowth.credentials.service.CredentialVault credentialVault;

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private CollectorNodeMonitor nodeMonitor;

  private final CollectionRequestJdbcRepository requests;
  private final TransactionTemplate tx;
  private final OrchestrationSettings settings;
  private final CatalogSnapshotApply catalog;
  private final SearchCollectionSupport searchQueries;
  private final TopicWatchSync watchSync;
  private final GrowthEventApply growthEvents;
  private final JsonMapper json;
  private final CollectorSearchSettings search;

  public CollectionRequestService(
      CollectionRequestJdbcRepository requests,
      PlatformTransactionManager tm,
      OrchestrationSettings settings,
      CatalogSnapshotApply catalog,
      SearchCollectionSupport searchQueries,
      TopicWatchSync watchSync,
      GrowthEventApply growthEvents,
      JsonMapper json,
      CollectorSearchSettings search) {
    this.requests = requests;
    this.tx = new TransactionTemplate(tm);
    this.settings = settings;
    this.catalog = catalog;
    this.searchQueries = searchQueries;
    this.watchSync = watchSync;
    this.growthEvents = growthEvents;
    this.json = json;
    this.search = search == null ? new CollectorSearchSettings("best_match", "desc") : search;
  }

  public Created manual(long repositoryId, LocalDate date) {
    Created created = create(repositoryId, date, null);
    repairIncompatibleSearchSortTips(repositoryId, date);
    return created;
  }

  @Override
  public void onTrackingEnabled(long repositoryId, LocalDate businessDate) {
    manual(repositoryId, businessDate);
  }

  public ScheduledCounts scheduled(LocalDate date, String slot) {
    int count = 0, queryCount = 0, watchCount = 0;
    for (var repository : catalog.findTracked()) {
      create(
          repository.id(),
          date,
          "scheduled:" + repository.id() + ":" + date + ":" + (slot == null ? "daily" : slot));
      count++;
      repairIncompatibleSearchSortTips(repository.id(), date);
      queryCount +=
          (int)
              searchQueries.listByRepository(repository.id()).stream()
                  .filter(q -> q.enabled())
                  .count();
      watchCount +=
          (int)
              watchSync.listByRepository(repository.id()).stream().filter(w -> w.enabled()).count();
    }
    return new ScheduledCounts(count, queryCount, watchCount);
  }

  public List<Created> refresh(LocalDate date) {
    return refresh(date, null);
  }

  /**
   * Admin discovery refresh. When {@code allowedOwnerIds} is non-null, only seeds/credentials for
   * those owners are used (owner-admin scope). {@code null} keeps legacy unscoped behaviour for
   * callers that have not yet wired assignment filtering.
   */
  public List<Created> refresh(LocalDate date, java.util.Set<Long> allowedOwnerIds) {
    // One explicit discovery task per owner/credential scope. The Collector never discovers work.
    var seeds = requests.discoverySeedRepositoryIds();
    if (!seeds.isEmpty()) {
      return seeds.stream()
          .filter(id -> allowedOwnerIds == null || ownerAllowedForRepository(id, allowedOwnerIds))
          .map(id -> create(id, date, null, true))
          .toList();
    }
    // Empty install: discover from vault credentials without inventing a seed repository.
    if (credentialVault == null) throw discoveryCredentialRequired();
    var refs =
        requests.activeCredentialRefs().stream()
            // Personal cabinets discover via /api/v1/me/... — admin refresh must not burn user
            // PATs.
            .filter(ref -> ref == null || !ref.startsWith("user-"))
            .filter(ref -> allowedOwnerIds == null || ownerAllowedForCredentialRef(ref, allowedOwnerIds))
            .toList();
    if (refs.isEmpty()) throw discoveryCredentialRequired();
    return refs.stream().map(ref -> createCredentialDiscovery(ref, date)).toList();
  }

  private boolean ownerAllowedForRepository(long repositoryId, java.util.Set<Long> allowedOwnerIds) {
    return catalog
        .findById(repositoryId)
        .map(repo -> allowedOwnerIds.contains(repo.ownerId()))
        .orElse(false);
  }

  private static boolean ownerAllowedForCredentialRef(
      String ref, java.util.Set<Long> allowedOwnerIds) {
    if (ref == null || !ref.startsWith("owner-")) {
      return false;
    }
    try {
      long ownerId = Long.parseLong(ref.substring("owner-".length()));
      return allowedOwnerIds.contains(ownerId);
    } catch (NumberFormatException ex) {
      return false;
    }
  }

  /** Credential-scoped discovery for a personal user cabinet (single {@code user-{id}} ref). */
  public Created refreshForCredential(String credentialRef, LocalDate date) {
    if (credentialVault == null) throw discoveryCredentialRequired();
    if (credentialRef == null || credentialRef.isBlank()) throw discoveryCredentialRequired();
    return createCredentialDiscovery(credentialRef, date);
  }

  /**
   * Collect a repository using an explicit credential scope (membership path). Does not call {@code
   * vault.scope()} / default-ref auto-bind.
   */
  public Created manualForCredential(long repositoryId, LocalDate date, String credentialRef) {
    if (credentialVault == null) throw discoveryCredentialRequired();
    AuthorizationScope authority = credentialVault.discoveryScope(credentialRef);
    Created created = create(repositoryId, date, null, false, null, authority);
    repairIncompatibleSearchSortTips(repositoryId, date);
    return created;
  }

  /** The protocol requires an authorization scope for DISCOVER_REPOSITORIES. */
  private static ApiException discoveryCredentialRequired() {
    return ApiException.validation("Configure a credential before refreshing repositories");
  }

  private Created createCredentialDiscovery(String credentialRef, LocalDate date) {
    return tx.execute(status -> {
      requests.advisoryLock(Objects.hash("discover", credentialRef));
      AuthorizationScope authority = credentialVault.discoveryScope(credentialRef);
      var existing = requests.activeCredentialDiscovery(credentialRef);
      if (!existing.isEmpty()) {
        var row = existing.getFirst();
        long request = ((Number) row.get("id")).longValue();
        if (requests.countDiscoverTasks(request) > 0)
          return response(request, (UUID) row.get("public_id"), true);
        appendCredentialDiscovery(request, authority, date);
        return response(request, (UUID) row.get("public_id"), true);
      }
      AssignedNode assigned = ensureCollectorNode(settings.defaultPool(), credentialRef);
      Long nodeId = assigned.id();
      UUID requestId = UUID.randomUUID();
      Long request = requests.insertCredentialRequest(requestId, date, credentialRef);
      UUID taskId = UUID.randomUUID(), attemptId = UUID.randomUUID();
      Instant deadline =
          Instant.now()
              .plus(settings.jobTimeout())
              .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
      Map<String, Object> frozenConfiguration = new TreeMap<>();
      frozenConfiguration.put("parameters", Parameters.repository());
      frozenConfiguration.put("authorization", authority);
      frozenConfiguration.put("growthEventSettings", Map.of());
      String frozen = json.writeValueAsString(frozenConfiguration);
      long revision =
          revision(TaskType.DISCOVER_REPOSITORIES + "credential:" + credentialRef + frozen);
      Long task =
          requests.insertDiscoverTask(
              taskId,
              request,
              "credential:" + credentialRef,
              json.writeValueAsString(Parameters.repository()),
              frozen,
              revision,
              attemptId,
              UUID.fromString(authority.context()),
              authority.credentialRef());
      requests.insertAttempt(attemptId, task, nodeId);
      var envelope =
          new JobRequest(
              CollectorProtocol.VERSION,
              requestId,
              taskId,
              attemptId,
              TaskType.DISCOVER_REPOSITORIES,
              null,
              date,
              revision,
              Parameters.repository(),
              settings.destinationRef(),
              deadline,
              authority);
      requests.insertDispatch(
          attemptId,
          OrchestrationSettings.endpoint(assigned.node()),
          json.writeValueAsString(envelope),
          deadline);
      return response(request, requestId, false);
    });
  }

  private void appendCredentialDiscovery(
      long request, AuthorizationScope authority, LocalDate date) {
    var parent = json.readValue(requests.firstDispatchPayload(request), JobRequest.class);
    UUID taskId = UUID.randomUUID(), attemptId = UUID.randomUUID();
    Map<String, Object> configuration = new TreeMap<>();
    configuration.put("parameters", Parameters.repository());
    configuration.put("authorization", authority);
    configuration.put("growthEventSettings", Map.of());
    String frozen = json.writeValueAsString(configuration);
    long revision =
        revision(
            TaskType.DISCOVER_REPOSITORIES + "credential:" + authority.credentialRef() + frozen);
    var envelope =
        new JobRequest(
            CollectorProtocol.VERSION,
            parent.requestId(),
            taskId,
            attemptId,
            TaskType.DISCOVER_REPOSITORIES,
            null,
            date,
            revision,
            Parameters.repository(),
            parent.destinationRef(),
            Instant.now().plus(settings.jobTimeout()),
            authority);
    long node = requests.nodeIdForAttempt(parent.attemptId());
    long task =
        requests.insertDiscoverTask(
            taskId,
            request,
            "credential:" + authority.credentialRef(),
            json.writeValueAsString(Parameters.repository()),
            frozen,
            revision,
            attemptId,
            UUID.fromString(authority.context()),
            authority.credentialRef());
    requests.insertAttempt(attemptId, task, node);
    requests.insertDispatchForNode(
        attemptId, node, json.writeValueAsString(envelope), envelope.deadlineAt());
  }

  private Created create(long repositoryId, LocalDate date, String triggerKey) {
    return create(repositoryId, date, triggerKey, false, null, null);
  }

  public Created searchCommand(long id, LocalDate date) {
    var query = searchQueries.require(id);
    Created created =
        create(
            query.repositoryId(),
            date,
            null,
            false,
            List.of(new Spec(TaskType.SEARCH_QUERY, "query:" + id, searchParameters(query), date)));
    repairIncompatibleSearchSortTips(query.repositoryId(), date);
    return created;
  }

  public Created searchAllCommand(long id, LocalDate date) {
    var specs =
        searchQueries.listByRepository(id).stream()
            .filter(q -> q.enabled())
            .map(q -> new Spec(TaskType.SEARCH_QUERY, "query:" + q.id(), searchParameters(q), date))
            .toList();
    if (specs.isEmpty()) throw ApiException.validation("No enabled search queries");
    Created created = create(id, date, null, false, specs);
    repairIncompatibleSearchSortTips(id, date);
    return created;
  }

  public Created topicCommand(long id, LocalDate date) {
    var watch = watchSync.requireWatch(id);
    return create(
        watch.repositoryId(),
        date,
        null,
        false,
        List.of(
            new Spec(
                TaskType.TOPIC_WATCH,
                "watch:" + id,
                new Parameters(
                    watch.searchQuery(),
                    watch.topic(),
                    watch.language(),
                    watch.resultLimit(),
                    watch.sort(),
                    watch.sortOrder(),
                    topicsPublic(watch.repositoryId())))));
  }

  public Created topicsCommand(long id, String scope, LocalDate date) {
    if (!Set.of("all", "language").contains(scope))
      throw ApiException.validation("Topic scope must be all or language");
    watchSync.sync(id);
    var specs =
        watchSync.listEnabledByRepository(id, scope.equals("all")).stream()
            .map(w ->
                new Spec(
                    TaskType.TOPIC_WATCH,
                    "watch:" + w.id(),
                    new Parameters(
                        w.searchQuery(),
                        w.topic(),
                        w.language(),
                        w.resultLimit(),
                        w.sort(),
                        w.sortOrder(),
                        topicsPublic(w.repositoryId()))))
            .toList();
    if (specs.isEmpty()) throw ApiException.validation("No enabled topic watches");
    return create(id, date, null, false, specs);
  }

  private Created create(long repositoryId, LocalDate date, String triggerKey, boolean refresh) {
    return create(repositoryId, date, triggerKey, refresh, null, null);
  }

  private Created create(
      long repositoryId, LocalDate date, String triggerKey, boolean refresh, List<Spec> requested) {
    return create(repositoryId, date, triggerKey, refresh, requested, null);
  }

  private Created create(
      long repositoryId,
      LocalDate date,
      String triggerKey,
      boolean refresh,
      List<Spec> requested,
      AuthorizationScope authorityOverride) {
    return tx.execute(status -> {
      requests.advisoryLock(repositoryId);
      // Serialize creation without blocking history writers under the request lock.
      var rows = requests.repositoryWithOwner(repositoryId);
      if (rows.isEmpty()) throw ApiException.notFound("Repository not found");
      var repository = rows.getFirst();
      var existing = requests.existingRequest(repositoryId, triggerKey);
      if (!existing.isEmpty()) {
        var row = existing.getFirst();
        long request = ((Number) row.get("id")).longValue();
        LocalDate existingDate = (LocalDate) row.get("business_date");
        boolean triggerHit = triggerKey != null && triggerKey.equals(row.get("trigger_key"));
        boolean active = "ACTIVE".equals(String.valueOf(row.get("state")));
        // One ACTIVE per repository — attach cross-day search tip repairs onto it with dated target
        // keys.
        if (triggerHit || active) {
          if (requested == null && !refresh) {
            String state = requests.lockRequestState(request);
            if (!"ACTIVE".equals(state)) {
              if (triggerKey != null) return response(request, (UUID) row.get("public_id"), true);
              return create(repositoryId, date, triggerKey, false, requested, authorityOverride);
            }
            watchSync.sync(repositoryId);
            for (var type :
                List.of(
                    TaskType.STATS,
                    TaskType.TRAFFIC,
                    TaskType.REFERRERS,
                    TaskType.POPULAR_PATHS,
                    TaskType.GROWTH_EVENTS))
              append(
                  request,
                  repositoryId,
                  new Spec(type, "repository", Parameters.repository(), date),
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
                    new Spec(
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
          if (requested != null) {
            String state = requests.lockRequestState(request);
            if (!state.equals("ACTIVE")) return create(repositoryId, date, null, false, requested);
            for (var spec : requested) {
              LocalDate taskDate = spec.dateOr(date);
              append(request, repositoryId, datedSpec(spec, taskDate, existingDate), taskDate);
            }
          }
          if (refresh) {
            String state = requests.lockRequestState(request);
            if (!state.equals("ACTIVE")) return create(repositoryId, date, null, true);
            if (requests.countDiscoverTasks(request) == 0) {
              var parent = json.readValue(requests.firstDispatchPayload(request), JobRequest.class);
              var taskId = UUID.randomUUID();
              var attemptId = UUID.randomUUID();
              if (credentialVault == null) throw discoveryCredentialRequired();
              var authority = credentialVault.scope(repositoryId);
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
                      Instant.now().plus(settings.jobTimeout()),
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
          }
          return response(request, (UUID) row.get("public_id"), true);
        }
      }
      String owner = (String) repository.get("owner_login"),
          githubId = repository.get("github_id").toString();
      AuthorizationScope authorization =
          authorityOverride != null
              ? authorityOverride
              : credentialVault == null ? null : credentialVault.scope(repositoryId);
      if (refresh && authorization == null) throw discoveryCredentialRequired();
      if (authorityOverride != null && authorization == null) throw discoveryCredentialRequired();
      // Stable spread within a pool. Repeated sends use the persisted assignment, never re-route.
      AssignedNode assigned = ensureCollectorNode(settings.poolFor(owner, githubId), githubId);
      Long nodeId = assigned.id();
      UUID requestId = UUID.randomUUID();
      Long request =
          requests.insertRepositoryRequest(
              requestId,
              repositoryId,
              triggerKey == null ? "MANUAL" : "SCHEDULED",
              triggerKey,
              date);
      var target = new RepositoryTarget(githubId, owner, (String) repository.get("name"));
      watchSync.sync(repositoryId);
      Map<String, Boolean> growthSettings = new TreeMap<>();
      for (var setting : growthEvents.ensureDefaults(repositoryId))
        growthSettings.put(setting.eventType(), setting.enabled());
      List<Spec> specs = new ArrayList<>();
      for (var type :
          List.of(
              TaskType.STATS,
              TaskType.TRAFFIC,
              TaskType.REFERRERS,
              TaskType.POPULAR_PATHS,
              TaskType.GROWTH_EVENTS))
        specs.add(new Spec(type, "repository", Parameters.repository(), date));
      for (var query : searchQueries.listByRepository(repositoryId))
        if (query.enabled())
          specs.add(datedSearchSpec(query.id(), searchParameters(query), date, date));
      for (var watch : watchSync.listByRepository(repositoryId))
        if (watch.enabled())
          specs.add(
              new Spec(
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
      if (refresh) {
        specs.clear();
        specs.add(
            new Spec(TaskType.DISCOVER_REPOSITORIES, "repository", Parameters.repository(), date));
      }
      if (requested != null) {
        specs.clear();
        for (var spec : requested) specs.add(datedSpec(spec, spec.dateOr(date), date));
      }
      Instant deadline =
          Instant.now()
              .plus(settings.jobTimeout())
              .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
      for (var spec : specs) {
        LocalDate taskDate = spec.dateOr(date);
        UUID taskId = UUID.randomUUID(), attemptId = UUID.randomUUID();
        String parameters = json.writeValueAsString(spec.parameters());
        Map<String, Object> frozenConfiguration = new TreeMap<>();
        frozenConfiguration.put("repository", target);
        frozenConfiguration.put("parameters", spec.parameters());
        frozenConfiguration.put(
            "growthEventSettings",
            spec.type() == TaskType.GROWTH_EVENTS ? growthSettings : Map.of());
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
      return response(request, requestId, false);
    });
  }

  private record AssignedNode(long id, OrchestrationSettings.Node node) {}

  private AssignedNode ensureCollectorNode(String pool, String routingKey) {
    var candidates =
        settings.nodes().stream()
            .filter(n ->
                n.enabled()
                    && n.pool().equals(pool)
                    && (nodeMonitor == null || nodeMonitor.eligible(n.key())))
            .sorted(Comparator.comparing(OrchestrationSettings.Node::key))
            .toList();
    if (candidates.isEmpty())
      throw ApiException.serviceUnavailable("No collector is configured for the repository pool");
    var node = candidates.get(Math.floorMod(routingKey.hashCode(), candidates.size()));
    Long id =
        requests.upsertCollectorNode(node.key(), node.pool(), OrchestrationSettings.endpoint(node));
    return new AssignedNode(id, node);
  }

  private void append(long request, long repository, Spec spec, LocalDate date) {
    if (requests.countTasks(request, spec.type().name(), spec.key()) > 0) return;
    var parent = json.readValue(requests.firstDispatchPayload(request), JobRequest.class);
    var authority = credentialVault == null ? null : credentialVault.scope(repository);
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
            Instant.now().plus(settings.jobTimeout()),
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

  /**
   * After Rank History prefers stars, re-collect recent tip days that only have Best Match
   * snapshots. Attaches onto the single ACTIVE request with {@code query:{id}@{date}} keys so
   * calendar tips refill.
   */
  private void repairIncompatibleSearchSortTips(long repositoryId, LocalDate asOf) {
    // Only when Rank History prefers stars; best_match must not force a stars refill.
    if (!"stars".equals(search.sortModeLabel())) return;
    tx.executeWithoutResult(status -> {
      requests.advisoryLock(repositoryId);
      var active = requests.activeRequest(repositoryId);
      if (active.isEmpty()) return;
      long request = ((Number) active.getFirst().get("id")).longValue();
      LocalDate requestDate = (LocalDate) active.getFirst().get("business_date");
      List<LocalDate> tips =
          requests.incompatibleSearchTipDates(repositoryId, asOf.minusDays(14), asOf);
      for (LocalDate tip : tips) {
        for (var query : searchQueries.listByRepository(repositoryId)) {
          if (!query.enabled() || !needsStarsRepair(query.id(), tip)) continue;
          append(
              request,
              repositoryId,
              datedSearchSpec(query.id(), searchParameters(query), tip, requestDate),
              tip);
        }
      }
    });
  }

  private boolean needsStarsRepair(long queryId, LocalDate tip) {
    return requests.needsStarsRepair(queryId, tip);
  }

  private Spec datedSearchSpec(
      long queryId, Parameters parameters, LocalDate taskDate, LocalDate requestDate) {
    return new Spec(
        TaskType.SEARCH_QUERY,
        searchTargetKey(queryId, taskDate, requestDate),
        parameters,
        taskDate);
  }

  private Spec datedSpec(Spec spec, LocalDate taskDate, LocalDate requestDate) {
    if (spec.type() != TaskType.SEARCH_QUERY)
      return new Spec(spec.type(), spec.key(), spec.parameters(), taskDate);
    return datedSearchSpec(targetId(spec.key()), spec.parameters(), taskDate, requestDate);
  }

  public static String searchTargetKey(long queryId, LocalDate taskDate, LocalDate requestDate) {
    return taskDate.equals(requestDate) ? "query:" + queryId : "query:" + queryId + "@" + taskDate;
  }

  public static long targetId(String targetKey) {
    String raw = targetKey.substring(targetKey.indexOf(':') + 1);
    int at = raw.indexOf('@');
    return Long.parseLong(at < 0 ? raw : raw.substring(0, at));
  }

  @Override
  public void cancelSearch(long query) {
    tx.executeWithoutResult(status -> {
      for (long request : requests.searchTaskRequestIds(query)) {
        requests.lockRequest(request);
        for (var task : requests.openSearchTasks(request, query)) {
          requests.cancelTask(task.get("id"));
          requests.cancelAttempt(task.get("current_attempt_id"));
          requests.blockDispatch(
              task.get("current_attempt_id"), OrchestrationStates.LAST_ERROR_DEFINITION_DELETED);
        }
        requests.cancelRequestIfIdle(request);
      }
    });
  }

  private Created response(long id, UUID publicId, boolean coalesced) {
    return new Created(publicId, requests.taskPublicIds(id), coalesced);
  }

  private boolean searchPublic(long id) {
    return requests.searchPublic(id);
  }

  private boolean topicsPublic(long id) {
    return requests.topicsPublic(id);
  }

  /**
   * Freeze the node-configured search sort into the assignment so Rank History matches collection.
   */
  private Parameters searchParameters(com.kholodilin.repogrowth.search.model.SearchQuery query) {
    return new Parameters(
        query.query(),
        null,
        null,
        query.resultLimit(),
        search.githubSort(),
        search.githubOrder(),
        searchPublic(query.id()));
  }

  private static long revision(String snapshot) {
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

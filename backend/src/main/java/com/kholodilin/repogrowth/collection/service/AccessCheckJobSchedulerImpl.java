package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.CollectionRequestJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.service.AccessCheckJobScheduler;
import com.kholodilin.repogrowth.credentials.service.AccessCheckSchedulingUnavailable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class AccessCheckJobSchedulerImpl implements AccessCheckJobScheduler {

  private final CollectionRequestJdbcRepository requests;
  private final OrchestrationSettings settings;
  private final JsonMapper json;
  private final Clock clock;
  private final ObjectProvider<CollectorNodeMonitor> nodeMonitor;

  public AccessCheckJobSchedulerImpl(
      CollectionRequestJdbcRepository requests,
      OrchestrationSettings settings,
      JsonMapper json,
      Clock clock,
      ObjectProvider<CollectorNodeMonitor> nodeMonitor) {
    this.requests = requests;
    this.settings = settings;
    this.json = json;
    this.clock = clock;
    this.nodeMonitor = nodeMonitor;
  }

  @Override
  public void lockOwnerAccessCheck(long ownerId, long credentialVersion) {
    requests.advisoryLock(Objects.hash("access-check", ownerId, credentialVersion));
  }

  @Override
  public ScheduledJob scheduleOwnerAccessCheck(
      long ownerId,
      String ownerLogin,
      String credentialRef,
      long credentialVersion,
      AuthorizationScope authority) {
    return scheduleAccessCheck(
        "check:owner:" + ownerId, ownerLogin, credentialRef, credentialVersion, authority);
  }

  @Override
  public void lockUserAccessCheck(long userId, long credentialVersion) {
    requests.advisoryLock(Objects.hash("user-access-check", userId, credentialVersion));
  }

  @Override
  public ScheduledJob scheduleUserAccessCheck(
      long userId,
      String githubLogin,
      String credentialRef,
      long credentialVersion,
      AuthorizationScope authority) {
    String login = githubLogin == null || githubLogin.isBlank() ? "user-" + userId : githubLogin;
    return scheduleAccessCheck(
        "check:user:" + userId, login, credentialRef, credentialVersion, authority);
  }

  private ScheduledJob scheduleAccessCheck(
      String targetKey,
      String ownerLogin,
      String credentialRef,
      long credentialVersion,
      AuthorizationScope authority) {
    if (settings == null || !settings.enabled()) {
      throw new AccessCheckSchedulingUnavailable(
          "Collector is not available to check GitHub access.");
    }
    AssignedNode assigned = ensureCollectorNode(settings.defaultPool(), credentialRef);
    UUID requestId = UUID.randomUUID();
    Long request = requests.insertCredentialRequest(requestId, LocalDate.now(clock), credentialRef);
    Instant deadline =
        Instant.now(clock)
            .plus(settings.jobTimeout())
            .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    Parameters parameters = new Parameters(ownerLogin, null, null, null, null, null, false);
    Map<String, Object> frozenConfiguration = new TreeMap<>();
    frozenConfiguration.put("parameters", parameters);
    frozenConfiguration.put("authorization", authority);
    frozenConfiguration.put("growthEventSettings", Map.of());
    String frozen = json.writeValueAsString(frozenConfiguration);
    long revision = revision(TaskType.CHECK_GITHUB_ACCESS + targetKey + credentialVersion + frozen);
    UUID taskId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    Long task =
        requests.insertAccessCheckTask(
            taskId,
            request,
            targetKey,
            json.writeValueAsString(parameters),
            frozen,
            revision,
            attemptId,
            UUID.fromString(authority.context()),
            authority.credentialRef());
    requests.insertAttempt(attemptId, task, assigned.id());
    var envelope =
        new JobRequest(
            CollectorProtocol.VERSION,
            requestId,
            taskId,
            attemptId,
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            LocalDate.now(clock),
            revision,
            parameters,
            settings.destinationRef(),
            deadline,
            authority);
    requests.insertDispatch(
        attemptId,
        OrchestrationSettings.endpoint(assigned.node()),
        json.writeValueAsString(envelope),
        deadline);
    return new ScheduledJob(requestId, taskId, attemptId);
  }

  private AssignedNode ensureCollectorNode(String pool, String routingKey) {
    CollectorNodeMonitor monitor = nodeMonitor.getIfAvailable();
    var candidates =
        settings.nodes().stream()
            .filter(n ->
                n.enabled()
                    && n.pool().equals(pool)
                    && (monitor == null || monitor.eligible(n.key())))
            .sorted(Comparator.comparing(OrchestrationSettings.Node::key))
            .toList();
    if (candidates.isEmpty()) {
      throw ApiException.serviceUnavailable("No collector is configured for the repository pool");
    }
    var node = candidates.get(Math.floorMod(routingKey.hashCode(), candidates.size()));
    Long id =
        requests.upsertCollectorNode(node.key(), node.pool(), OrchestrationSettings.endpoint(node));
    return new AssignedNode(id, node);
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

  private record AssignedNode(long id, OrchestrationSettings.Node node) {}
}

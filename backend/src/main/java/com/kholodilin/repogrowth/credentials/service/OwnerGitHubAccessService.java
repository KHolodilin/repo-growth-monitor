package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.CollectionRequestJdbcRepository;
import com.kholodilin.repogrowth.collection.service.CollectorNodeMonitor;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.OwnerGitHubAccessModels.*;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.repository.OwnerAdminJdbcRepository.OwnerAdminRow;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class OwnerGitHubAccessService {

  private final CredentialVault vault;
  private final OwnerGitHubAccessJdbcRepository checks;
  private final OwnerAccessPolicy access;
  private final OwnerAdminService ownerAdmins;
  private final CollectionRequestJdbcRepository requests;
  private final OrchestrationSettings settings;
  private final TransactionTemplate tx;
  private final JsonMapper json;
  private final Clock clock;

  @Autowired(required = false)
  private CollectorNodeMonitor nodeMonitor;

  public OwnerGitHubAccessService(
      CredentialVault vault,
      OwnerGitHubAccessJdbcRepository checks,
      OwnerAccessPolicy access,
      OwnerAdminService ownerAdmins,
      CollectionRequestJdbcRepository requests,
      OrchestrationSettings settings,
      PlatformTransactionManager tm,
      JsonMapper json,
      Clock clock) {
    this.vault = vault;
    this.checks = checks;
    this.access = access;
    this.ownerAdmins = ownerAdmins;
    this.requests = requests;
    this.settings = settings;
    this.tx = new TransactionTemplate(tm);
    this.json = json;
    this.clock = clock;
  }

  public ConnectionResponse getConnection(String ownerLogin, Authentication authentication) {
    OwnerAdminRow owner = requireOwnerAdmin(ownerLogin, authentication);
    Optional<OwnerCredentialMetadata> credential = vault.findActiveOwnerCredential(owner.ownerId());
    if (credential.isEmpty()) {
      return new ConnectionResponse(ownerRef(owner), false, null);
    }
    OwnerCredentialMetadata meta = credential.get();
    LastCheck lastCheck =
        checks
            .findLatestForOwnerAndVersion(owner.ownerId(), meta.version())
            .map(this::toLastCheck)
            .orElse(null);
    return new ConnectionResponse(
        ownerRef(owner),
        true,
        new CredentialView(
            meta.name(), meta.description(), meta.version(), meta.expiresAt(), lastCheck));
  }

  public ConnectionResponse addToken(
      String ownerLogin,
      Authentication authentication,
      String name,
      String description,
      String token,
      Instant expiresAt) {
    AppUser user = access.requireAuthenticated(authentication);
    OwnerAdminRow owner = requireOwnerAdmin(ownerLogin, authentication);
    vault.putOwnerToken(owner.ownerId(), name, description, token, expiresAt, user.id());
    return getConnection(ownerLogin, authentication);
  }

  public ConnectionResponse replaceToken(
      String ownerLogin,
      Authentication authentication,
      String token,
      Instant expiresAt,
      long expectedVersion) {
    requireOwnerAdmin(ownerLogin, authentication);
    OwnerAdminRow owner =
        ownerAdmins
            .findOwnerByLogin(ownerLogin)
            .orElseThrow(() -> ApiException.notFound("Owner not found"));
    vault.replaceOwnerToken(owner.ownerId(), token, expiresAt, expectedVersion);
    return getConnection(ownerLogin, authentication);
  }

  public void deleteToken(String ownerLogin, Authentication authentication) {
    OwnerAdminRow owner = requireOwnerAdmin(ownerLogin, authentication);
    vault.revokeOwnerToken(owner.ownerId());
  }

  public CheckResponse startCheck(String ownerLogin, Authentication authentication) {
    OwnerAdminRow owner = requireOwnerAdmin(ownerLogin, authentication);
    OwnerCredentialMetadata credential =
        vault
            .findActiveOwnerCredential(owner.ownerId())
            .orElseThrow(() -> ApiException.validation("Add a GitHub token before checking access"));
    return tx.execute(status -> {
      requests.advisoryLock(Objects.hash("access-check", owner.ownerId(), credential.version()));
      var inFlight = checks.findInFlightForOwnerAndVersion(owner.ownerId(), credential.version());
      if (inFlight.isPresent()) {
        return toCheckResponse(inFlight.get(), true);
      }
      if (settings == null || !settings.enabled()) {
        Instant now = clock.instant();
        UUID checkId = UUID.randomUUID();
        checks.insert(
            new AccessCheckRow(
                checkId,
                owner.ownerId(),
                credential.ref(),
                credential.version(),
                "UNAVAILABLE",
                "UNAVAILABLE",
                "Collector is not available to check GitHub access.",
                null,
                now,
                now,
                now));
        return toCheckResponse(checks.findById(checkId).orElseThrow(), false);
      }
      AuthorizationScope authority = vault.discoveryScope(credential.ref());
      AssignedNode assigned = ensureCollectorNode(settings.defaultPool(), credential.ref());
      UUID requestId = UUID.randomUUID();
      Long request =
          requests.insertCredentialRequest(requestId, LocalDate.now(clock), credential.ref());
      Instant deadline =
          Instant.now(clock)
              .plus(settings.jobTimeout())
              .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
      Parameters parameters = new Parameters(owner.login(), null, null, null, null, null, false);
      Map<String, Object> frozenConfiguration = new TreeMap<>();
      frozenConfiguration.put("parameters", parameters);
      frozenConfiguration.put("authorization", authority);
      frozenConfiguration.put("growthEventSettings", Map.of());
      String frozen = json.writeValueAsString(frozenConfiguration);
      String targetKey = "check:owner:" + owner.ownerId();
      long revision =
          revision(TaskType.CHECK_GITHUB_ACCESS + targetKey + credential.version() + frozen);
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
      Instant now = clock.instant();
      UUID checkId = UUID.randomUUID();
      checks.insert(
          new AccessCheckRow(
              checkId,
              owner.ownerId(),
              credential.ref(),
              credential.version(),
              "PENDING",
              null,
              null,
              taskId,
              null,
              now,
              now));
      return toCheckResponse(checks.findById(checkId).orElseThrow(), false);
    });
  }

  public CheckResponse getCheck(
      String ownerLogin, UUID checkId, Authentication authentication) {
    OwnerAdminRow owner = requireOwnerAdmin(ownerLogin, authentication);
    AccessCheckRow row =
        checks
            .findByIdForOwner(checkId, owner.ownerId())
            .orElseThrow(() -> ApiException.notFound("Check not found"));
    return toCheckResponse(row, false);
  }

  public void applyCheckResult(UUID taskPublicId, ResultDelivery result) {
    tx.executeWithoutResult(status -> {
      AccessCheckRow row = checks.findByCollectionTaskId(taskPublicId).orElse(null);
      if (row == null) return;
      Optional<OwnerCredentialMetadata> active =
          vault.findActiveOwnerCredential(row.ownerId());
      if (active.isEmpty() || active.get().version() != row.credentialVersion()) {
        // Late result for a replaced/deleted token — keep history, do not flip current card.
        return;
      }
      Instant checkedAt = clock.instant();
      if (result.status() == JobState.FAILED) {
        Mapped mapped = mapFailure(result.failure());
        checks.updateResult(row.id(), mapped.state(), mapped.resultCode(), mapped.summary(), checkedAt);
        return;
      }
      if (result.status() != JobState.SUCCEEDED || result.snapshot() == null) {
        checks.updateResult(
            row.id(),
            "UNAVAILABLE",
            "UNAVAILABLE",
            "Check result was incomplete.",
            checkedAt);
        return;
      }
      AccessCheckObservation observation = result.snapshot().accessCheck();
      if (observation == null) {
        checks.updateResult(
            row.id(),
            "UNAVAILABLE",
            "UNAVAILABLE",
            "Collector did not return an access check observation.",
            checkedAt);
        return;
      }
      Mapped mapped = mapObservation(observation);
      checks.updateResult(row.id(), mapped.state(), mapped.resultCode(), mapped.summary(), checkedAt);
    });
  }

  private OwnerAdminRow requireOwnerAdmin(String ownerLogin, Authentication authentication) {
    OwnerAdminRow owner =
        ownerAdmins
            .findOwnerByLogin(ownerLogin)
            .orElseThrow(() -> ApiException.notFound("Owner not found"));
    access.requireAdmin(authentication, owner.ownerId());
    return owner;
  }

  private static OwnerRef ownerRef(OwnerAdminRow owner) {
    return new OwnerRef(owner.ownerId(), owner.login(), owner.ownerType());
  }

  private LastCheck toLastCheck(AccessCheckRow row) {
    return new LastCheck(
        row.id(),
        row.credentialVersion(),
        row.state(),
        row.checkedAt(),
        row.resultCode(),
        row.summary());
  }

  private CheckResponse toCheckResponse(AccessCheckRow row, boolean coalesced) {
    return new CheckResponse(
        row.id(),
        row.credentialVersion(),
        row.state(),
        row.checkedAt(),
        row.resultCode(),
        row.summary(),
        coalesced);
  }

  private AssignedNode ensureCollectorNode(String pool, String routingKey) {
    List<OrchestrationSettings.Node> candidates =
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

  private static Mapped mapObservation(AccessCheckObservation observation) {
    String outcome = observation.outcome();
    return switch (outcome) {
      case "SUCCESS" -> new Mapped("SUCCESS", "SUCCESS", observation.summary());
      case "NO_REPOS" -> new Mapped("NO_REPOS", "NO_REPOS", observation.summary());
      case "TOKEN_REJECTED" ->
          new Mapped("TOKEN_REJECTED", "TOKEN_REJECTED", observation.summary());
      case "PARTIAL" -> new Mapped("PARTIAL", "PARTIAL", observation.summary());
      case "RATE_LIMITED" -> new Mapped("RATE_LIMITED", "RATE_LIMITED", observation.summary());
      case "UNAVAILABLE" -> new Mapped("UNAVAILABLE", "UNAVAILABLE", observation.summary());
      default -> new Mapped("UNAVAILABLE", outcome, observation.summary());
    };
  }

  private static Mapped mapFailure(Failure failure) {
    if (failure == null) {
      return new Mapped(
          "UNAVAILABLE", "UNAVAILABLE", "Collector failed while checking GitHub access.");
    }
    return switch (failure.code()) {
      case RATE_LIMITED ->
          new Mapped("RATE_LIMITED", "RATE_LIMITED", "GitHub rate limit blocked the access check.");
      case AUTHENTICATION_FAILED, PERMISSION_DENIED ->
          new Mapped("TOKEN_REJECTED", "TOKEN_REJECTED", "GitHub rejected the token.");
      case SOURCE_UNAVAILABLE, DEADLINE_EXCEEDED, INTERNAL_ERROR ->
          new Mapped(
              "UNAVAILABLE",
              failure.code().name(),
              "Check temporarily unavailable. Try again later.");
      default ->
          new Mapped(
              "UNAVAILABLE",
              failure.code().name(),
              failure.message() == null || failure.message().isBlank()
                  ? "Check temporarily unavailable. Try again later."
                  : failure.message());
    };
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

  private record Mapped(String state, String resultCode, String summary) {}
}

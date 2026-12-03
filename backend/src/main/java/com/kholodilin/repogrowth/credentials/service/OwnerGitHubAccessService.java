package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.OwnerGitHubAccessModels.*;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.OwnerGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.credentials.service.AccessCheckJobScheduler.ScheduledJob;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class OwnerGitHubAccessService {

  private final CredentialVault vault;
  private final OwnerGitHubAccessJdbcRepository checks;
  private final OwnerAdminService ownerAdmins;
  private final AccessCheckJobScheduler accessCheckJobs;
  private final TransactionTemplate tx;
  private final Clock clock;

  public OwnerGitHubAccessService(
      CredentialVault vault,
      OwnerGitHubAccessJdbcRepository checks,
      OwnerAdminService ownerAdmins,
      @Lazy @Autowired(required = false) AccessCheckJobScheduler accessCheckJobs,
      PlatformTransactionManager tm,
      Clock clock) {
    this.vault = vault;
    this.checks = checks;
    this.ownerAdmins = ownerAdmins;
    this.accessCheckJobs = accessCheckJobs;
    this.tx = new TransactionTemplate(tm);
    this.clock = clock;
  }

  public ConnectionResponse getConnection(String ownerLogin, AppUser user) {
    OwnerAdminAssignment owner = requireOwnerAdmin(ownerLogin, user);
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
      AppUser user,
      String name,
      String description,
      String token,
      Instant expiresAt) {
    OwnerAdminAssignment owner = requireOwnerAdmin(ownerLogin, user);
    String label =
        name == null || name.isBlank() ? owner.login() + " · primary" : name.trim();
    vault.putOwnerToken(owner.ownerId(), label, blankToNull(description), token, expiresAt, user.id());
    return getConnection(ownerLogin, user);
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  public ConnectionResponse replaceToken(
      String ownerLogin,
      AppUser user,
      String token,
      Instant expiresAt,
      long expectedVersion) {
    requireOwnerAdmin(ownerLogin, user);
    OwnerAdminAssignment owner =
        ownerAdmins
            .findOwnerByLogin(ownerLogin)
            .orElseThrow(() -> ApiException.notFound("Owner not found"));
    vault.replaceOwnerToken(owner.ownerId(), token, expiresAt, expectedVersion);
    return getConnection(ownerLogin, user);
  }

  public void deleteToken(String ownerLogin, AppUser user) {
    OwnerAdminAssignment owner = requireOwnerAdmin(ownerLogin, user);
    vault.revokeOwnerToken(owner.ownerId());
  }

  public CheckResponse startCheck(String ownerLogin, AppUser user) {
    OwnerAdminAssignment owner = requireOwnerAdmin(ownerLogin, user);
    OwnerCredentialMetadata credential =
        vault
            .findActiveOwnerCredential(owner.ownerId())
            .orElseThrow(() -> ApiException.validation("Add a GitHub token before checking access"));
    return tx.execute(
        status -> {
          if (accessCheckJobs != null) {
            accessCheckJobs.lockOwnerAccessCheck(owner.ownerId(), credential.version());
          }
          var inFlight =
              checks.findInFlightForOwnerAndVersion(owner.ownerId(), credential.version());
          if (inFlight.isPresent()) {
            return toCheckResponse(inFlight.get(), true);
          }
          if (accessCheckJobs == null) {
            return insertUnavailable(owner.ownerId(), credential);
          }
          AuthorizationScope authority = vault.discoveryScope(credential.ref());
          ScheduledJob scheduled;
          try {
            scheduled =
                accessCheckJobs.scheduleOwnerAccessCheck(
                    owner.ownerId(),
                    owner.login(),
                    credential.ref(),
                    credential.version(),
                    authority);
          } catch (AccessCheckSchedulingUnavailable unavailable) {
            return insertUnavailable(owner.ownerId(), credential);
          }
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
                  scheduled.taskId(),
                  null,
                  now,
                  now));
          return toCheckResponse(checks.findById(checkId).orElseThrow(), false);
        });
  }

  public CheckResponse getCheck(String ownerLogin, UUID checkId, AppUser user) {
    OwnerAdminAssignment owner = requireOwnerAdmin(ownerLogin, user);
    AccessCheckRow row =
        checks
            .findByIdForOwner(checkId, owner.ownerId())
            .orElseThrow(() -> ApiException.notFound("Check not found"));
    return toCheckResponse(row, false);
  }

  public void applyCheckResult(UUID taskPublicId, ResultDelivery result) {
    tx.executeWithoutResult(
        status -> {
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
            checks.updateResult(
                row.id(), mapped.state(), mapped.resultCode(), mapped.summary(), checkedAt);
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
          checks.updateResult(
              row.id(), mapped.state(), mapped.resultCode(), mapped.summary(), checkedAt);
        });
  }

  private CheckResponse insertUnavailable(long ownerId, OwnerCredentialMetadata credential) {
    Instant now = clock.instant();
    UUID checkId = UUID.randomUUID();
    checks.insert(
        new AccessCheckRow(
            checkId,
            ownerId,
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

  private OwnerAdminAssignment requireOwnerAdmin(String ownerLogin, AppUser user) {
    if (user == null || !user.enabled()) {
      throw ApiException.unauthorized("Authentication required");
    }
    OwnerAdminAssignment owner =
        ownerAdmins
            .findOwnerByLogin(ownerLogin)
            .orElseThrow(() -> ApiException.notFound("Owner not found"));
    if (!ownerAdmins.isAdmin(user.id(), owner.ownerId())) {
      throw ApiException.notFound("Owner not found");
    }
    return owner;
  }

  private static OwnerRef ownerRef(OwnerAdminAssignment owner) {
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

  private record Mapped(String state, String resultCode, String summary) {}
}

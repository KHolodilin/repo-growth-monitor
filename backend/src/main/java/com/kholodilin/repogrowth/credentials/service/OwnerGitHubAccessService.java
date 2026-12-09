package com.kholodilin.repogrowth.credentials.service;


import com.kholodilin.repogrowth.credentials.model.AccessCheckSchedulingUnavailable;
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
import org.springframework.transaction.support.TransactionTemplate;
import com.kholodilin.repogrowth.credentials.util.GitHubAccessCheckMapping;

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
      TransactionTemplate tx,
      Clock clock) {
    this.tx = tx;
    this.vault = vault;
    this.checks = checks;
    this.ownerAdmins = ownerAdmins;
    this.accessCheckJobs = accessCheckJobs;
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
    String label = name == null || name.isBlank() ? owner.login() + " · primary" : name.trim();
    vault.putOwnerToken(
        owner.ownerId(), label, blankToNull(description), token, expiresAt, user.id());
    return getConnection(ownerLogin, user);
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  public ConnectionResponse replaceToken(
      String ownerLogin, AppUser user, String token, Instant expiresAt, long expectedVersion) {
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
            .orElseThrow(
                () -> ApiException.validation("Add a GitHub token before checking access"));
    return tx.execute(status -> {
      if (accessCheckJobs != null) {
        accessCheckJobs.lockOwnerAccessCheck(owner.ownerId(), credential.version());
      }
      var inFlight = checks.findInFlightForOwnerAndVersion(owner.ownerId(), credential.version());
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
                owner.ownerId(), owner.login(), credential.ref(), credential.version(), authority);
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
    tx.executeWithoutResult(status -> {
      AccessCheckRow row = checks.findByCollectionTaskId(taskPublicId).orElse(null);
      if (row == null) return;
      Optional<OwnerCredentialMetadata> active = vault.findActiveOwnerCredential(row.ownerId());
      if (active.isEmpty() || active.get().version() != row.credentialVersion()) {
        // Late result for a replaced/deleted token — keep history, do not flip current card.
        return;
      }
      GitHubAccessCheckMapping.applyDelivery(
          result,
          clock.instant(),
          (state, resultCode, summary, checkedAt) ->
              checks.updateResult(row.id(), state, resultCode, summary, checkedAt));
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
}

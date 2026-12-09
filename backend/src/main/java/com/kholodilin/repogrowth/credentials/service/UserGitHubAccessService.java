package com.kholodilin.repogrowth.credentials.service;


import com.kholodilin.repogrowth.credentials.model.AccessCheckSchedulingUnavailable;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.*;
import com.kholodilin.repogrowth.credentials.repository.UserGitHubAccessJdbcRepository;
import com.kholodilin.repogrowth.credentials.repository.UserGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.credentials.service.AccessCheckJobScheduler.ScheduledJob;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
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
public class UserGitHubAccessService {

  private final CredentialVault vault;
  private final UserGitHubAccessJdbcRepository checks;
  private final UserAccountService users;
  private final AccessCheckJobScheduler accessCheckJobs;
  private final TransactionTemplate tx;
  private final Clock clock;

  public UserGitHubAccessService(
      CredentialVault vault,
      UserGitHubAccessJdbcRepository checks,
      UserAccountService users,
      @Lazy @Autowired(required = false) AccessCheckJobScheduler accessCheckJobs,
      TransactionTemplate tx,
      Clock clock) {
    this.tx = tx;
    this.vault = vault;
    this.checks = checks;
    this.users = users;
    this.accessCheckJobs = accessCheckJobs;
    this.clock = clock;
  }

  public ConnectionResponse getConnection(AppUser user) {
    requireUser(user);
    Optional<UserCredentialMetadata> credential = vault.findActiveUserCredential(user.id());
    if (credential.isEmpty()) {
      return new ConnectionResponse(false, null);
    }
    UserCredentialMetadata meta = credential.get();
    LastCheck lastCheck =
        checks
            .findLatestForUserAndVersion(user.id(), meta.version())
            .map(row ->
                GitHubAccessCheckMapping.userLastCheck(
                    row.id(),
                    row.credentialVersion(),
                    row.state(),
                    row.checkedAt(),
                    row.resultCode(),
                    row.summary()))
            .orElse(null);
    return new ConnectionResponse(
        true,
        new CredentialView(
            meta.name(), meta.description(), meta.version(), meta.expiresAt(), lastCheck));
  }

  public ConnectionResponse addToken(
      AppUser user, String name, String description, String token, Instant expiresAt) {
    requireUser(user);
    String label =
        name == null || name.isBlank() ? user.displayName() + " · personal" : name.trim();
    vault.putUserToken(user.id(), label, blankToNull(description), token, expiresAt, user.id());
    return getConnection(user);
  }

  public ConnectionResponse replaceToken(
      AppUser user, String token, Instant expiresAt, long expectedVersion) {
    requireUser(user);
    vault.replaceUserToken(user.id(), token, expiresAt, expectedVersion);
    return getConnection(user);
  }

  public void deleteToken(AppUser user) {
    requireUser(user);
    vault.revokeUserToken(user.id());
  }

  public CheckResponse startCheck(AppUser user) {
    requireUser(user);
    UserCredentialMetadata credential =
        vault
            .findActiveUserCredential(user.id())
            .orElseThrow(
                () -> ApiException.validation("Add a GitHub token before checking access"));
    return tx.execute(status -> {
      if (accessCheckJobs != null) {
        accessCheckJobs.lockUserAccessCheck(user.id(), credential.version());
      }
      var inFlight = checks.findInFlightForUserAndVersion(user.id(), credential.version());
      if (inFlight.isPresent()) {
        return userCheckResponse(inFlight.get(), true);
      }
      if (accessCheckJobs == null) {
        return insertUnavailable(user.id(), credential);
      }
      AuthorizationScope authority = vault.discoveryScope(credential.ref());
      String githubLogin = users.findGithubLogin(user.id()).orElse("user-" + user.id());
      ScheduledJob scheduled;
      try {
        scheduled =
            accessCheckJobs.scheduleUserAccessCheck(
                user.id(), githubLogin, credential.ref(), credential.version(), authority);
      } catch (AccessCheckSchedulingUnavailable unavailable) {
        return insertUnavailable(user.id(), credential);
      }
      Instant now = clock.instant();
      UUID checkId = UUID.randomUUID();
      checks.insert(
          new AccessCheckRow(
              checkId,
              user.id(),
              credential.ref(),
              credential.version(),
              "PENDING",
              null,
              null,
              scheduled.taskId(),
              null,
              now,
              now));
      return userCheckResponse(checks.findById(checkId).orElseThrow(), false);
    });
  }

  public CheckResponse getCheck(AppUser user, UUID checkId) {
    requireUser(user);
    AccessCheckRow row =
        checks
            .findByIdForUser(checkId, user.id())
            .orElseThrow(() -> ApiException.notFound("Check not found"));
    return userCheckResponse(row, false);
  }

  public void applyCheckResult(UUID taskPublicId, ResultDelivery result) {
    tx.executeWithoutResult(status -> {
      AccessCheckRow row = checks.findByCollectionTaskId(taskPublicId).orElse(null);
      if (row == null) return;
      Optional<UserCredentialMetadata> active = vault.findActiveUserCredential(row.userId());
      if (active.isEmpty() || active.get().version() != row.credentialVersion()) {
        return;
      }
      GitHubAccessCheckMapping.applyDelivery(
          result,
          clock.instant(),
          (state, resultCode, summary, checkedAt) ->
              checks.updateResult(row.id(), state, resultCode, summary, checkedAt));
    });
  }

  public boolean isConfigured(long userId) {
    return vault.findActiveUserCredential(userId).isPresent();
  }

  private CheckResponse insertUnavailable(long userId, UserCredentialMetadata credential) {
    Instant now = clock.instant();
    UUID checkId = UUID.randomUUID();
    checks.insert(
        new AccessCheckRow(
            checkId,
            userId,
            credential.ref(),
            credential.version(),
            "UNAVAILABLE",
            "UNAVAILABLE",
            "Collector is not available to check GitHub access.",
            null,
            now,
            now,
            now));
    return userCheckResponse(checks.findById(checkId).orElseThrow(), false);
  }

  private static void requireUser(AppUser user) {
    if (user == null || !user.enabled()) {
      throw ApiException.unauthorized("Authentication required");
    }
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private static CheckResponse userCheckResponse(AccessCheckRow row, boolean coalesced) {
    return GitHubAccessCheckMapping.userCheckResponse(
        row.id(),
        row.credentialVersion(),
        row.state(),
        row.checkedAt(),
        row.resultCode(),
        row.summary(),
        coalesced);
  }
}

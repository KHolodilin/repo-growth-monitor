package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.repository.AppUserJdbcRepository;
import com.kholodilin.repogrowth.identity.repository.UserExternalIdentityJdbcRepository;
import com.kholodilin.repogrowth.identity.security.OidcLoginSuccessHandler;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAccountService {

  private final AppUserJdbcRepository users;
  private final UserExternalIdentityJdbcRepository externalIdentities;
  private final Clock clock;

  public UserAccountService(
      AppUserJdbcRepository users,
      UserExternalIdentityJdbcRepository externalIdentities,
      Clock clock) {
    this.users = users;
    this.externalIdentities = externalIdentities;
    this.clock = clock;
  }

  public Optional<AppUser> findById(long id) {
    return users.findById(id);
  }

  public Optional<String> findGithubLogin(long userId) {
    return externalIdentities.findGithubLoginByUserId(userId);
  }

  public Optional<AppUser> findByIssuerAndSub(String issuer, String sub) {
    return users.findByIssuerAndSub(issuer, sub);
  }

  public List<AppUser> list() {
    return users.findAll();
  }

  @Transactional
  public AppUser ensureOnLogin(String issuer, String sub, String displayName) {
    Optional<AppUser> existing = findLinkedOrDirect(issuer, sub);
    AppUser user =
        existing.orElseGet(() -> users.insertUser(issuer, sub, blankToSub(displayName, sub)));
    users.ensureRole(user.id(), AppRole.USER);
    users.touchLogin(user.id(), Instant.now(clock));
    if (isGitHubIssuer(issuer)) {
      Long githubId = parseLong(sub);
      externalIdentities.upsert(user.id(), issuer, sub, githubId, displayName);
    }
    return users.findById(user.id()).orElseThrow();
  }

  /**
   * Links a GitHub (mock|live) identity onto an existing app user without changing that user's
   * primary issuer/sub row or roles. Idempotent.
   */
  @Transactional
  public void linkExternalIdentity(
      long userId, String provider, String subject, Long githubId, String githubLogin) {
    externalIdentities.upsert(userId, provider, subject, githubId, githubLogin);
  }

  @Transactional
  public AppUser ensureMockUser(String issuer, String sub, String displayName) {
    return users
        .findByIssuerAndSub(issuer, sub)
        .orElseGet(() -> {
          AppUser created = users.insertUser(issuer, sub, blankToSub(displayName, sub));
          users.ensureRole(created.id(), AppRole.USER);
          // First insert only: mock username "admin" starts as ADMIN. Later CLI revoke/grant wins.
          if ("admin".equals(sub)) {
            users.ensureRole(created.id(), AppRole.ADMIN);
          }
          return users.findById(created.id()).orElseThrow();
        });
  }

  @Transactional
  public AppUser grantAdmin(long userId) {
    AppUser user =
        users
            .findById(userId)
            .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
    users.ensureRole(user.id(), AppRole.USER);
    users.ensureRole(user.id(), AppRole.ADMIN);
    return users.findById(userId).orElseThrow();
  }

  @Transactional
  public AppUser revokeAdmin(long userId) {
    AppUser user =
        users
            .findById(userId)
            .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
    users.revokeRole(user.id(), AppRole.ADMIN);
    users.ensureRole(user.id(), AppRole.USER);
    return users.findById(userId).orElseThrow();
  }

  public boolean canMutate(AppUser user) {
    return user != null && user.enabled() && user.isAdmin();
  }

  private Optional<AppUser> findLinkedOrDirect(String issuer, String sub) {
    Optional<Long> linked = externalIdentities.findUserId(issuer, sub);
    if (linked.isPresent()) {
      return users.findById(linked.get());
    }
    if (isGitHubIssuer(issuer)) {
      Long githubId = parseLong(sub);
      if (githubId != null) {
        Optional<Long> byGithub = externalIdentities.findUserIdByGitHubId(issuer, githubId);
        if (byGithub.isPresent()) {
          return users.findById(byGithub.get());
        }
      }
    }
    return users.findByIssuerAndSub(issuer, sub);
  }

  private static boolean isGitHubIssuer(String issuer) {
    return OidcLoginSuccessHandler.GITHUB_LIVE_ISSUER.equals(issuer)
        || OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER.equals(issuer);
  }

  private static Long parseLong(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return Long.parseLong(raw.trim());
    } catch (NumberFormatException ex) {
      return null;
    }
  }

  private static String blankToSub(String displayName, String sub) {
    if (displayName == null || displayName.isBlank()) {
      return sub;
    }
    return displayName.trim();
  }
}

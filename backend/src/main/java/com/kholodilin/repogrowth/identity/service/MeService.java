package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.MeResponse;
import com.kholodilin.repogrowth.identity.util.MeResponseFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** Loads account and optional cabinet facts for {@code /api/v1/me}. */
@RequiredArgsConstructor
@Service
public class MeService {

  private final UserAccountService users;
  private final AdminOwnerService adminOwners;
  private final ObjectProvider<PersonalCabinetSignals> cabinetSignals;

  public MeResponse forUserId(long userId, String loginUrl) {
    AppUser user = users.findById(userId).orElse(null);
    if (user == null || !user.enabled()) {
      return MeResponseFactory.anonymous(loginUrl);
    }
    String ownerLogin = null;
    if (user.isAdmin()) {
      ownerLogin = adminOwners.ownerLogin().orElse(null);
    }
    PersonalCabinetSignals cabinet = cabinetSignals.getIfAvailable();
    boolean githubAccessConfigured = cabinet != null && cabinet.githubAccessConfigured(user.id());
    int trackedRepositoryCount = cabinet == null ? 0 : cabinet.trackedRepositoryCount(user.id());
    return MeResponseFactory.authenticated(
        user, loginUrl, ownerLogin, githubAccessConfigured, trackedRepositoryCount);
  }
}

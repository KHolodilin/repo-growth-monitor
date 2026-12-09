package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

/** Validates mock username/password credentials and builds an authenticated token. */
public final class MockCredentialAuthenticator {

  private MockCredentialAuthenticator() {}

  public static Authentication authenticate(
      Authentication authentication, MockUserCatalog catalog, UserAccountService users) {
    String username = authentication.getName();
    Object credentials = authentication.getCredentials();
    String password = credentials == null ? "" : credentials.toString();
    MockUserDefinition definition =
        catalog
            .find(username)
            .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));
    requireMatchingPassword(definition, password);
    if (!definition.enabled()) {
      throw new DisabledException("Account disabled");
    }
    AppUser user = catalog.requireSynced(username);
    if (!user.enabled()) {
      throw new DisabledException("Account disabled");
    }
    users.ensureOnLogin(MockUserCatalog.ISSUER, user.oidcSub(), user.displayName());
    AppUser refreshed = users.findById(user.id()).orElse(user);
    AppUserPrincipal principal = new AppUserPrincipal(refreshed.id(), refreshed.displayName());
    return UsernamePasswordAuthenticationToken.authenticated(
        principal, null, SecurityAuthorities.from(refreshed));
  }

  private static void requireMatchingPassword(MockUserDefinition definition, String password) {
    if (definition.password() == null || !definition.password().equals(password)) {
      throw new BadCredentialsException("Invalid username or password");
    }
  }
}

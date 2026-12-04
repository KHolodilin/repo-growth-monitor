package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.service.AdminOwnerService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Shared OAuth2 login success path for OIDC (Keycloak/Zitadel) and GitHub. Maps the external
 * principal into {@link AppUserPrincipal} using issuer/sub (GitHub uses provider namespace +
 * numeric id).
 */
@Component
public class OidcLoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

  public static final String GITHUB_LIVE_ISSUER = "github";
  public static final String GITHUB_MOCK_ISSUER = "github-mock";

  private final UserAccountService users;
  private final AuthProvider provider;
  private final ObjectProvider<GitHubOAuthRuntime> githubOAuth;
  private final String oidcIssuerUri;
  private final Clock clock;
  private final AdminOwnerService adminOwners;
  private final SecurityContextRepository securityContextRepository =
      new HttpSessionSecurityContextRepository();

  public OidcLoginSuccessHandler(
      UserAccountService users,
      AuthProvider provider,
      ObjectProvider<GitHubOAuthRuntime> githubOAuth,
      @Value("${auth.oidc.issuer-uri:}") String oidcIssuerUri,
      Clock clock,
      AdminOwnerService adminOwners) {
    this.users = users;
    this.provider = provider;
    this.githubOAuth = githubOAuth;
    this.oidcIssuerUri = oidcIssuerUri;
    this.clock = clock;
    this.adminOwners = adminOwners;
    setDefaultTargetUrl("/");
    setAlwaysUseDefaultTargetUrl(true);
  }

  @Override
  protected String determineTargetUrl(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
    return GitHubAccessLoginRedirect.allowedTarget(request)
        .orElseGet(() ->
            authentication.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"))
                ? adminOwners.adminRepositoriesPath()
                : "/");
  }

  @Override
  public void onAuthenticationSuccess(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication)
      throws ServletException, IOException {
    LoginIdentity identity = resolveIdentity(authentication);
    if (identity == null) {
      super.onAuthenticationSuccess(request, response, authentication);
      return;
    }
    AppUser user =
        users.ensureOnLogin(identity.issuer(), identity.subject(), identity.displayName());
    if (!user.enabled()) {
      SecurityContextHolder.clearContext();
      HttpSession session = request.getSession(false);
      if (session != null) {
        session.invalidate();
      }
      response.sendRedirect("/login?error=disabled");
      return;
    }
    AppUserPrincipal principal = new AppUserPrincipal(user.id(), user.displayName());
    Authentication replaced =
        UsernamePasswordAuthenticationToken.authenticated(
            principal, null, SecurityAuthorities.from(user));
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(replaced);
    SecurityContextHolder.setContext(context);
    securityContextRepository.saveContext(context, request, response);
    HttpSession session = request.getSession(true);
    session.setAttribute(AbsoluteSessionTimeoutFilter.CREATED_AT_ATTR, Instant.now(clock));
    super.onAuthenticationSuccess(request, response, replaced);
  }

  private LoginIdentity resolveIdentity(Authentication authentication) {
    Object principal = authentication.getPrincipal();
    if (principal instanceof OidcUser oidcUser) {
      return new LoginIdentity(
          resolveOidcIssuer(authentication, oidcUser),
          oidcUser.getSubject(),
          resolveOidcDisplayName(oidcUser));
    }
    if (provider == AuthProvider.GITHUB && principal instanceof OAuth2User oauth2User) {
      String githubId = resolveGitHubId(oauth2User);
      if (githubId == null || githubId.isBlank()) {
        return null;
      }
      return new LoginIdentity(
          githubIssuerNamespace(), githubId, resolveGitHubDisplayName(oauth2User, githubId));
    }
    return null;
  }

  private String resolveOidcIssuer(Authentication authentication, OidcUser oidcUser) {
    if (oidcUser.getIssuer() != null) {
      return oidcUser.getIssuer().toString();
    }
    if (oidcIssuerUri != null && !oidcIssuerUri.isBlank()) {
      return oidcIssuerUri;
    }
    if (authentication instanceof OAuth2AuthenticationToken token) {
      return token.getAuthorizedClientRegistrationId();
    }
    return provider.issuerLabel();
  }

  private String githubIssuerNamespace() {
    GitHubOAuthRuntime runtime = githubOAuth.getIfAvailable();
    return runtime != null && runtime.mockMode() ? GITHUB_MOCK_ISSUER : GITHUB_LIVE_ISSUER;
  }

  private static String resolveGitHubId(OAuth2User user) {
    Object id = user.getAttribute("id");
    if (id == null) {
      id = user.getName();
    }
    return id == null ? null : String.valueOf(id);
  }

  private static String resolveGitHubDisplayName(OAuth2User user, String githubId) {
    String name = user.getAttribute("name");
    if (name != null && !name.isBlank()) {
      return name.trim();
    }
    String login = user.getAttribute("login");
    if (login != null && !login.isBlank()) {
      return login.trim();
    }
    return githubId;
  }

  private static String resolveOidcDisplayName(OidcUser oidcUser) {
    if (oidcUser.getFullName() != null && !oidcUser.getFullName().isBlank()) {
      return oidcUser.getFullName();
    }
    if (oidcUser.getPreferredUsername() != null && !oidcUser.getPreferredUsername().isBlank()) {
      return oidcUser.getPreferredUsername();
    }
    if (oidcUser.getEmail() != null && !oidcUser.getEmail().isBlank()) {
      return oidcUser.getEmail();
    }
    return oidcUser.getSubject();
  }

  private record LoginIdentity(String issuer, String subject, String displayName) {}
}

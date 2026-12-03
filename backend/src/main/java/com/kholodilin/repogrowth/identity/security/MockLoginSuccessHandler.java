package com.kholodilin.repogrowth.identity.security;

import com.kholodilin.repogrowth.identity.service.AdminOwnerService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

@Component
public class MockLoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

  private final Clock clock;
  private final AdminOwnerService adminOwners;

  public MockLoginSuccessHandler(Clock clock, AdminOwnerService adminOwners) {
    this.clock = clock;
    this.adminOwners = adminOwners;
    setDefaultTargetUrl("/");
    setAlwaysUseDefaultTargetUrl(false);
  }

  @Override
  protected String determineTargetUrl(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
    return GitHubAccessLoginRedirect.allowedTarget(request)
        .orElseGet(
            () ->
                authentication.getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"))
                    ? adminOwners.adminRepositoriesPath()
                    : "/");
  }

  @Override
  public void onAuthenticationSuccess(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication)
      throws ServletException, IOException {
    HttpSession session = request.getSession(true);
    session.setAttribute(AbsoluteSessionTimeoutFilter.CREATED_AT_ATTR, Instant.now(clock));
    try {
      super.onAuthenticationSuccess(request, response, authentication);
    } finally {
      GitHubAccessLoginRedirect.clear(request);
    }
  }
}

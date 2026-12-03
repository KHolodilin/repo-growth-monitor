package com.kholodilin.repogrowth.identity.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class GitHubAccessLoginRedirectTest {

  @Test
  void allowsOnlyWhitelistedGithubAccessPaths() {
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/github-access")).isTrue();
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/owners/northstar/github-access"))
        .isTrue();
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/owners/orbit/github-access/")).isTrue();
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/repositories")).isFalse();
    assertThat(GitHubAccessLoginRedirect.isAllowed("https://evil.example/admin/github-access"))
        .isTrue();
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/owners/../github-access")).isFalse();
    assertThat(GitHubAccessLoginRedirect.isAllowed("/login?continue=/admin/github-access"))
        .isFalse();
  }

  @Test
  void readsContinueQueryWhenAllowed() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setParameter("continue", "/admin/owners/northstar/github-access");
    assertThat(GitHubAccessLoginRedirect.allowedTarget(request))
        .contains("/admin/owners/northstar/github-access");

    request = new MockHttpServletRequest();
    request.setParameter("continue", "/admin/repositories");
    assertThat(GitHubAccessLoginRedirect.allowedTarget(request)).isEmpty();
  }
}

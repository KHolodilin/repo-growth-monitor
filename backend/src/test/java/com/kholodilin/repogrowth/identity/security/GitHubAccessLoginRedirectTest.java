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
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/repositories")).isTrue();
    assertThat(GitHubAccessLoginRedirect.isAllowed("/admin/owners/northstar/repositories"))
        .isTrue();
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
    assertThat(GitHubAccessLoginRedirect.allowedTarget(request)).contains("/admin/repositories");

    request = new MockHttpServletRequest();
    request.setParameter("continue", "/elsewhere");
    assertThat(GitHubAccessLoginRedirect.allowedTarget(request)).isEmpty();
  }

  @Test
  void remembersWhitelistedContinueInSessionAcrossFormPost() {
    MockHttpServletRequest get = new MockHttpServletRequest();
    GitHubAccessLoginRedirect.remember(get, "/admin/owners/orbit/github-access");
    assertThat(get.getSession(false).getAttribute(GitHubAccessLoginRedirect.SESSION_CONTINUE_ATTR))
        .isEqualTo("/admin/owners/orbit/github-access");

    MockHttpServletRequest post = new MockHttpServletRequest();
    post.setSession(get.getSession(false));
    assertThat(GitHubAccessLoginRedirect.allowedTarget(post))
        .contains("/admin/owners/orbit/github-access");

    GitHubAccessLoginRedirect.remember(post, "/elsewhere");
    assertThat(post.getSession(false).getAttribute(GitHubAccessLoginRedirect.SESSION_CONTINUE_ATTR))
        .isEqualTo("/admin/owners/orbit/github-access");

    GitHubAccessLoginRedirect.clear(post);
    assertThat(GitHubAccessLoginRedirect.allowedTarget(post)).isEmpty();
  }
}

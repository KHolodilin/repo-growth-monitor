package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.config.GitHubClientConfig;
import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.security.GitHubAccessLoginRedirect;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@Profile("!cli")
public class LoginPageController {

  private final AuthProvider provider;
  private final ObjectProvider<GitHubOAuthRuntime> githubOAuth;

  public LoginPageController(
      AuthProvider provider, ObjectProvider<GitHubOAuthRuntime> githubOAuth) {
    this.provider = provider;
    this.githubOAuth = githubOAuth;
  }

  @GetMapping("/login")
  public String login(
      @RequestParam(value = "error", required = false) String error,
      @RequestParam(value = "continue", required = false) String continuePath,
      HttpServletRequest request,
      Model model) {
    GitHubAccessLoginRedirect.remember(request, continuePath);
    boolean github = provider == AuthProvider.GITHUB;
    boolean mockForm = provider == AuthProvider.MOCK;
    boolean oidc = provider.isOidc();
    GitHubOAuthRuntime runtime = githubOAuth.getIfAvailable();
    model.addAttribute("github", github);
    model.addAttribute("githubMock", github && runtime != null && runtime.mockMode());
    model.addAttribute("mock", mockForm);
    model.addAttribute("oidc", oidc);
    model.addAttribute(
        "githubLoginUrl", "/oauth2/authorization/" + GitHubClientConfig.REGISTRATION_ID);
    model.addAttribute("oidcLoginUrl", "/oauth2/authorization/oidc");
    model.addAttribute("error", error);
    model.addAttribute(
        "continuePath", GitHubAccessLoginRedirect.allowedTarget(request).orElse(null));
    return "login";
  }
}

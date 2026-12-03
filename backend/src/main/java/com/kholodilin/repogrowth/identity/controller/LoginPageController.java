package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.security.GitHubAccessLoginRedirect;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@Profile("!cli")
public class LoginPageController {

  private final AuthProvider provider;

  public LoginPageController(AuthProvider provider) {
    this.provider = provider;
  }

  @GetMapping("/login")
  public String login(
      @RequestParam(value = "error", required = false) String error,
      @RequestParam(value = "continue", required = false) String continuePath,
      HttpServletRequest request,
      Model model) {
    GitHubAccessLoginRedirect.remember(request, continuePath);
    model.addAttribute("mock", provider == AuthProvider.MOCK);
    model.addAttribute("oidcLoginUrl", "/oauth2/authorization/oidc");
    model.addAttribute("error", error);
    model.addAttribute(
        "continuePath",
        GitHubAccessLoginRedirect.allowedTarget(request).orElse(null));
    return "login";
  }
}

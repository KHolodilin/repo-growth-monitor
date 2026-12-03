package com.kholodilin.repogrowth.credentials.controller;

import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.CheckResponse;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.ConnectionResponse;
import com.kholodilin.repogrowth.credentials.service.UserGitHubAccessService;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/github-access")
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class UserGitHubAccessController {

  public record AddTokenRequest(String name, String description, String token, Instant expiresAt) {
    @Override
    public String toString() {
      return "AddTokenRequest[REDACTED]";
    }
  }

  public record ReplaceTokenRequest(String token, Instant expiresAt, long expectedVersion) {
    @Override
    public String toString() {
      return "ReplaceTokenRequest[REDACTED]";
    }
  }

  private final UserGitHubAccessService access;
  private final OwnerAccessPolicy ownerAccess;

  public UserGitHubAccessController(
      UserGitHubAccessService access, OwnerAccessPolicy ownerAccess) {
    this.access = access;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping
  public ConnectionResponse get(Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return access.getConnection(user);
  }

  @PostMapping("/token")
  public ResponseEntity<ConnectionResponse> addToken(
      @RequestBody AddTokenRequest body, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    ConnectionResponse response =
        access.addToken(user, body.name(), body.description(), body.token(), body.expiresAt());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @PutMapping("/token")
  public ConnectionResponse replaceToken(
      @RequestBody ReplaceTokenRequest body, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return access.replaceToken(user, body.token(), body.expiresAt(), body.expectedVersion());
  }

  @DeleteMapping("/token")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteToken(Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    access.deleteToken(user);
  }

  @PostMapping("/checks")
  public ResponseEntity<CheckResponse> startCheck(Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return ResponseEntity.accepted().body(access.startCheck(user));
  }

  @GetMapping("/checks/{checkId}")
  public CheckResponse getCheck(@PathVariable UUID checkId, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return access.getCheck(user, checkId);
  }
}

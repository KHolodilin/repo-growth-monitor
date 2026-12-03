package com.kholodilin.repogrowth.credentials.controller;

import com.kholodilin.repogrowth.credentials.model.OwnerGitHubAccessModels.CheckResponse;
import com.kholodilin.repogrowth.credentials.model.OwnerGitHubAccessModels.ConnectionResponse;
import com.kholodilin.repogrowth.credentials.service.OwnerGitHubAccessService;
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
@RequestMapping("/api/v1/admin/owners/{owner}/github-access")
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class OwnerGitHubAccessController {

  /** Name/description are optional; the service defaults a stable per-owner label. */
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

  private final OwnerGitHubAccessService access;
  private final OwnerAccessPolicy ownerAccess;

  public OwnerGitHubAccessController(
      OwnerGitHubAccessService access, OwnerAccessPolicy ownerAccess) {
    this.access = access;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping
  public ConnectionResponse get(@PathVariable String owner, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return access.getConnection(owner, user);
  }

  @PostMapping("/token")
  public ResponseEntity<ConnectionResponse> addToken(
      @PathVariable String owner,
      @RequestBody AddTokenRequest body,
      Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    ConnectionResponse response =
        access.addToken(
            owner, user, body.name(), body.description(), body.token(), body.expiresAt());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @PutMapping("/token")
  public ConnectionResponse replaceToken(
      @PathVariable String owner,
      @RequestBody ReplaceTokenRequest body,
      Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return access.replaceToken(
        owner, user, body.token(), body.expiresAt(), body.expectedVersion());
  }

  @DeleteMapping("/token")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteToken(@PathVariable String owner, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    access.deleteToken(owner, user);
  }

  @PostMapping("/checks")
  public ResponseEntity<CheckResponse> startCheck(
      @PathVariable String owner, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return ResponseEntity.accepted().body(access.startCheck(owner, user));
  }

  @GetMapping("/checks/{checkId}")
  public CheckResponse getCheck(
      @PathVariable String owner, @PathVariable UUID checkId, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return access.getCheck(owner, checkId, user);
  }
}

package com.kholodilin.repogrowth.credentials.controller;

import com.kholodilin.repogrowth.credentials.model.OwnerGitHubAccessModels.CheckResponse;
import com.kholodilin.repogrowth.credentials.model.OwnerGitHubAccessModels.ConnectionResponse;
import com.kholodilin.repogrowth.credentials.service.OwnerGitHubAccessService;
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

  public record AddTokenRequest(
      String name, String description, String token, Instant expiresAt) {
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

  public OwnerGitHubAccessController(OwnerGitHubAccessService access) {
    this.access = access;
  }

  @GetMapping
  public ConnectionResponse get(@PathVariable String owner, Authentication authentication) {
    return access.getConnection(owner, authentication);
  }

  @PostMapping("/token")
  public ResponseEntity<ConnectionResponse> addToken(
      @PathVariable String owner,
      @RequestBody AddTokenRequest body,
      Authentication authentication) {
    ConnectionResponse response =
        access.addToken(
            owner,
            authentication,
            body.name(),
            body.description(),
            body.token(),
            body.expiresAt());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @PutMapping("/token")
  public ConnectionResponse replaceToken(
      @PathVariable String owner,
      @RequestBody ReplaceTokenRequest body,
      Authentication authentication) {
    return access.replaceToken(
        owner, authentication, body.token(), body.expiresAt(), body.expectedVersion());
  }

  @DeleteMapping("/token")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteToken(@PathVariable String owner, Authentication authentication) {
    access.deleteToken(owner, authentication);
  }

  @PostMapping("/checks")
  public ResponseEntity<CheckResponse> startCheck(
      @PathVariable String owner, Authentication authentication) {
    return ResponseEntity.accepted().body(access.startCheck(owner, authentication));
  }

  @GetMapping("/checks/{checkId}")
  public CheckResponse getCheck(
      @PathVariable String owner, @PathVariable UUID checkId, Authentication authentication) {
    return access.getCheck(owner, checkId, authentication);
  }
}

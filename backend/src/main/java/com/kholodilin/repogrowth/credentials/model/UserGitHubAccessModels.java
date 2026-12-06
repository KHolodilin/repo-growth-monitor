package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;
import java.util.UUID;

/** Response DTOs for user-scoped GitHub access APIs (never carry secrets). */
public final class UserGitHubAccessModels {

  private UserGitHubAccessModels() {}

  public record LastCheck(
      UUID id,
      long credentialVersion,
      String state,
      Instant checkedAt,
      String resultCode,
      String summary) {}

  public record CredentialView(
      String name, String description, long version, Instant expiresAt, LastCheck lastCheck) {}

  public record ConnectionResponse(boolean configured, CredentialView credential) {}

  public record CheckResponse(
      UUID checkId,
      long credentialVersion,
      String state,
      Instant checkedAt,
      String resultCode,
      String summary,
      boolean coalesced) {}
}

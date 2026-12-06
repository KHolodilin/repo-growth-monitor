package com.kholodilin.repogrowth.credentials.model;

import java.time.Instant;
import java.util.UUID;

/** Response DTOs for owner-scoped GitHub access APIs (never carry secrets). */
public final class OwnerGitHubAccessModels {

  private OwnerGitHubAccessModels() {}

  public record OwnerRef(long id, String login, String type) {}

  public record LastCheck(
      UUID id,
      long credentialVersion,
      String state,
      Instant checkedAt,
      String resultCode,
      String summary) {}

  public record CredentialView(
      String name, String description, long version, Instant expiresAt, LastCheck lastCheck) {}

  public record ConnectionResponse(OwnerRef owner, boolean configured, CredentialView credential) {}

  public record CheckResponse(
      UUID checkId,
      long credentialVersion,
      String state,
      Instant checkedAt,
      String resultCode,
      String summary,
      boolean coalesced) {}
}

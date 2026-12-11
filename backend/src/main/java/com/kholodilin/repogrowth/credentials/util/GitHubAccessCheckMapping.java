package com.kholodilin.repogrowth.credentials.util;

import com.kholodilin.collector.contracts.CollectorProtocol.AccessCheckObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.CheckResponse;
import com.kholodilin.repogrowth.credentials.model.UserGitHubAccessModels.LastCheck;
import java.time.Instant;
import java.util.UUID;

/**
 * Shared outcome mapping for owner- and user-scoped GitHub access checks. Keeps CPD from flagging
 * the twin service apply/map helpers as copy-paste.
 */
public final class GitHubAccessCheckMapping {

  private GitHubAccessCheckMapping() {}

  public record Mapped(String state, String resultCode, String summary) {}

  /** Mapped access-check outcome plus the evaluation timestamp supplied by the service. */
  public record DeliveryOutcome(Mapped mapped, Instant checkedAt) {
    public String state() {
      return mapped.state();
    }

    public String resultCode() {
      return mapped.resultCode();
    }

    public String summary() {
      return mapped.summary();
    }
  }

  public static DeliveryOutcome mapDelivery(ResultDelivery result, Instant checkedAt) {
    if (result.status() == JobState.FAILED) {
      return new DeliveryOutcome(mapFailure(result.failure()), checkedAt);
    }
    if (result.status() != JobState.SUCCEEDED || result.snapshot() == null) {
      return new DeliveryOutcome(
          new Mapped("UNAVAILABLE", "UNAVAILABLE", "Check result was incomplete."), checkedAt);
    }
    AccessCheckObservation observation = result.snapshot().accessCheck();
    if (observation == null) {
      return new DeliveryOutcome(
          new Mapped(
              "UNAVAILABLE",
              "UNAVAILABLE",
              "Collector did not return an access check observation."),
          checkedAt);
    }
    return new DeliveryOutcome(mapObservation(observation), checkedAt);
  }

  public static Mapped mapObservation(AccessCheckObservation observation) {
    String outcome = observation.outcome();
    return switch (outcome) {
      case "SUCCESS" -> new Mapped("SUCCESS", "SUCCESS", observation.summary());
      case "NO_REPOS" -> new Mapped("NO_REPOS", "NO_REPOS", observation.summary());
      case "TOKEN_REJECTED" ->
          new Mapped("TOKEN_REJECTED", "TOKEN_REJECTED", observation.summary());
      case "PARTIAL" -> new Mapped("PARTIAL", "PARTIAL", observation.summary());
      case "RATE_LIMITED" -> new Mapped("RATE_LIMITED", "RATE_LIMITED", observation.summary());
      case "UNAVAILABLE" -> new Mapped("UNAVAILABLE", "UNAVAILABLE", observation.summary());
      default -> new Mapped("UNAVAILABLE", outcome, observation.summary());
    };
  }

  public static Mapped mapFailure(Failure failure) {
    if (failure == null) {
      return new Mapped(
          "UNAVAILABLE", "UNAVAILABLE", "Collector failed while checking GitHub access.");
    }
    return switch (failure.code()) {
      case RATE_LIMITED ->
          new Mapped("RATE_LIMITED", "RATE_LIMITED", "GitHub rate limit blocked the access check.");
      case AUTHENTICATION_FAILED, PERMISSION_DENIED ->
          new Mapped("TOKEN_REJECTED", "TOKEN_REJECTED", "GitHub rejected the token.");
      case SOURCE_UNAVAILABLE, DEADLINE_EXCEEDED, INTERNAL_ERROR ->
          new Mapped(
              "UNAVAILABLE",
              failure.code().name(),
              "Check temporarily unavailable. Try again later.");
      default -> unavailableFailure(failure);
    };
  }

  private static Mapped unavailableFailure(Failure failure) {
    String summary =
        failure.message() == null || failure.message().isBlank()
            ? "Check temporarily unavailable. Try again later."
            : failure.message();
    return new Mapped("UNAVAILABLE", failure.code().name(), summary);
  }

  public static LastCheck userLastCheck(
      UUID id,
      long credentialVersion,
      String state,
      Instant checkedAt,
      String resultCode,
      String summary) {
    return new LastCheck(id, credentialVersion, state, checkedAt, resultCode, summary);
  }

  public static CheckResponse userCheckResponse(
      UUID id,
      long credentialVersion,
      String state,
      Instant checkedAt,
      String resultCode,
      String summary,
      boolean coalesced) {
    return new CheckResponse(
        id, credentialVersion, state, checkedAt, resultCode, summary, coalesced);
  }
}

package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.InMemoryQueuedJob;
import com.kholodilin.collector.model.WorkQueue;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** U03 — noisy client does not monopolize a lane. */
class FairClientClaimTest {
  @Test
  void rotatesAmongReadyClients() {
    FairClientClaim fair = new FairClientClaim();
    List<InMemoryQueuedJob> ready = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      ready.add(job(i, "noisy"));
    }
    ready.add(job(10, "small-a"));
    ready.add(job(11, "small-b"));
    List<String> served = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      InMemoryQueuedJob pick = fair.select("METRICS", List.copyOf(ready));
      served.add(pick.destination);
      ready.remove(pick);
    }
    assertThat(served).contains("small-a", "small-b");
    assertThat(served.stream().filter(d -> d.equals("noisy")).count()).isLessThanOrEqualTo(4);
  }

  @Test
  void smallClientProgressesWhenTheLargeClientSharesTheCallback() {
    FairClientClaim fair = new FairClientClaim();
    List<InMemoryQueuedJob> ready = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      ready.add(authorized(i, "rgm-results", "ctx-large", "pat-large"));
    }
    ready.add(authorized(100, "rgm-results", "ctx-small", "pat-small"));
    List<String> served = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      InMemoryQueuedJob pick = fair.select("METRICS", List.copyOf(ready));
      served.add(FairClientClaim.clientKey(pick));
      ready.remove(pick);
    }
    assertThat(served).contains("ctx-small/pat-small");
  }

  @Test
  void emptyReadyAndMalformedAuthorizationFallBack() {
    FairClientClaim fair = new FairClientClaim();
    assertThat(fair.select("METRICS", List.of())).isNull();
    assertThat(FairClientClaim.clientKey(job(1, null))).isEqualTo("unknown");
    assertThat(FairClientClaim.clientKey(job(2, "   "))).isEqualTo("unknown");
    assertThat(FairClientClaim.authorizationKey(null)).isNull();
    assertThat(FairClientClaim.authorizationKey("{\"no\":true}")).isNull();
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":")).isNull();
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":{}}")).isNull();
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":{\"context\":")).isNull();
    assertThat(
            FairClientClaim.authorizationKey(
                "{\"authorization\":{\"context\":\"c\",\"credentialRef\":\"r\"}}"))
        .isEqualTo("c/r");
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":{\"context\":\"only-ctx\"}}"))
        .isEqualTo("only-ctx/");
    assertThat(
            FairClientClaim.authorizationKey(
                "{\"authorization\":{\"credentialRef\":\"only-ref\"}}"))
        .isEqualTo("/only-ref");
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":{\"context\"}}")).isNull();
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":{\"context\":123}}")).isNull();
    assertThat(FairClientClaim.authorizationKey("{\"authorization\":{\"context\":\"unterminated}}"))
        .isNull();
  }

  private static InMemoryQueuedJob authorized(
      long id, String destination, String context, String credential) {
    String payload =
        "{\"authorization\":{\"context\":\""
            + context
            + "\",\"credentialRef\":\""
            + credential
            + "\"}}";
    return new InMemoryQueuedJob(
        id,
        UUID.randomUUID(),
        "rgm",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "hash",
        payload,
        destination,
        Instant.parse("2027-01-01T00:00:00Z"),
        Instant.parse("2026-06-01T12:00:00Z"),
        payload.length(),
        WorkQueue.METRICS);
  }

  private static InMemoryQueuedJob job(long id, String destination) {
    return new InMemoryQueuedJob(
        id,
        UUID.randomUUID(),
        "rgm",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "hash",
        "{}",
        destination,
        Instant.parse("2027-01-01T00:00:00Z"),
        Instant.parse("2026-06-01T12:00:00Z"),
        2,
        WorkQueue.METRICS);
  }
}

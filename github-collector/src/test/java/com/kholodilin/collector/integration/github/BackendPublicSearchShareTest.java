package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.integration.github.PublicPageTransport.PublicPageClaim;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.github.SearchObservation;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BackendPublicSearchShareTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final FakeTransport transport = new FakeTransport();
  private final BackendPublicSearchShare share = new BackendPublicSearchShare(transport, json);
  private final AtomicInteger fetches = new AtomicInteger();

  @Test
  void winnerPublishesAndTheNextCallerReadsTheStoredPage() throws Exception {
    SearchObservation page = publicPage();
    transport.next = new PublicPageClaim("fetch", null, null);

    SearchObservation loaded =
        share.load(
            "rgm",
            "s-0",
            () -> {
              fetches.incrementAndGet();
              return page;
            });

    assertThat(loaded.totalCount()).isEqualTo(4);
    assertThat(fetches).hasValue(1);
    assertThat(transport.completes).isEqualTo(1);
    assertThat(transport.releases).isZero();
    SearchObservation stored = json.readValue(transport.stored, SearchObservation.class);
    assertThat(stored.allPublic()).isTrue();
    assertThat(stored.items()).extracting(SearchObservation.Hit::id).containsExactly("1000");

    transport.next = new PublicPageClaim("ready", transport.stored, null);
    SearchObservation again =
        share.load(
            "rgm",
            "s-0",
            () -> {
              fetches.incrementAndGet();
              return page;
            });
    assertThat(again.totalCount()).isEqualTo(4);
    assertThat(fetches).hasValue(1);
  }

  @Test
  void waiterPollsUntilThePageIsReady() {
    SearchObservation page = publicPage();
    transport.readyPage = json.writeValueAsString(page);

    share.load(
        "rgm",
        "s-0",
        () -> {
          fetches.incrementAndGet();
          return page;
        });

    assertThat(fetches).hasValue(0);
    assertThat(transport.claims).isEqualTo(2);
  }

  @Test
  void pageThatIsNotEntirelyPublicIsNotStored() {
    transport.next = new PublicPageClaim("fetch", null, null);
    SearchObservation page = new SearchObservation(1, false, List.of(), null, false);

    SearchObservation loaded = share.load("rgm", "s-0", () -> page);

    assertThat(loaded.allPublic()).isFalse();
    assertThat(transport.completes).isZero();
    assertThat(transport.releases).isEqualTo(1);
  }

  @Test
  void claimFailureFallsBackToOneLocalFetch() {
    transport.failClaim = true;

    SearchObservation loaded =
        share.load(
            "rgm",
            "s-0",
            () -> {
              fetches.incrementAndGet();
              return publicPage();
            });

    assertThat(loaded.totalCount()).isEqualTo(4);
    assertThat(fetches).hasValue(1);
    assertThat(transport.completes).isZero();
  }

  @Test
  void fetchFailureReleasesTheClaim() {
    transport.next = new PublicPageClaim("fetch", null, null);

    assertThatThrownBy(() ->
            share.load(
                "rgm",
                "s-0",
                () -> {
                  throw new IllegalStateException("github down");
                }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(transport.releases).isEqualTo(1);
    assertThat(transport.completes).isZero();
  }

  @Test
  void blankOrUnreadableReadyPageFallsBackToFetch() {
    transport.next = new PublicPageClaim("ready", " ", null);
    SearchObservation blank =
        share.load(
            "rgm",
            "s-0",
            () -> {
              fetches.incrementAndGet();
              return publicPage();
            });
    assertThat(blank.totalCount()).isEqualTo(4);
    assertThat(fetches).hasValue(1);

    fetches.set(0);
    transport.next = new PublicPageClaim("ready", "{not-json", null);
    SearchObservation bad =
        share.load(
            "rgm",
            "s-1",
            () -> {
              fetches.incrementAndGet();
              return publicPage();
            });
    assertThat(bad.totalCount()).isEqualTo(4);
    assertThat(fetches).hasValue(1);
  }

  @Test
  void publishAndReleaseFailuresStayQuiet() {
    transport.next = new PublicPageClaim("fetch", null, null);
    transport.failComplete = true;
    assertThat(share.load("rgm", "s-0", this::publicPage).totalCount()).isEqualTo(4);
    assertThat(transport.completes).isEqualTo(1);

    transport.failComplete = false;
    transport.failRelease = true;
    transport.next = new PublicPageClaim("fetch", null, null);
    SearchObservation privatePage = new SearchObservation(1, false, List.of(), null, false);
    assertThat(share.load("rgm", "s-1", () -> privatePage).allPublic()).isFalse();
    assertThat(transport.releases).isEqualTo(1);
  }

  @Test
  void interruptedWaitFallsBackToLocalFetch() {
    transport.next = new PublicPageClaim("wait", null, Instant.now().plusSeconds(30));
    Thread.currentThread().interrupt();
    try {
      SearchObservation loaded =
          share.load(
              "rgm",
              "s-0",
              () -> {
                fetches.incrementAndGet();
                return publicPage();
              });
      assertThat(loaded.totalCount()).isEqualTo(4);
      assertThat(fetches).hasValue(1);
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void exhaustedPollsFallBackToLocalFetch() {
    FakeTransport forever = new FakeTransport();
    forever.next = new PublicPageClaim("wait", null, Instant.now());
    BackendPublicSearchShare shortShare = new BackendPublicSearchShare(forever, json, 1);
    SearchObservation loaded =
        shortShare.load(
            "rgm",
            "s-0",
            () -> {
              fetches.incrementAndGet();
              return publicPage();
            });
    assertThat(loaded.totalCount()).isEqualTo(4);
    assertThat(fetches).hasValue(1);
    assertThat(forever.claims).isEqualTo(1);
  }

  private SearchObservation publicPage() {
    return new SearchObservation(
        4,
        false,
        List.of(
            new SearchObservation.Hit(
                "1000",
                "o/tracked",
                "o",
                3,
                1,
                "Java",
                null,
                null,
                Instant.parse("2026-12-17T00:00:00Z"),
                null,
                null,
                true)),
        null,
        true);
  }

  private static final class FakeTransport implements PublicPageTransport {
    private PublicPageClaim next = new PublicPageClaim("wait", null, Instant.now());
    private String readyPage;
    private boolean failClaim;
    private boolean failComplete;
    private boolean failRelease;
    private int claims;
    private int completes;
    private int releases;
    private String stored;

    @Override
    public PublicPageClaim claim(String origin, String key) {
      claims++;
      if (failClaim) {
        throw new CredentialUnavailableException();
      }
      if (claims == 1 && "wait".equals(next.status())) {
        return next;
      }
      if (readyPage != null) {
        return new PublicPageClaim("ready", readyPage, null);
      }
      return next;
    }

    @Override
    public void complete(String origin, String key, String page) {
      completes++;
      stored = page;
      if (failComplete) {
        throw new CredentialUnavailableException();
      }
    }

    @Override
    public void release(String origin, String key) {
      releases++;
      if (failRelease) {
        throw new CredentialUnavailableException();
      }
    }
  }
}

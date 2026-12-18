package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** One public observation key is a single claim across collector node names. */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=collector-it-1",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://collector-it-1.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=test-resolve-token-0123456789abcdef"
    })
class SharedPublicPageIT extends AbstractPostgresTest {
  private static final String KEY = "api.github.com|public|SEARCH_QUERY|s-0|v1";
  private static final String PAGE = "{\"totalCount\":4,\"allPublic\":true}";

  @Autowired SharedPublicPage pages;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    jdbc.update("DELETE FROM shared_public_page");
  }

  @Test
  void oneNodeFetchesAndTheOtherReadsTheSamePage() {
    SharedPublicPage.Claim owner = pages.claim("node-a", KEY);
    assertThat(owner.status()).isEqualTo(SharedPublicPage.FETCH);

    SharedPublicPage.Claim waiting = pages.claim("node-b", KEY);
    assertThat(waiting.status()).isEqualTo(SharedPublicPage.WAIT);
    assertThat(waiting.retryAt()).isAfter(Instant.now().minusSeconds(2));

    assertThat(pages.complete("node-b", KEY, PAGE)).isFalse();
    assertThat(pages.complete("node-a", KEY, PAGE)).isTrue();

    SharedPublicPage.Claim ready = pages.claim("node-b", KEY);
    assertThat(ready.status()).isEqualTo(SharedPublicPage.READY);
    assertThat(ready.page()).isEqualTo(PAGE);
    assertThat(pages.claim("node-c", KEY).page()).isEqualTo(PAGE);
  }

  @Test
  void releaseLetsTheNextNodeFetch() {
    assertThat(pages.claim("node-a", KEY).status()).isEqualTo(SharedPublicPage.FETCH);
    pages.release("node-a", KEY);
    assertThat(pages.claim("node-b", KEY).status()).isEqualTo(SharedPublicPage.FETCH);
  }

  @Test
  void expiredReadyPageCanBeClaimedAgain() {
    assertThat(pages.claim("node-a", KEY).status()).isEqualTo(SharedPublicPage.FETCH);
    assertThat(pages.complete("node-a", KEY, PAGE)).isTrue();
    jdbc.update(
        """
        UPDATE shared_public_page
           SET expires_at = clock_timestamp() - interval '1 second'
         WHERE observation_key = ?
        """,
        KEY);
    assertThat(pages.claim("node-b", KEY).status()).isEqualTo(SharedPublicPage.FETCH);
  }

  @Test
  void blankKeyIsRejected() {
    assertThatThrownBy(() -> pages.claim("node-a", " "))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

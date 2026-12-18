package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.repository.SharedPublicPageJdbcRepository;
import com.kholodilin.repogrowth.collection.repository.SharedPublicPageJdbcRepository.PageRow;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Single-flight store for a public search or topic page. Collectors on different processes claim
 * the same observation key; only the claim owner calls GitHub. A ready page is reused for 20
 * minutes so duplicates that land minutes apart still share that one response. Private scopes never
 * enter this table.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class SharedPublicPage {
  public static final String FETCH = "fetch";
  public static final String READY = "ready";
  public static final String WAIT = "wait";
  private static final int MAX_NODE = 128;
  private static final int MAX_KEY = 2_000;
  private static final int MAX_PAGE = 1_000_000;

  private final SharedPublicPageJdbcRepository pages;
  private final TransactionTemplate tx;

  public Claim claim(String node, String key) {
    require(node, key);
    return tx.execute(status -> claimLocked(node, key));
  }

  public boolean complete(String node, String key, String page) {
    require(node, key);
    if (page == null || page.isBlank() || page.length() > MAX_PAGE) {
      throw new IllegalArgumentException("public page payload is empty or too large");
    }
    Boolean stored =
        tx.execute(status -> {
          pages.lock(key);
          return pages.store(node, key, page);
        });
    return Boolean.TRUE.equals(stored);
  }

  public void release(String node, String key) {
    require(node, key);
    tx.executeWithoutResult(status -> {
      pages.lock(key);
      pages.release(node, key);
    });
  }

  private Claim claimLocked(String node, String key) {
    pages.lock(key);
    pages.deleteExpired(key);
    if (pages.insertClaim(node, key)) {
      return Claim.fetch();
    }
    PageRow row = pages.find(key).orElseThrow();
    if (reusable(row)) {
      return Claim.ready(row.payload());
    }
    if (node.equals(row.ownerNode()) && row.claimLive()) {
      return Claim.fetch();
    }
    return Claim.wait(row.claimUntil());
  }

  private static boolean reusable(PageRow row) {
    return "ready".equals(row.state())
        && row.pageLive()
        && row.payload() != null
        && !row.payload().isBlank();
  }

  private static void require(String node, String key) {
    if (node == null || node.isBlank() || node.length() > MAX_NODE) {
      throw new IllegalArgumentException("collector node is required");
    }
    if (key == null || key.isBlank() || key.length() > MAX_KEY) {
      throw new IllegalArgumentException("public observation key is required");
    }
  }

  public record Claim(String status, String page, Instant retryAt) {
    public static Claim fetch() {
      return new Claim(FETCH, null, null);
    }

    public static Claim ready(String page) {
      return new Claim(READY, page, null);
    }

    public static Claim wait(Instant retryAt) {
      return new Claim(WAIT, null, retryAt);
    }
  }
}

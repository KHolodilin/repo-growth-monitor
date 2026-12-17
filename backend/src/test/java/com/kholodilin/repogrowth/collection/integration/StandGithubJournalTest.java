package com.kholodilin.repogrowth.collection.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

class StandGithubJournalTest {

  @Test
  void banCountsOnlyRequestsAfterTheAnnouncement() throws Exception {
    StandGithubJournal journal = StandGithubJournal.start(0);
    try {
      HttpClient client = HttpClient.newHttpClient();
      String base = "http://127.0.0.1:" + journal.port();
      client.send(get(base + "/repos/o/r1"), HttpResponse.BodyHandlers.discarding());
      client.send(
          post(base + "/__control?mode=ban-search"), HttpResponse.BodyHandlers.discarding());
      client.send(get(base + "/search/repositories?q=a"), HttpResponse.BodyHandlers.discarding());
      client.send(get(base + "/search/repositories?q=b"), HttpResponse.BodyHandlers.discarding());
      assertThat(journal.searchCount()).isEqualTo(2);
      assertThat(journal.searchBanViolations()).isEqualTo(1);
    } finally {
      journal.stop();
    }
  }

  private static HttpRequest get(String url) {
    return HttpRequest.newBuilder(URI.create(url)).GET().build();
  }

  private static HttpRequest post(String url) {
    return HttpRequest.newBuilder(URI.create(url))
        .POST(HttpRequest.BodyPublishers.noBody())
        .build();
  }
}

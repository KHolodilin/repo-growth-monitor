package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/** HTTP claim/complete/release against the RGM public-page store. */
final class HttpPublicPageTransport implements PublicPageTransport {
  private final CredentialSettings settings;
  private final RestClient client;

  HttpPublicPageTransport(CredentialSettings settings, RestClient client) {
    this.settings = Objects.requireNonNull(settings, "settings");
    this.client = Objects.requireNonNull(client, "client");
  }

  @Override
  public PublicPageClaim claim(String origin, String key) {
    return post(origin, "claim", new KeyBody(key), PublicPageClaim.class);
  }

  @Override
  public void complete(String origin, String key, String page) {
    post(origin, "complete", new StoreBody(key, page), Void.class);
  }

  @Override
  public void release(String origin, String key) {
    post(origin, "release", new KeyBody(key), Void.class);
  }

  private <T> T post(String origin, String action, Object body, Class<T> type) {
    CredentialSettings.Origin authority = authority(origin);
    return client
        .post()
        .uri(endpoint(authority) + "/internal/v1/public-pages/" + action)
        .headers(h -> h.setBearerAuth(authority.serviceToken()))
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange((request, response) -> {
          if (!response.getStatusCode().is2xxSuccessful()) {
            throw new CredentialUnavailableException();
          }
          return type == Void.class ? null : response.bodyTo(type);
        });
  }

  private CredentialSettings.Origin authority(String origin) {
    return settings.origins().stream()
        .filter(candidate -> candidate.origin().equals(origin))
        .findFirst()
        .orElseThrow(CredentialUnavailableException::new);
  }

  private static String endpoint(CredentialSettings.Origin authority) {
    return authority.endpoint().toString().replaceAll("/+$", "");
  }

  record KeyBody(String key) {}

  record StoreBody(String key, String page) {}
}

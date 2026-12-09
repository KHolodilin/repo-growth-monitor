package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.util.HttpClients;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Only configured HTTPS authorities are used. Response/exception bodies must not escape this
 * boundary.
 */
@Component
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
public final class HttpCredentialResolver implements CredentialResolver {
  private final CredentialSettings settings;
  private final RestClient client;

  @Autowired
  public HttpCredentialResolver(CredentialSettings settings) {
    this(settings, restClient(Objects.requireNonNull(settings, "settings")));
  }

  public HttpCredentialResolver(CredentialSettings settings, RestClient client) {
    this.settings = Objects.requireNonNull(settings, "settings");
    this.client = Objects.requireNonNull(client, "client");
  }

  public static RestClient restClient(CredentialSettings settings) {
    return HttpClients.noRedirect(settings.connectTimeout(), settings.readTimeout());
  }

  @Override
  public CredentialLease resolve(String origin, CredentialRequest request) {
    var authority =
        settings.origins().stream()
            .filter(o -> o.origin().equals(origin))
            .findFirst()
            .orElseThrow(CredentialUnavailableException::new);
    try {
      return client
          .post()
          .uri(
              authority.endpoint().toString().replaceAll("/+$", "")
                  + "/internal/v1/credentials/resolve")
          .headers(h -> h.setBearerAuth(authority.serviceToken()))
          .contentType(MediaType.APPLICATION_JSON)
          .body(request)
          .exchange((sent, response) -> {
            if (response.getStatusCode().value() != HttpStatus.OK.value())
              throw new CredentialUnavailableException();
            var lease = response.bodyTo(CredentialLease.class);
            if (lease == null) throw new CredentialUnavailableException();
            return lease;
          });
    } catch (RuntimeException error) {
      throw new CredentialUnavailableException();
    }
  }
}

package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Only configured HTTPS authorities are used. Response/exception bodies must not escape this
 * boundary.
 */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
public final class HttpCredentialResolver implements CredentialResolver {
  private final CredentialSettings settings;

  @Qualifier(CollectorRestClientConfiguration.CREDENTIAL_REST_CLIENT)
  private final RestClient client;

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
            int status = response.getStatusCode().value();
            if (status == HttpStatus.FORBIDDEN.value()
                || status == HttpStatus.UNAUTHORIZED.value()) {
              throw new BindingMissingException();
            }
            if (status != HttpStatus.OK.value()) throw new CredentialUnavailableException();
            var lease = response.bodyTo(CredentialLease.class);
            if (lease == null) throw new CredentialUnavailableException();
            return lease;
          });
    } catch (BindingMissingException missing) {
      throw missing;
    } catch (RuntimeException error) {
      throw new CredentialUnavailableException();
    }
  }
}

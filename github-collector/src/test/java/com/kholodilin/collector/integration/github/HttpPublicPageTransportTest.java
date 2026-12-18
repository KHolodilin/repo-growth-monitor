package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.kholodilin.collector.integration.github.PublicPageTransport.PublicPageClaim;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpPublicPageTransportTest {
  private MockRestServiceServer server;
  private HttpPublicPageTransport transport;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl("https://rgm.example");
    server = MockRestServiceServer.bindTo(builder).build();
    CredentialSettings settings =
        new CredentialSettings(
            Duration.ofHours(1),
            10,
            10,
            Duration.ofSeconds(1),
            Duration.ofSeconds(1),
            Duration.ofSeconds(1),
            List.of(
                new CredentialSettings.Origin(
                    "rgm", URI.create("https://rgm.example/"), "service-token-0123456789")));
    transport = new HttpPublicPageTransport(settings, builder.build());
  }

  @Test
  void claimPostsBearerJsonAndReturnsBody() {
    server
        .expect(requestTo("https://rgm.example/internal/v1/public-pages/claim"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer service-token-0123456789"))
        .andRespond(
            withSuccess(
                "{\"status\":\"fetch\",\"page\":null,\"retryAt\":null}",
                MediaType.APPLICATION_JSON));

    PublicPageClaim claim = transport.claim("rgm", "s-1");

    assertThat(claim.status()).isEqualTo("fetch");
    server.verify();
  }

  @Test
  void completeAndReleasePostWithoutBody() {
    server
        .expect(requestTo("https://rgm.example/internal/v1/public-pages/complete"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess());
    server
        .expect(requestTo("https://rgm.example/internal/v1/public-pages/release"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess());

    transport.complete("rgm", "s-1", "{\"totalCount\":1}");
    transport.release("rgm", "s-1");
    server.verify();
  }

  @Test
  void unknownOriginAndNon2xxAreUnavailable() {
    assertThatThrownBy(() -> transport.claim("other", "s-1"))
        .isInstanceOf(CredentialUnavailableException.class);

    server
        .expect(requestTo("https://rgm.example/internal/v1/public-pages/claim"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThatThrownBy(() -> transport.claim("rgm", "s-1"))
        .isInstanceOf(CredentialUnavailableException.class);
    server.verify();
  }
}

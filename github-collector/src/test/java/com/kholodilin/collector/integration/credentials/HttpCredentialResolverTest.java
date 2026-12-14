package com.kholodilin.collector.integration.credentials;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.*;

import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;

class HttpCredentialResolverTest {
  private static CredentialSettings settings(URI endpoint, String serviceToken) {
    return new CredentialSettings(
        Duration.ofHours(2),
        100,
        1000,
        Duration.ofSeconds(5),
        Duration.ofSeconds(3),
        Duration.ofSeconds(10),
        List.of(new CredentialSettings.Origin("rgm", endpoint, serviceToken)));
  }

  @Test
  void sendsOnlyToTrustedAuthorityAndNeverFollowsRedirectsOrLeaksResponseBodies() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    AtomicInteger leaks = new AtomicInteger();
    AtomicReference<String> auth = new AtomicReference<>();
    String serviceToken = "separate-service-token-0123456789012";
    var lease =
        new CredentialLease(
            VERSION, "context", "ref", "1", "github-secret", null, Instant.now().plusSeconds(60));
    byte[] json = JsonMapper.builder().build().writeValueAsBytes(lease);
    server.createContext(
        "/internal/v1/credentials/resolve",
        exchange -> {
          auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, json.length);
          exchange.getResponseBody().write(json);
          exchange.close();
        });
    server.createContext(
        "/redirect/internal/v1/credentials/resolve",
        exchange -> {
          exchange.getResponseHeaders().set("Location", "/leak");
          exchange.sendResponseHeaders(307, -1);
          exchange.close();
        });
    server.createContext(
        "/leak",
        exchange -> {
          leaks.incrementAndGet();
          exchange.sendResponseHeaders(200, -1);
          exchange.close();
        });
    server.start();
    try {
      URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
      var request = new CredentialRequest(VERSION, UUID.randomUUID(), UUID.randomUUID());
      var properties = settings(URI.create(endpoint.toString()), serviceToken);
      assertThat(
              new HttpCredentialResolver(
                      properties,
                      com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                          properties.connectTimeout(), properties.readTimeout()))
                  .resolve("rgm", request))
          .isEqualTo(lease);
      assertThat(auth).hasValue("Bearer " + serviceToken);
      var redirect = settings(URI.create(endpoint + "/redirect"), serviceToken);
      assertThatThrownBy(() ->
              new HttpCredentialResolver(
                      redirect,
                      com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                          redirect.connectTimeout(), redirect.readTimeout()))
                  .resolve("rgm", request))
          .isInstanceOf(CredentialUnavailableException.class)
          .hasNoCause()
          .hasMessageNotContaining(serviceToken);
      assertThat(leaks).hasValue(0);
      assertThatThrownBy(() ->
              new HttpCredentialResolver(
                      properties,
                      com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                          properties.connectTimeout(), properties.readTimeout()))
                  .resolve("untrusted", request))
          .isInstanceOf(CredentialUnavailableException.class);
      server.createContext(
          "/denied/internal/v1/credentials/resolve",
          exchange -> {
            exchange.sendResponseHeaders(403, -1);
            exchange.close();
          });
      var denied = settings(URI.create(endpoint + "/denied"), serviceToken);
      assertThatThrownBy(() ->
              new HttpCredentialResolver(
                      denied,
                      com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                          denied.connectTimeout(), denied.readTimeout()))
                  .resolve("rgm", request))
          .isInstanceOf(com.kholodilin.collector.model.BindingMissingException.class)
          .hasMessageContaining("binding number is missing");
      server.createContext(
          "/unauthorized/internal/v1/credentials/resolve",
          exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
          });
      var unauthorized = settings(URI.create(endpoint + "/unauthorized"), serviceToken);
      assertThatThrownBy(() ->
              new HttpCredentialResolver(
                      unauthorized,
                      com.kholodilin.collector.configuration.NoRedirectRestClient.create(
                          unauthorized.connectTimeout(), unauthorized.readTimeout()))
                  .resolve("rgm", request))
          .isInstanceOf(com.kholodilin.collector.model.BindingMissingException.class)
          .hasMessageContaining("binding number is missing");
    } finally {
      server.stop(0);
    }
  }
}

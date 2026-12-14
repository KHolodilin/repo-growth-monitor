package com.kholodilin.collector.configuration;

import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.ExecutionSettings;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Outbound {@link RestClient} beans: bounded connect/read timeouts and never follow redirects.
 * Callers inject a named bean; there is no static HTTP util.
 */
@Configuration(proxyBeanMethods = false)
public class CollectorRestClientConfiguration {
  public static final String CREDENTIAL_REST_CLIENT = "collectorCredentialRestClient";
  public static final String GITHUB_API_REST_CLIENT = "collectorGitHubApiRestClient";

  @Bean(name = CREDENTIAL_REST_CLIENT)
  @ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
  RestClient collectorCredentialRestClient(CredentialSettings settings) {
    return noRedirect(settings.connectTimeout(), settings.readTimeout());
  }

  @Bean(name = GITHUB_API_REST_CLIENT)
  @ConditionalOnProperty(
      name = {
        "collector.execution.enabled",
        "collector.runtime.enabled",
        "collector.credentials.enabled"
      },
      havingValue = "true")
  RestClient collectorGitHubApiRestClient(ExecutionSettings settings) {
    return noRedirect(settings.requestTimeout(), settings.requestTimeout());
  }

  private RestClient noRedirect(Duration connectTimeout, Duration readTimeout) {
    var factory =
        new SimpleClientHttpRequestFactory() {
          @Override
          protected void prepareConnection(HttpURLConnection connection, String method)
              throws IOException {
            super.prepareConnection(connection, method);
            connection.setInstanceFollowRedirects(false);
          }
        };
    factory.setConnectTimeout(connectTimeout);
    factory.setReadTimeout(readTimeout);
    return RestClient.builder().requestFactory(factory).build();
  }
}

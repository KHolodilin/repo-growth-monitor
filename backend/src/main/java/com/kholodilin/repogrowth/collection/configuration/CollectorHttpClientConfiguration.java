package com.kholodilin.repogrowth.collection.configuration;

import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Outbound collector HTTP clients: connect/read timeouts and redirects disabled. Working components
 * inject named beans instead of building RestClient themselves.
 */
@Configuration(proxyBeanMethods = false)
public class CollectorHttpClientConfiguration {
  public static final String DISPATCH_REST_CLIENT = "collectorDispatchRestClient";
  public static final String NODE_REST_CLIENT = "collectorNodeRestClient";

  @Bean(name = DISPATCH_REST_CLIENT)
  @ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
  RestClient collectorDispatchRestClient(OrchestrationSettings settings) {
    return noRedirect(settings.connectTimeout(), settings.readTimeout());
  }

  @Bean(name = NODE_REST_CLIENT)
  @ConditionalOnProperty(name = "rgm.orchestration.recovery.enabled", havingValue = "true")
  RestClient collectorNodeRestClient(OrchestrationSettings settings) {
    return noRedirect(settings.connectTimeout(), settings.readTimeout());
  }

  public static RestClient noRedirect(Duration connectTimeout, Duration readTimeout) {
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

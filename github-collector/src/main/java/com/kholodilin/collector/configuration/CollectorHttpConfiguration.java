package com.kholodilin.collector.configuration;

import com.kholodilin.collector.controller.CollectorJobController;
import com.kholodilin.collector.controller.CollectorRecoveryController;
import com.kholodilin.collector.controller.CredentialInvalidationController;
import com.kholodilin.collector.security.CollectorMdcFilter;
import com.kholodilin.collector.security.CollectorServiceAuthentication;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(
    name = {"collector.runtime.enabled", "collector.http.enabled"},
    havingValue = "true")
@EnableConfigurationProperties(CollectorHttpProperties.class)
@Import({CollectorJobController.class, CollectorRecoveryController.class})
public class CollectorHttpConfiguration {
  @Bean
  @Order(0)
  SecurityFilterChain collectorServiceChain(
      HttpSecurity http, CollectorHttpProperties properties, JsonMapper json) throws Exception {
    return http.securityMatcher("/internal/v1/**")
        .csrf(c -> c.disable())
        .requestCache(c -> c.disable())
        .formLogin(c -> c.disable())
        .httpBasic(c -> c.disable())
        .logout(c -> c.disable())
        .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .securityContext(c -> c.securityContextRepository(new NullSecurityContextRepository()))
        .authorizeHttpRequests(c -> c.anyRequest().authenticated())
        .addFilterBefore(new CollectorMdcFilter(), AnonymousAuthenticationFilter.class)
        .addFilterBefore(
            new CollectorServiceAuthentication(properties.toSettings(), json),
            AnonymousAuthenticationFilter.class)
        .build();
  }

  /**
   * Standalone default: only {@code /internal/v1/**}. Opt out with {@code
   * collector.http.deny-other-routes=false} when collector HTTP is embedded beside the product UI.
   */
  /**
   * Load stands probe {@code /actuator/**} on the management port. Production leaves this off, so
   * the deny chain still covers actuator.
   */
  @Bean
  @Order(-1)
  @ConditionalOnProperty(name = "collector.http.permit-actuator", havingValue = "true")
  SecurityFilterChain collectorActuator(HttpSecurity http) throws Exception {
    return http.securityMatcher("/actuator/**")
        .csrf(csrf -> csrf.disable())
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
        .build();
  }

  @Bean
  @Order(1)
  @ConditionalOnProperty(
      name = "collector.http.deny-other-routes",
      havingValue = "true",
      matchIfMissing = true)
  SecurityFilterChain collectorDenyOtherRoutes(HttpSecurity http) throws Exception {
    return http.csrf(c -> c.disable())
        .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(c -> c.anyRequest().denyAll())
        .build();
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
  @Import(CredentialInvalidationController.class)
  static class InvalidationHttp {}
}

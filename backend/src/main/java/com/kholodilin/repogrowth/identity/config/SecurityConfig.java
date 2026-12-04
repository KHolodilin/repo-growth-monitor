package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.security.AbsoluteSessionTimeoutFilter;
import com.kholodilin.repogrowth.identity.security.AdminAuthorizationManager;
import com.kholodilin.repogrowth.identity.security.AuthJsonHandlers;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.security.MockAuthenticationProvider;
import com.kholodilin.repogrowth.identity.security.MockLoginSuccessHandler;
import com.kholodilin.repogrowth.identity.security.OidcLoginSuccessHandler;
import com.kholodilin.repogrowth.identity.security.PublishedRepositoryReadFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableWebSecurity
@Profile("!cli")
public class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      AuthProvider provider,
      AuthProperties properties,
      AuthSettings authSettings,
      AdminAuthorizationManager adminAuthorizationManager,
      AuthJsonHandlers authJsonHandlers,
      MockAuthenticationProvider mockAuthenticationProvider,
      MockLoginSuccessHandler mockLoginSuccessHandler,
      OidcLoginSuccessHandler oidcLoginSuccessHandler,
      Clock clock,
      ClientRegistrationRepository clientRegistrationRepository,
      PublishedRepositoryReadFilter publishedRepositoryReadFilter)
      throws Exception {
    CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
    csrfRepository.setCookiePath("/");
    // null attribute name forces the token to load on every request so the SPA can read
    // the XSRF-TOKEN cookie before the first admin POST (preview/save).
    CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
    csrfHandler.setCsrfRequestAttributeName(null);

    http.csrf(csrf ->
            csrf.csrfTokenRepository(csrfRepository)
                .csrfTokenRequestHandler(csrfHandler)
                .ignoringRequestMatchers("/mock/github/**"))
        .sessionManagement(
            session -> session.sessionFixation(fixation -> fixation.migrateSession()))
        .exceptionHandling(ex ->
            ex.authenticationEntryPoint(authJsonHandlers).accessDeniedHandler(authJsonHandlers))
        .logout(logout ->
            logout
                .logoutRequestMatcher(
                    PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/logout"))
                .logoutSuccessUrl("/")
                .deleteCookies("JSESSIONID", "XSRF-TOKEN")
                .invalidateHttpSession(true)
                .clearAuthentication(true))
        .authorizeHttpRequests(auth -> {
          if (properties.production()) {
            auth.requestMatchers(
                    "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                .denyAll();
          }
          auth.requestMatchers("/actuator", "/actuator/**")
              .denyAll()
              .requestMatchers(
                  "/error",
                  "/login",
                  "/oauth2/**",
                  "/login/oauth2/**",
                  "/mock/github/**",
                  "/assets/**",
                  "/favicon.ico",
                  "/vite.svg")
              .permitAll()
              // Published repository reads reuse admin GET handlers; fence is
              // PublishedRepositoryReadFilter.
              .requestMatchers(HttpMethod.GET, "/api/v1/admin/repositories/*")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/api/v1/admin/repositories/*/**")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/api/v1/admin/search-queries/*")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/api/v1/admin/search-queries/*/**")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/api/v1/admin/topic-watches/*")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/api/v1/admin/topic-watches/*/**")
              .permitAll()
              // SPA shells for owner admin pages — permit HTML so guests get login chrome, not
              // raw FORBIDDEN JSON. APIs stay authenticated; page CTAs handle missing tokens.
              .requestMatchers(
                  HttpMethod.GET,
                  "/admin/github-access",
                  "/admin/owners/*/github-access",
                  "/admin/owners/*/github-access/**",
                  "/admin/owners/*/repositories",
                  "/admin/owners/*/repositories/**",
                  "/admin/owners/*/badges",
                  "/admin/owners/*/badges/**",
                  "/me",
                  "/me/**")
              .permitAll()
              .requestMatchers(
                  "/api/v1/admin/owners/*/github-access",
                  "/api/v1/admin/owners/*/github-access/**",
                  "/api/v1/me/admin-owners",
                  "/api/v1/me/github-access",
                  "/api/v1/me/github-access/**",
                  "/api/v1/me/repositories",
                  "/api/v1/me/repositories/**",
                  "/api/v1/me/dashboard",
                  "/api/v1/me/portfolio")
              .authenticated()
              .requestMatchers("/admin", "/admin/**", "/api/v1/admin/**")
              .access(adminAuthorizationManager)
              .requestMatchers(HttpMethod.GET, "/api/v1/me")
              .permitAll()
              // Durable orchestration status is authenticated (not the anonymous public surface).
              .requestMatchers(
                  HttpMethod.GET,
                  "/api/v1/collection-requests/**",
                  "/api/v1/collection-runs/**")
              .authenticated()
              // Public Top repos HTML widget (iframe embed) — never require a session.
              .requestMatchers(HttpMethod.GET, "/api/v1/badges/*/widget.html")
              .permitAll()
              .requestMatchers(HttpMethod.HEAD, "/api/v1/badges/*/widget.html")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/api/v1/**")
              .permitAll()
              .requestMatchers(HttpMethod.HEAD, "/api/v1/**")
              .permitAll()
              .requestMatchers(HttpMethod.GET, "/go/**")
              .permitAll()
              .requestMatchers(HttpMethod.HEAD, "/go/**")
              .permitAll()
              .requestMatchers(HttpMethod.OPTIONS, "/**")
              .permitAll()
              .requestMatchers(HttpMethod.POST, "/api/v1/**")
              .access(adminAuthorizationManager)
              .requestMatchers(HttpMethod.PUT, "/api/v1/**")
              .access(adminAuthorizationManager)
              .requestMatchers(HttpMethod.PATCH, "/api/v1/**")
              .access(adminAuthorizationManager)
              .requestMatchers(HttpMethod.DELETE, "/api/v1/**")
              .access(adminAuthorizationManager)
              .anyRequest()
              .permitAll();
        })
        .addFilterBefore(
            new AbsoluteSessionTimeoutFilter(authSettings, clock),
            UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(publishedRepositoryReadFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterAfter(csrfCookieFilter(), UsernamePasswordAuthenticationFilter.class);

    if (provider == AuthProvider.MOCK) {
      http.authenticationProvider(mockAuthenticationProvider);
      http.formLogin(form ->
          form.loginPage("/login")
              .loginProcessingUrl("/login")
              .successHandler(mockLoginSuccessHandler)
              .failureUrl("/login?error")
              .permitAll());
      http.oauth2Login(oauth -> oauth.disable());
    } else {
      OAuth2AuthorizationRequestResolver resolver = pkceResolver(clientRegistrationRepository);
      http.oauth2Login(oauth ->
          oauth
              .loginPage("/login")
              .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(resolver))
              .successHandler(oidcLoginSuccessHandler));
      http.formLogin(form -> form.disable());
    }

    // Keep default security headers; disable X-Frame-Options so Top repos HTML widgets can iframe.
    http.headers(headers -> headers.frameOptions(frame -> frame.disable()));
    return http.build();
  }

  @Bean
  AuthenticationManager authenticationManager(
      MockAuthenticationProvider mockAuthenticationProvider) {
    return new ProviderManager(List.of(mockAuthenticationProvider));
  }

  /**
   * Present when AUTH_PROVIDER=mock so SecurityFilterChain injection succeeds without OIDC beans.
   */
  @Bean
  @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean(
      ClientRegistrationRepository.class)
  ClientRegistrationRepository emptyClientRegistrationRepository() {
    return registrationId -> null;
  }

  private static OAuth2AuthorizationRequestResolver pkceResolver(
      ClientRegistrationRepository repository) {
    DefaultOAuth2AuthorizationRequestResolver resolver =
        new DefaultOAuth2AuthorizationRequestResolver(repository, "/oauth2/authorization");
    resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
    return resolver;
  }

  /** Forces the CSRF cookie to be written so the SPA can send X-XSRF-TOKEN. */
  private static OncePerRequestFilter csrfCookieFilter() {
    return new OncePerRequestFilter() {
      @Override
      protected void doFilterInternal(
          HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
          throws ServletException, IOException {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (token != null) {
          token.getToken();
        }
        filterChain.doFilter(request, response);
      }
    };
  }
}

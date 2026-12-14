package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.GitHubOAuthMode;
import com.kholodilin.repogrowth.identity.model.GitHubOAuthRuntime;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService.AuthorizeOutcome;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService.TokenError;
import com.kholodilin.repogrowth.identity.service.GitHubOAuthEmulatorService.TokenOutcome;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GitHubOAuthEmulatorServiceTest {
  private static final String REDIRECT = "http://localhost:8080/login/oauth2/code/github";
  private static final String VERIFIER = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";

  private MockUserCatalog catalog;
  private GitHubOAuthCodeStore codes;
  private GitHubOAuthAccessTokenStore tokens;
  private GitHubOAuthEmulatorService service;

  @BeforeEach
  void setUp() {
    catalog = mock(MockUserCatalog.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    codes = new GitHubOAuthCodeStore(clock, Duration.ofMinutes(10));
    tokens = new GitHubOAuthAccessTokenStore();
    service =
        new GitHubOAuthEmulatorService(
            new GitHubOAuthRuntime(GitHubOAuthMode.MOCK, "rgm-client", "rgm-secret", REDIRECT),
            catalog,
            codes,
            tokens);
    when(catalog.find("admin"))
        .thenReturn(
            Optional.of(
                new MockUserDefinition(
                    "admin", "admin", " ", true, 99L, " ", null)));
    when(catalog.find("disabled"))
        .thenReturn(
            Optional.of(new MockUserDefinition("disabled", "x", "Off", false, 1L, "off", null)));
  }

  @Test
  void authorizeCoversValidationCancelCredentialsAndBlankProfileFallbacks() {
    assertThat(
            service.submitAuthorize(
                "other", REDIRECT, "state", "code", null, null, "admin", "admin", null))
        .isInstanceOf(AuthorizeOutcome.InvalidRequest.class);
    assertThat(
            service.submitAuthorize(
                "rgm-client", REDIRECT, "state", "code", null, null, "admin", "admin", "1"))
        .isEqualTo(new AuthorizeOutcome.Denied());
    assertThat(
            service.submitAuthorize(
                "rgm-client", REDIRECT, "state", "code", null, null, null, null, null))
        .isInstanceOf(AuthorizeOutcome.BadCredentials.class);
    assertThat(
            service.submitAuthorize(
                "rgm-client", REDIRECT, "state", "code", null, null, "disabled", "x", null))
        .isInstanceOf(AuthorizeOutcome.BadCredentials.class);
    AuthorizeOutcome issued =
        service.submitAuthorize(
            "rgm-client",
            REDIRECT,
            "state",
            "code",
            challenge(VERIFIER),
            "S256",
            " admin ",
            "admin",
            null);
    assertThat(issued).isInstanceOf(AuthorizeOutcome.CodeIssued.class);
  }

  @Test
  void tokenExchangeCoversClientCodeRedirectAndPkceFailures() {
    assertThat(service.exchangeToken("bad", "rgm-secret", "code", REDIRECT, VERIFIER))
        .isEqualTo(new TokenOutcome.Rejected(TokenError.INCORRECT_CLIENT_CREDENTIALS));
    assertThat(service.exchangeToken("rgm-client", "rgm-secret", "missing", REDIRECT, VERIFIER))
        .isEqualTo(new TokenOutcome.Rejected(TokenError.BAD_VERIFICATION_CODE));

    String noPkce =
        ((AuthorizeOutcome.CodeIssued)
                service.submitAuthorize(
                    "rgm-client", REDIRECT, "state", "code", null, null, "admin", "admin", null))
            .code();
    assertThat(service.exchangeToken("rgm-client", "rgm-secret", noPkce, REDIRECT, null))
        .isInstanceOf(TokenOutcome.Issued.class);

    String challenged =
        ((AuthorizeOutcome.CodeIssued)
                service.submitAuthorize(
                    "rgm-client",
                    REDIRECT,
                    "state",
                    "code",
                    challenge(VERIFIER),
                    "S256",
                    "admin",
                    "admin",
                    null))
            .code();
    assertThat(service.exchangeToken("rgm-client", "rgm-secret", challenged, "http://other", VERIFIER))
        .isEqualTo(new TokenOutcome.Rejected(TokenError.REDIRECT_URI_MISMATCH));

    String missingVerifier =
        ((AuthorizeOutcome.CodeIssued)
                service.submitAuthorize(
                    "rgm-client",
                    REDIRECT,
                    "state",
                    "code",
                    challenge(VERIFIER),
                    "S256",
                    "admin",
                    "admin",
                    null))
            .code();
    assertThat(service.exchangeToken("rgm-client", "rgm-secret", missingVerifier, REDIRECT, " "))
        .isEqualTo(new TokenOutcome.Rejected(TokenError.CODE_VERIFIER_REQUIRED));

    String wrongVerifier =
        ((AuthorizeOutcome.CodeIssued)
                service.submitAuthorize(
                    "rgm-client",
                    REDIRECT,
                    "state",
                    "code",
                    challenge(VERIFIER),
                    "S256",
                    "admin",
                    "admin",
                    null))
            .code();
    assertThat(
            service.exchangeToken(
                "rgm-client", "rgm-secret", wrongVerifier, REDIRECT, VERIFIER + "x"))
        .isEqualTo(new TokenOutcome.Rejected(TokenError.PKCE_FAILED));

    String ok =
        ((AuthorizeOutcome.CodeIssued)
                service.submitAuthorize(
                    "rgm-client",
                    REDIRECT,
                    "state",
                    "code",
                    challenge(VERIFIER),
                    "s256",
                    "admin",
                    "admin",
                    null))
            .code();
    assertThat(service.exchangeToken("rgm-client", "rgm-secret", ok, "  ", VERIFIER))
        .isInstanceOf(TokenOutcome.Issued.class);
    assertThat(TokenError.INCORRECT_CLIENT_CREDENTIALS.unauthorized()).isTrue();
    assertThat(TokenError.PKCE_FAILED.error()).isEqualTo("invalid_grant");
    assertThat(TokenError.PKCE_FAILED.description()).contains("PKCE");
  }

  private static String challenge(String verifier) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    } catch (Exception error) {
      throw new IllegalStateException(error);
    }
  }
}

package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.repository.AppUserJdbcRepository;
import com.kholodilin.repogrowth.identity.repository.UserExternalIdentityJdbcRepository;
import com.kholodilin.repogrowth.identity.security.OidcLoginSuccessHandler;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserAccountServiceGitHubLinkTest {

  @Mock AppUserJdbcRepository users;
  @Mock UserExternalIdentityJdbcRepository externalIdentities;

  @Test
  void githubLoginReusesLinkedLegacyUserWithoutInsert() {
    Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);
    UserAccountService service = new UserAccountService(users, externalIdentities, clock);
    AppUser legacy =
        new AppUser(
            42L,
            "mock",
            "admin",
            "Mock Admin",
            true,
            Instant.parse("2026-12-01T00:00:00Z"),
            Instant.parse("2026-11-01T00:00:00Z"),
            Instant.parse("2026-12-01T00:00:00Z"),
            List.of(AppRole.USER, AppRole.ADMIN));
    when(externalIdentities.findUserId(OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER, "99000002"))
        .thenReturn(Optional.of(42L));
    when(users.findById(42L)).thenReturn(Optional.of(legacy));

    AppUser result =
        service.ensureOnLogin(OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER, "99000002", "admin");

    assertThat(result.id()).isEqualTo(42L);
    assertThat(result.isAdmin()).isTrue();
    verify(users, never()).insertUser(anyString(), anyString(), anyString());
    verify(externalIdentities)
        .upsert(
            eq(42L),
            eq(OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER),
            eq("99000002"),
            eq(99000002L),
            eq("admin"));
  }

  @Test
  void unknownGitHubUserCreatesFreshUserAccount() {
    Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);
    UserAccountService service = new UserAccountService(users, externalIdentities, clock);
    when(externalIdentities.findUserId(anyString(), anyString())).thenReturn(Optional.empty());
    when(externalIdentities.findUserIdByGitHubId(anyString(), anyLong()))
        .thenReturn(Optional.empty());
    when(users.findByIssuerAndSub(OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER, "99000099"))
        .thenReturn(Optional.empty());
    AppUser created =
        new AppUser(
            99L,
            OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER,
            "99000099",
            "Mock Newcomer",
            true,
            null,
            Instant.parse("2026-12-03T12:00:00Z"),
            Instant.parse("2026-12-03T12:00:00Z"),
            List.of(AppRole.USER));
    when(users.insertUser(OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER, "99000099", "Mock Newcomer"))
        .thenReturn(created);
    when(users.findById(99L)).thenReturn(Optional.of(created));

    AppUser result =
        service.ensureOnLogin(
            OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER, "99000099", "Mock Newcomer");

    assertThat(result.id()).isEqualTo(99L);
    assertThat(result.isAdmin()).isFalse();
    verify(users).ensureRole(99L, AppRole.USER);
    verify(externalIdentities)
        .upsert(
            eq(99L),
            eq(OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER),
            eq("99000099"),
            eq(99000099L),
            eq("Mock Newcomer"));
  }
}

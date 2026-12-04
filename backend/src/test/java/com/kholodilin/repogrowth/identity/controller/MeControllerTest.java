package com.kholodilin.repogrowth.identity.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.service.AdminOwnerService;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.PersonalCabinetSignals;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class MeControllerTest {

  UserAccountService users;
  AdminOwnerService adminOwners;
  OwnerAdminService ownerAdmins;
  OwnerAccessPolicy ownerAccess;
  ObjectProvider<PersonalCabinetSignals> cabinetSignals;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    users = mock(UserAccountService.class);
    adminOwners = mock(AdminOwnerService.class);
    ownerAdmins = mock(OwnerAdminService.class);
    ownerAccess = mock(OwnerAccessPolicy.class);
    @SuppressWarnings("unchecked")
    ObjectProvider<PersonalCabinetSignals> provider = mock(ObjectProvider.class);
    cabinetSignals = provider;
    when(cabinetSignals.getIfAvailable()).thenReturn(null);
    mockMvc =
        standaloneSetup(
                new MeController(
                    users,
                    AuthProvider.MOCK,
                    adminOwners,
                    ownerAdmins,
                    ownerAccess,
                    cabinetSignals))
            .build();
  }

  @Test
  void anonymousForMissingDisabledOrWrongPrincipal() throws Exception {
    mockMvc
        .perform(get("/api/v1/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false))
        .andExpect(jsonPath("$.loginUrl").value("/login"))
        .andExpect(jsonPath("$.githubAccessConfigured").value(false))
        .andExpect(jsonPath("$.trackedRepositoryCount").value(0));

    var wrong = UsernamePasswordAuthenticationToken.authenticated("x", null, List.of());
    mockMvc
        .perform(get("/api/v1/me").principal(wrong))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false));

    AppUserPrincipal principal = new AppUserPrincipal(9L, "Gone");
    var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());
    when(users.findById(9L)).thenReturn(Optional.empty());
    mockMvc
        .perform(get("/api/v1/me").principal(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false));

    when(users.findById(9L))
        .thenReturn(
            Optional.of(
                new AppUser(
                    9L,
                    "mock",
                    "gone",
                    "Gone",
                    false,
                    null,
                    Instant.now(),
                    Instant.now(),
                    List.of(AppRole.USER))));
    mockMvc
        .perform(get("/api/v1/me").principal(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false));
  }

  @Test
  void authenticatedAdminIncludesMutateAndOwnerLogin() throws Exception {
    AppUser admin =
        new AppUser(
            1L,
            "mock",
            "admin",
            "Admin",
            true,
            Instant.now(),
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER, AppRole.ADMIN));
    when(users.findById(1L)).thenReturn(Optional.of(admin));
    when(adminOwners.ownerLogin()).thenReturn(Optional.of("northstar"));
    AppUserPrincipal principal = new AppUserPrincipal(1L, "Admin");
    var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());

    mockMvc
        .perform(get("/api/v1/me").principal(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(true))
        .andExpect(jsonPath("$.actions[0]").value("MUTATE"))
        .andExpect(jsonPath("$.ownerLogin").value("northstar"))
        .andExpect(jsonPath("$.githubAccessConfigured").value(false))
        .andExpect(jsonPath("$.trackedRepositoryCount").value(0))
        .andExpect(jsonPath("$.loginUrl").value("/login"));
  }

  @Test
  void githubProviderLoginUrlAndCabinetSignals() throws Exception {
    PersonalCabinetSignals cabinet = mock(PersonalCabinetSignals.class);
    when(cabinet.githubAccessConfigured(9L)).thenReturn(true);
    when(cabinet.trackedRepositoryCount(9L)).thenReturn(3);
    when(cabinetSignals.getIfAvailable()).thenReturn(cabinet);

    MockMvc githubMvc =
        standaloneSetup(
                new MeController(
                    users,
                    AuthProvider.GITHUB,
                    adminOwners,
                    ownerAdmins,
                    ownerAccess,
                    cabinetSignals))
            .build();

    AppUser user =
        new AppUser(
            9L,
            "github",
            "1009",
            "Newcomer",
            true,
            Instant.now(),
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER));
    when(users.findById(9L)).thenReturn(Optional.of(user));
    AppUserPrincipal principal = new AppUserPrincipal(9L, "Newcomer");
    var auth = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());

    githubMvc
        .perform(get("/api/v1/me").principal(auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(true))
        .andExpect(jsonPath("$.loginUrl").value("/oauth2/authorization/github"))
        .andExpect(jsonPath("$.githubAccessConfigured").value(true))
        .andExpect(jsonPath("$.trackedRepositoryCount").value(3));
  }
}

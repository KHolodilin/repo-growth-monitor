package com.kholodilin.repogrowth.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.orchestration.nodes[0].key=collector",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://collector.example",
      "rgm.orchestration.nodes[0].enabled=true"
    })
@AutoConfigureMockMvc
class AuthSecurityIT extends AbstractPostgresTest {

  @Autowired MockMvc mockMvc;
  @Autowired UserAccountService users;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;
  @Autowired JdbcClient jdbcClient;
  @Autowired GitHubOwnerJdbcRepository owners;
  @Autowired RepositoryJdbcRepository repositories;

  @BeforeEach
  void syncUsers() {
    catalog.syncMissingUsers();
    seedRepository13();
  }

  private long repositoryId;
  private long ownerId;

  private void seedRepository13() {
    if (repositories.findById(13).isPresent()) {
      repositoryId = 13;
      ownerId = repositories.findById(13).orElseThrow().ownerId();
      grantAdminOwnerAssignment();
      return;
    }
    GitHubOwner owner =
        owners.upsert(
            913L, "auth-it-owner", OwnerType.USER, null, "https://github.com/auth-it-owner");
    ownerId = owner.id();
    Repository repository =
        repositories.upsertKeepingTracking(
            new Repository(
                null,
                91313L,
                owner.id(),
                "auth-it-repo",
                "auth-it-owner/auth-it-repo",
                "auth-it-repo",
                "PUBLIC",
                "main",
                "Java",
                false,
                false,
                0,
                0,
                0,
                0,
                0,
                false,
                Instant.parse("2024-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T00:00:00Z"),
                null,
                null,
                null,
                null,
                null,
                null));
    repositories.markAccountAccessible(repository.id());
    // Force stable id 13 expected by security mutation paths in this IT.
    if (repository.id() != 13L) {
      jdbcClient
          .sql("UPDATE repository SET id = 13 WHERE id = :id")
          .param("id", repository.id())
          .update();
      jdbcClient
          .sql(
              "SELECT setval(pg_get_serial_sequence('repository','id'), GREATEST(13, (SELECT MAX(id) FROM repository)))")
          .query(Long.class)
          .optional();
    }
    repositoryId = 13;
    grantAdminOwnerAssignment();
  }

  private void grantAdminOwnerAssignment() {
    AppUser admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    ownerAdmins.grant(admin.id(), ownerId);
  }

  @Test
  void meIsAnonymousForGuest() throws Exception {
    mockMvc
        .perform(get("/api/v1/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false))
        .andExpect(jsonPath("$.loginUrl").value("/login"));
  }

  @Test
  void guestCannotMutate() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/tracking")
                .with(csrf())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void userCannotMutate() throws Exception {
    AppUser user = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "user").orElseThrow();
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/tracking")
                .with(csrf())
                .with(asPrincipal(user))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void adminCanMutate() throws Exception {
    AppUser admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    assertThat(admin.isAdmin()).isTrue();
    mockMvc
        .perform(
            post("/api/v1/admin/repositories/13/tracking")
                .with(csrf())
                .with(asPrincipal(admin))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}"))
        .andExpect(status().isOk());
  }

  @Test
  void revokeAdminAppliesWithoutRelogin() throws Exception {
    AppUser admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    users.revokeAdmin(admin.id());
    try {
      mockMvc
          .perform(
              post("/api/v1/admin/repositories/13/tracking")
                  .with(csrf())
                  .with(asPrincipal(admin))
                  .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                  .content("{\"enabled\":true}"))
          .andExpect(status().isForbidden());
    } finally {
      users.grantAdmin(admin.id());
    }
  }

  @Test
  void mockLoginSetsSessionAndMe() throws Exception {
    MvcResult login =
        mockMvc
            .perform(
                post("/login").param("username", "admin").param("password", "admin").with(csrf()))
            .andExpect(status().is3xxRedirection())
            .andReturn();
    MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
    mockMvc
        .perform(get("/api/v1/me").session(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(true))
        .andExpect(jsonPath("$.displayName").value("Mock Admin"))
        .andExpect(jsonPath("$.actions[0]").value("MUTATE"));
  }

  @Test
  void systemStatusIsAdminOnly() throws Exception {
    mockMvc.perform(get("/api/v1/admin/system/status")).andExpect(status().isUnauthorized());
  }

  @Test
  void loginPageAndAuthenticatedMe() throws Exception {
    mockMvc.perform(get("/login")).andExpect(status().isOk());
    AppUser admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    mockMvc
        .perform(get("/api/v1/me").with(asPrincipal(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(true))
        .andExpect(jsonPath("$.actions[0]").value("MUTATE"));
    AppUser user = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "user").orElseThrow();
    mockMvc
        .perform(get("/api/v1/me").with(asPrincipal(user)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(true))
        .andExpect(jsonPath("$.actions").isEmpty());
  }

  private static RequestPostProcessor asPrincipal(AppUser user) {
    AppUserPrincipal principal = new AppUserPrincipal(user.id(), user.displayName());
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            principal, null, SecurityAuthorities.from(user)));
  }
}

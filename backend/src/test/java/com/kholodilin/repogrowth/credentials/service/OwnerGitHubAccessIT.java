package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AccessCheckObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.config.NorthstarMockSeed;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=node-a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-a.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=node-a-resolution-service-token-012345"
    })
@AutoConfigureMockMvc
class OwnerGitHubAccessIT extends AbstractPostgresTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired JdbcClient jdbcClient;
  @Autowired JsonMapper json;
  @Autowired UserAccountService users;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;
  @Autowired CredentialVault vault;
  @Autowired OwnerGitHubAccessService accessService;

  long northstarId;
  long orbitId;
  long northstarRepoId;
  AppUser admin;
  AppUser admin2;
  AppUser globalAdminOnly;

  @BeforeEach
  void setup() {
    jdbc.execute(
        """
        TRUNCATE collector_node_health,collection_history_mapping,collector_snapshot_header,
          github_budget_receipt,github_request_permit,github_budget,github_credential_version,
          github_credential,repository_credential,owner_github_access_check,owner_admin,
          collection_request_command,idempotency_records,collector_result_receipt,collector_dispatch,
          collection_attempt,collection_task,collection_request,collector_node RESTART IDENTITY
        """);
    wipeRepositoryData(jdbcClient);
    catalog.syncMissingUsers();
    admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    admin2 = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin2").orElseThrow();
    globalAdminOnly =
        users.ensureMockUser(MockUserCatalog.ISSUER, "global-admin-only", "Global Admin Only");
    users.grantAdmin(globalAdminOnly.id());

    northstarId =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (?,?, 'USER') RETURNING id",
            Long.class,
            NorthstarMockSeed.OWNER_GITHUB_ID,
            NorthstarMockSeed.OWNER_LOGIN);
    orbitId =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (?,?, 'USER') RETURNING id",
            Long.class,
            NorthstarMockSeed.ORBIT_OWNER_GITHUB_ID,
            NorthstarMockSeed.ORBIT_OWNER_LOGIN);
    northstarRepoId =
        jdbc.queryForObject(
            "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (?,?,?,?, 'PUBLIC',true) RETURNING id",
            Long.class,
            91_001L,
            northstarId,
            "pulse-board",
            NorthstarMockSeed.OWNER_LOGIN + "/pulse-board");
    jdbc.queryForObject(
        "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (?,?,?,?, 'PUBLIC',true) RETURNING id",
        Long.class,
        NorthstarMockSeed.ORBIT_REPO_GITHUB_ID_BASE,
        orbitId,
        "beacon",
        NorthstarMockSeed.ORBIT_OWNER_LOGIN + "/beacon");

    ownerAdmins.grant(admin.id(), northstarId);
    ownerAdmins.grant(admin2.id(), orbitId);
  }

  @Test
  void accessMatrixAndLifecycle() throws Exception {
    mvc.perform(get("/api/v1/me/admin-owners").with(user(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].login").value("northstar"))
        .andExpect(jsonPath("$[0].canManageGitHubAccess").value(true));

    mvc.perform(get("/api/v1/admin/owners/orbit/github-access").with(user(admin)))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/admin/owners/northstar/github-access").with(user(globalAdminOnly)))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/admin/owners/orbit/github-access").with(user(admin2)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(false))
        .andExpect(jsonPath("$.credential").doesNotExist());

    mvc.perform(
            post("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"name":"northstar · primary","description":"Traffic","token":"github_pat_northstar_1"}
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.configured").value(true))
        .andExpect(jsonPath("$.credential.name").value("northstar · primary"))
        .andExpect(jsonPath("$.credential.version").value(1))
        .andExpect(
            jsonPath("$.credential")
                .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasKey("token"))));

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM repository_credential WHERE repository_id=?",
                Long.class,
                northstarRepoId))
        .isEqualTo(1L);

    mvc.perform(
            post("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"name":"duplicate","token":"github_pat_northstar_dup"}
                    """))
        .andExpect(status().isConflict());

    mvc.perform(
            put("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"token":"github_pat_northstar_2","expectedVersion":99}
                    """))
        .andExpect(status().isConflict());

    mvc.perform(
            put("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"token":"github_pat_northstar_2","expectedVersion":1}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.credential.version").value(2));

    var check =
        mvc.perform(
                post("/api/v1/admin/owners/northstar/github-access/checks")
                    .with(user(admin))
                    .with(csrf()))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.state").value("PENDING"))
            .andExpect(jsonPath("$.coalesced").value(false))
            .andReturn();
    String checkId =
        json.readTree(check.getResponse().getContentAsString()).get("checkId").asText();

    mvc.perform(
            post("/api/v1/admin/owners/northstar/github-access/checks")
                .with(user(admin))
                .with(csrf()))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.checkId").value(checkId))
        .andExpect(jsonPath("$.coalesced").value(true));

    UUID taskPublicId =
        jdbc.queryForObject(
            "SELECT collection_task_id FROM owner_github_access_check WHERE id=?",
            UUID.class,
            UUID.fromString(checkId));
    accessService.applyCheckResult(
        taskPublicId,
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            taskPublicId,
            UUID.randomUUID(),
            TaskType.CHECK_GITHUB_ACCESS,
            null,
            JobState.SUCCEEDED,
            new Snapshot(
                Instant.parse("2026-12-03T12:00:00Z"),
                true,
                Map.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null,
                List.of(),
                null,
                null,
                null,
                null,
                false,
                false,
                false,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                0,
                List.of(),
                new AccessCheckObservation(
                    "SUCCESS",
                    "Last check successful. GitHub accepted the token. Access checks completed.",
                    1,
                    1,
                    true)),
            null));

    mvc.perform(
            get("/api/v1/admin/owners/northstar/github-access/checks/" + checkId).with(user(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("SUCCESS"));

    mvc.perform(
            get("/api/v1/admin/owners/northstar/github-access/checks/" + checkId)
                .with(user(admin2)))
        .andExpect(status().isNotFound());

    long activeBefore =
        jdbc.queryForObject(
            "SELECT count(*) FROM collection_request WHERE state='ACTIVE' AND credential_ref=?",
            Long.class,
            "owner-" + northstarId);
    assertThat(activeBefore).isGreaterThan(0);

    mvc.perform(
            delete("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/admin/owners/northstar/github-access").with(user(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(false));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM repository_credential WHERE repository_id=?",
                Long.class,
                northstarRepoId))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM collection_request WHERE state='ACTIVE' AND credential_ref=?",
                Long.class,
                "owner-" + northstarId))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM owner_github_access_check WHERE owner_id=?",
                Long.class,
                northstarId))
        .isGreaterThan(0);

    mvc.perform(
            delete("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf()))
        .andExpect(status().isNoContent());
  }

  @Test
  void attachExistingRefMigratesProvenOwnership() {
    vault.rotate("mock-github", "mock-token-value", null);
    var linked =
        vault.attachOwnerToExistingRef(
            northstarId, "mock-github", "northstar · mock", "linked", admin.id());
    assertThat(linked.ref()).isEqualTo("mock-github");
    assertThat(linked.ownerId()).isEqualTo(northstarId);
    assertThatThrownBy(() ->
            vault.putOwnerToken(northstarId, "other", null, "github_pat_other", null, admin.id()))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void admin2DeleteDoesNotClearAdmin1OtherOwnerToken() throws Exception {
    mvc.perform(
            post("/api/v1/admin/owners/northstar/github-access/token")
                .with(user(admin))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"token":"github_pat_admin1_northstar"}
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.configured").value(true))
        .andExpect(jsonPath("$.credential.version").value(1));

    mvc.perform(
            post("/api/v1/admin/owners/orbit/github-access/token")
                .with(user(admin2))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"token":"github_pat_admin2_orbit"}
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.configured").value(true));

    mvc.perform(
            delete("/api/v1/admin/owners/orbit/github-access/token")
                .with(user(admin2))
                .with(csrf()))
        .andExpect(status().isNoContent());

    mvc.perform(get("/api/v1/admin/owners/orbit/github-access").with(user(admin2)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(false));

    mvc.perform(get("/api/v1/admin/owners/northstar/github-access").with(user(admin)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(true))
        .andExpect(jsonPath("$.credential.version").value(1));

    assertThat(vault.findActiveOwnerCredential(northstarId)).isPresent();
    assertThat(vault.findActiveOwnerCredential(orbitId)).isEmpty();
  }

  private static RequestPostProcessor user(AppUser user) {
    AppUserPrincipal principal = new AppUserPrincipal(user.id(), user.displayName());
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            principal, null, SecurityAuthorities.from(user)));
  }
}

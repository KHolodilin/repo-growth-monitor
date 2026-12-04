package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Collect/dispatch must enqueue only repositories under the caller's manageable owners
 * (northstar+quasar) and never foreign seeded owners (atlas).
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.orchestration.nodes[0].key=collector",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://collector.example",
      "rgm.orchestration.nodes[0].enabled=true"
    })
@AutoConfigureMockMvc
class CollectOwnerScopeIT extends AbstractPostgresTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired JdbcClient jdbcClient;
  @Autowired UserAccountService users;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;

  long northstarOwnerId;
  long quasarOwnerId;
  long atlasOwnerId;
  long northstarRepoId;
  long quasarRepoId;
  long atlasRepoId;
  AppUser admin;

  @BeforeEach
  void seed() {
    jdbc.execute(
        "TRUNCATE collection_history_mapping,collector_snapshot_header,idempotency_records,collection_request_command,collector_result_receipt,collector_dispatch,collection_attempt,collection_task,collection_request,collector_node RESTART IDENTITY");
    wipeRepositoryData(jdbcClient);
    catalog.syncMissingUsers();
    admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();

    northstarOwnerId = insertOwner(501, "northstar");
    quasarOwnerId = insertOwner(502, "quasar");
    atlasOwnerId = insertOwner(599, "atlas");
    northstarRepoId = insertRepo(601, northstarOwnerId, "northstar", "pulse");
    quasarRepoId = insertRepo(602, quasarOwnerId, "quasar", "beacon");
    atlasRepoId = insertRepo(699, atlasOwnerId, "atlas", "seed-fixture");

    ownerAdmins.grant(admin.id(), northstarOwnerId);
    ownerAdmins.grant(admin.id(), quasarOwnerId);
  }

  @Test
  void collectEnqueuesOnlyManageableOwnersNeverForeignSeededOwners() throws Exception {
    mvc.perform(
            post(manualUrl(northstarRepoId))
                .with(asAdmin())
                .with(csrf())
                .header("Idempotency-Key", "northstar-collect"))
        .andExpect(status().isCreated());
    mvc.perform(
            post(manualUrl(quasarRepoId))
                .with(asAdmin())
                .with(csrf())
                .header("Idempotency-Key", "quasar-collect"))
        .andExpect(status().isCreated());
    mvc.perform(
            post(manualUrl(atlasRepoId))
                .with(asAdmin())
                .with(csrf())
                .header("Idempotency-Key", "atlas-collect"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    assertThat(requestCountForRepo(northstarRepoId)).isEqualTo(1);
    assertThat(requestCountForRepo(quasarRepoId)).isEqualTo(1);
    assertThat(requestCountForRepo(atlasRepoId)).isZero();
    assertThat(taskCountForRepo(atlasRepoId)).isZero();

    mvc.perform(get("/api/v1/collection-status").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositories.length()").value(2))
        .andExpect(jsonPath("$.repositories[?(@.fullName=='northstar/pulse')]").exists())
        .andExpect(jsonPath("$.repositories[?(@.fullName=='quasar/beacon')]").exists())
        .andExpect(jsonPath("$.repositories[?(@.fullName=='atlas/seed-fixture')]").doesNotExist());
  }

  private long insertOwner(long githubId, String login) {
    return jdbc.queryForObject(
        "INSERT INTO github_owner(github_id,login,owner_type) VALUES (? ,?,'USER') RETURNING id",
        Long.class,
        githubId,
        login);
  }

  private long insertRepo(long githubId, long ownerId, String ownerLogin, String name) {
    return jdbc.queryForObject(
        "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (?,?,?,?,'PUBLIC',true) RETURNING id",
        Long.class,
        githubId,
        ownerId,
        name,
        ownerLogin + "/" + name);
  }

  private String manualUrl(long repositoryId) {
    return "/api/v1/repositories/" + repositoryId + "/collections";
  }

  private long requestCountForRepo(long repositoryId) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM collection_request WHERE repository_id=?", Long.class, repositoryId);
  }

  private long taskCountForRepo(long repositoryId) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM collection_task WHERE repository_id=?", Long.class, repositoryId);
    return count == null ? 0L : count;
  }

  private RequestPostProcessor asAdmin() {
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            new AppUserPrincipal(admin.id(), admin.displayName()),
            null,
            SecurityAuthorities.from(admin)));
  }
}

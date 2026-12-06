package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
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
  @Autowired PublicationService publication;
  @Autowired Clock clock;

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

  @Test
  void privateCollectionWarningsRequireAnAssignmentBeforeRowsAndAggregatesAreBuilt()
      throws Exception {
    LocalDate today = LocalDate.now(clock);
    long ownRun = failedTraffic(northstarRepoId, today, "own GitHub job error");
    long foreignRun = failedTraffic(atlasRepoId, today, "foreign GitHub job error");
    jdbc.update("UPDATE repository SET visibility_verified_at=now() WHERE id=?", atlasRepoId);
    publication.publish(
        atlasRepoId, new PublicationService.Policy(true, true, true, true, true, true));

    // First-collection aggregates must count only the authorized subset too.
    mvc.perform(get("/api/v1/dashboard").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("FIRST_COLLECTION"))
        .andExpect(jsonPath("$.collectionWarning.partialRepositories").value(1));

    jdbc.update(
        "INSERT INTO traffic_daily(repository_id,traffic_date,views) VALUES (?,?,?)",
        atlasRepoId,
        today.minusDays(2),
        41);
    jdbc.update(
        "UPDATE repository SET account_accessible=false,traffic_permission_missing=true WHERE id=?",
        atlasRepoId);
    String dashboard = "/api/v1/dashboard";
    var anonymous =
        mvc.perform(get(dashboard).param("owner", "atlas"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.summary.views.value").value(41))
            .andExpect(jsonPath("$.lastSyncAt").exists())
            .andExpect(jsonPath("$.collectionWarning").doesNotExist())
            .andExpect(jsonPath("$.repositories[0].collectionStatus").doesNotExist())
            .andExpect(jsonPath("$.repositories[0].jobs").isEmpty())
            .andExpect(jsonPath("$.repositories[0].trafficNotice").doesNotExist())
            .andExpect(jsonPath("$.repositories[0].trafficPermissionMissing").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();
    mvc.perform(get(dashboard).param("owner", "atlas").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(content().json(anonymous));

    mvc.perform(get(dashboard).with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.summary.repositories").value(3))
        .andExpect(jsonPath("$.collectionWarning.partialRepositories").value(1))
        .andExpect(
            jsonPath("$.repositories[?(@.id==" + northstarRepoId + ")].trafficNotice.reason")
                .value("COLLECTION_FAILED"))
        .andExpect(jsonPath("$.repositories[?(@.id==" + atlasRepoId + ")].jobs[0]").isEmpty());
    mvc.perform(get(dashboard).param("owner", "northstar").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.collectionWarning.partialRepositories").value(1))
        .andExpect(
            jsonPath("$.repositories[0].jobs[0].errorMessage").value("own GitHub job error"));

    String foreignHistory = "/api/v1/repositories/" + atlasRepoId + "/traffic-history";
    var publicHistory =
        mvc.perform(get(foreignHistory))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.points[0].views").value(41))
            .andExpect(jsonPath("$.lastCollection").doesNotExist())
            .andExpect(jsonPath("$.trafficGap").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();
    mvc.perform(get(foreignHistory).with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(content().json(publicHistory));
    String foreignAbout = "/api/v1/repositories/" + atlasRepoId;
    mvc.perform(get(foreignAbout).with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessible").value(true))
        .andExpect(jsonPath("$.trafficPermissionMissing").value(false));
    mvc.perform(get("/api/v1/repositories/" + northstarRepoId + "/traffic-history").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastCollection.jobs[0].errorMessage").value("own GitHub job error"))
        .andExpect(jsonPath("$.trafficGap.reason").value("COLLECTION_FAILED"));

    mvc.perform(get("/api/v1/collection-status").param("owner", "atlas").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositories").isEmpty())
        .andExpect(jsonPath("$.lastSyncAt").doesNotExist());
    mvc.perform(get("/api/v1/collection-status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.repositories").isEmpty());
    mvc.perform(get("/api/v1/collection-runs/" + foreignRun).with(asAdmin()))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/collection-runs/" + ownRun).with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.jobs[0].errorMessage").value("own GitHub job error"));
  }

  @Test
  void durableTaskStatusRequiresPersistedRepositoryOrCredentialOwnership() throws Exception {
    UUID own = insertStatusRequest(northstarRepoId, null);
    UUID foreign = insertStatusRequest(atlasRepoId, null);
    AppUser user = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "user").orElseThrow();
    // Deliberately use opaque refs: the caller's authority comes from stored ownership.
    jdbc.update(
        "INSERT INTO github_credential(ref,current_version,owner_id) VALUES ('opaque-owner',1,?)",
        quasarOwnerId);
    jdbc.update(
        "INSERT INTO github_credential(ref,current_version,user_id) VALUES ('opaque-user',1,?)",
        user.id());
    UUID ownerDiscovery = insertStatusRequest(null, "opaque-owner");
    UUID userDiscovery = insertStatusRequest(null, "opaque-user");
    String url = "/api/v1/collection-requests/";
    for (UUID id : new UUID[] {own, ownerDiscovery}) {
      mvc.perform(get(url + id).with(asAdmin()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.requestId").value(id.toString()))
          .andExpect(jsonPath("$.tasks").isArray());
    }
    mvc.perform(get(url + userDiscovery).with(asUser(user)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.requestId").value(userDiscovery.toString()));
    mvc.perform(get(url + userDiscovery).with(asAdmin())).andExpect(status().isNotFound());
    mvc.perform(get(url + foreign).with(asAdmin()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mvc.perform(get(url + UUID.randomUUID()).with(asAdmin()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  private UUID insertStatusRequest(Long repositoryId, String credentialRef) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO collection_request(public_id,repository_id,trigger_type,business_date,credential_ref)
        VALUES (?,?,'MANUAL',?,?)
        """,
        id,
        repositoryId,
        LocalDate.now(clock),
        credentialRef);
    return id;
  }

  private long failedTraffic(long repoId, LocalDate today, String reason) {
    long runId =
        jdbc.queryForObject(
            "INSERT INTO collection_run(repository_id,business_date,status,planned_jobs,"
                + "successful_jobs,failed_jobs,completed_at) VALUES (?,?,'PARTIAL',2,1,1,now()) RETURNING id",
            Long.class,
            repoId,
            today);
    jdbc.update(
        "INSERT INTO collection_job(collection_run_id,repository_id,job_type,business_date,status,"
            + "error_message) VALUES (?,?,'TRAFFIC',?,'FAILED',?)",
        runId,
        repoId,
        today,
        reason);
    return runId;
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
    return asUser(admin);
  }

  private static RequestPostProcessor asUser(AppUser user) {
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            new AppUserPrincipal(user.id(), user.displayName()),
            null,
            SecurityAuthorities.from(user)));
  }
}

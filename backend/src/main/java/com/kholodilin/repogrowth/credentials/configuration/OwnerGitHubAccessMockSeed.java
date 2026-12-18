package com.kholodilin.repogrowth.credentials.configuration;

import com.kholodilin.repogrowth.common.config.DemoSeedEnabledCondition;
import com.kholodilin.repogrowth.common.model.DemoUiIds;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * After demo SQL + mock vault seeds: grant owner-admin assignments and link the proven mock vault
 * credential to northstar. Leaves orbit without a token for admin2's empty-state UI path. Admin and
 * admin2 never share an owner — tokens are owner-scoped, so a shared owner would make one admin's
 * Remove clear the other's connection.
 *
 * <p>Waits for the {@code demo-seed} oneshot (SQL) because Liquibase now runs in this process and
 * the oneshot starts after the backend is up. This runner blocks Spring {@code readinessState}
 * (ACCEPTING_TRAFFIC) until the catalog appears — mock Compose must healthcheck {@code liveness}
 * (or another probe that does not wait on ApplicationRunners), not {@code readiness}, or {@code
 * demo-seed} {@code depends_on: service_healthy} deadlocks.
 */
@RequiredArgsConstructor
@Component
@Order(250)
@Conditional(DemoSeedEnabledCondition.class)
@ConditionalOnBean({CredentialVault.class, OwnerAdminService.class, MockUserCatalog.class})
public class OwnerGitHubAccessMockSeed implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(OwnerGitHubAccessMockSeed.class);

  private final CredentialVault vault;
  private final OwnerAdminService ownerAdmins;
  private final MockUserCatalog catalog;

  @Value("${rgm.credentials.default-ref:mock-github}")
  private final String defaultRef;

  @Value("${rgm.mock.github-token:mock-token}")
  private final String mockToken;

  @Value("${rgm.mock.demo-catalog-wait:180s}")
  private final Duration catalogWait;

  @Override
  public void run(ApplicationArguments args) {
    waitForDemoCatalog();
    catalog.syncMissingUsers();
    AppUser admin = catalog.requireSynced("admin");
    AppUser admin2 = catalog.requireSynced("admin2");

    long northstarId =
        ownerAdmins
            .findOwnerIdByLogin(DemoUiIds.OWNER_LOGIN)
            .orElseThrow(() -> new IllegalStateException("northstar owner missing from mock seed"));
    long orbitId =
        ownerAdmins
            .findOwnerIdByLogin(DemoUiIds.ORBIT_OWNER_LOGIN)
            .orElseThrow(() -> new IllegalStateException("orbit owner missing from mock seed"));
    long quasarId =
        ownerAdmins
            .findOwnerIdByLogin(DemoUiIds.QUASAR_OWNER_LOGIN)
            .orElseThrow(() -> new IllegalStateException("quasar owner missing from mock seed"));

    // admin: northstar (token) + quasar (Switch owner). admin2: orbit only (empty token). No shared
    // owners — owner-scoped tokens would otherwise make admin2's Remove clear admin's connection.
    // Revoke first so older volumes that once co-granted orbit heal on restart.
    ownerAdmins.revoke(admin.id(), orbitId);
    ownerAdmins.revoke(admin2.id(), northstarId);
    ownerAdmins.revoke(admin2.id(), quasarId);
    ownerAdmins.grant(admin.id(), northstarId);
    ownerAdmins.grant(admin.id(), quasarId);
    ownerAdmins.grant(admin2.id(), orbitId);

    String ref = defaultRef == null || defaultRef.isBlank() ? "mock-github" : defaultRef;
    if (vault.findActiveOwnerCredential(northstarId).isEmpty()) {
      try {
        vault.attachOwnerToExistingRef(
            northstarId,
            ref,
            "northstar · mock",
            "Seeded mock vault credential linked after proven northstar (demo) ownership",
            admin.id());
        log.info("Linked mock vault credential ref={} to owner={}", ref, DemoUiIds.OWNER_LOGIN);
      } catch (RuntimeException ex) {
        log.warn(
            "Could not link mock vault credential ref={} to northstar: {}", ref, ex.getMessage());
      }
    }
    // Tip 9373e995 stopped minting github:credential:*; mock PATs must carry the proven demo
    // GitHub user or collector permits fail closed as CREDENTIAL_UNAVAILABLE.
    String quota = "github:user:" + DemoUiIds.OWNER_GITHUB_ID;
    try {
      vault.rotate(ref, mockToken, null, quota);
      log.info("Classified mock vault credential ref={} as {}", ref, quota);
    } catch (RuntimeException ex) {
      log.warn("Could not classify mock vault credential ref={}: {}", ref, ex.getMessage());
    }
    log.info(
        "Seeded owner-admin: admin→{}/{} (token on northstar) admin2→{} (no token, exclusive)",
        DemoUiIds.OWNER_LOGIN,
        DemoUiIds.QUASAR_OWNER_LOGIN,
        DemoUiIds.ORBIT_OWNER_LOGIN);
  }

  private void waitForDemoCatalog() {
    Instant deadline = Instant.now().plus(catalogWait);
    while (true) {
      catalog.reload();
      boolean ownersReady =
          ownerAdmins.findOwnerIdByLogin(DemoUiIds.OWNER_LOGIN).isPresent()
              && ownerAdmins.findOwnerIdByLogin(DemoUiIds.ORBIT_OWNER_LOGIN).isPresent()
              && ownerAdmins.findOwnerIdByLogin(DemoUiIds.QUASAR_OWNER_LOGIN).isPresent();
      boolean usersReady = catalog.find("admin").isPresent() && catalog.find("admin2").isPresent();
      if (ownersReady && usersReady) {
        log.info("Demo SQL catalog ready for owner-admin bootstrap");
        return;
      }
      if (!Instant.now().isBefore(deadline)) {
        throw new IllegalStateException(
            "Timed out waiting for demo-seed (northstar/orbit/quasar + mock logins)");
      }
      try {
        Thread.sleep(2000L);
      } catch (InterruptedException ie) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("Interrupted while waiting for demo-seed", ie);
      }
    }
  }
}

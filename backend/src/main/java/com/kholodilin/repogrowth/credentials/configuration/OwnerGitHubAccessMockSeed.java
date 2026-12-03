package com.kholodilin.repogrowth.credentials.configuration;

import com.kholodilin.repogrowth.common.config.NorthstarMockSeed;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * After northstar + mock vault seeds: grant owner-admin assignments and link the proven mock vault
 * credential to northstar. Leaves orbit without a token for admin2's empty-state UI path. Admin and
 * admin2 never share an owner — tokens are owner-scoped, so a shared owner would make one admin's
 * Remove clear the other's connection.
 */
@Component
@Order(250)
@ConditionalOnProperty(name = "rgm.mock.seed-northstar", havingValue = "true")
@ConditionalOnBean({CredentialVault.class, OwnerAdminService.class, MockUserCatalog.class})
public class OwnerGitHubAccessMockSeed implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(OwnerGitHubAccessMockSeed.class);

  private final CredentialVault vault;
  private final OwnerAdminService ownerAdmins;
  private final MockUserCatalog catalog;
  private final String defaultRef;

  public OwnerGitHubAccessMockSeed(
      CredentialVault vault,
      OwnerAdminService ownerAdmins,
      MockUserCatalog catalog,
      @Value("${rgm.credentials.default-ref:mock-github}") String defaultRef) {
    this.vault = vault;
    this.ownerAdmins = ownerAdmins;
    this.catalog = catalog;
    this.defaultRef = defaultRef;
  }

  @Override
  public void run(ApplicationArguments args) {
    catalog.syncMissingUsers();
    AppUser admin = catalog.requireSynced("admin");
    AppUser admin2 = catalog.requireSynced("admin2");

    long northstarId =
        ownerAdmins
            .findOwnerIdByLogin(NorthstarMockSeed.OWNER_LOGIN)
            .orElseThrow(() -> new IllegalStateException("northstar owner missing from mock seed"));
    long orbitId =
        ownerAdmins
            .findOwnerIdByLogin(NorthstarMockSeed.ORBIT_OWNER_LOGIN)
            .orElseThrow(() -> new IllegalStateException("orbit owner missing from mock seed"));
    long quasarId =
        ownerAdmins
            .findOwnerIdByLogin(NorthstarMockSeed.QUASAR_OWNER_LOGIN)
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
            "Seeded mock vault credential linked after proven northstar ownership",
            admin.id());
        log.info(
            "Linked mock vault credential ref={} to owner={}", ref, NorthstarMockSeed.OWNER_LOGIN);
      } catch (RuntimeException ex) {
        log.warn(
            "Could not link mock vault credential ref={} to northstar: {}", ref, ex.getMessage());
      }
    }
    log.info(
        "Seeded owner-admin: admin→{}/{} (token on northstar) admin2→{} (no token, exclusive)",
        NorthstarMockSeed.OWNER_LOGIN,
        NorthstarMockSeed.QUASAR_OWNER_LOGIN,
        NorthstarMockSeed.ORBIT_OWNER_LOGIN);
  }
}

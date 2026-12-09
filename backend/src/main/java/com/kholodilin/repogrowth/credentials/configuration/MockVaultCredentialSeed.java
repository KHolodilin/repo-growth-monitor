package com.kholodilin.repogrowth.credentials.configuration;

import com.kholodilin.repogrowth.common.config.DemoSeedEnabledCondition;
import com.kholodilin.repogrowth.credentials.service.CredentialPresence;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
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
 * Ensures the mock stack has a non-revoked vault credential (same Admin-API contract as {@code
 * deploy/bootstrap-combined-local.py}). WireMock accepts a dummy token; the product only checks
 * vault presence for the MISSING banner.
 */
@Component
@Order(200)
@Conditional(DemoSeedEnabledCondition.class)
@ConditionalOnBean(CredentialVault.class)
public class MockVaultCredentialSeed implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(MockVaultCredentialSeed.class);

  private final CredentialVault vault;
  private final CredentialPresence presence;
  private final String defaultRef;
  private final String token;

  public MockVaultCredentialSeed(
      CredentialVault vault,
      CredentialPresence presence,
      @Value("${rgm.credentials.default-ref:mock-github}") String defaultRef,
      @Value("${rgm.mock.github-token:mock-token}") String token) {
    this.vault = vault;
    this.presence = presence;
    this.defaultRef = defaultRef;
    this.token = token;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (presence.hasActiveCredential()) {
      log.info("Mock vault credential already present; skipping seed");
      return;
    }
    String ref = defaultRef == null || defaultRef.isBlank() ? "mock-github" : defaultRef;
    vault.rotate(ref, token, null);
    log.info("Seeded mock vault credential ref={}", ref);
  }
}

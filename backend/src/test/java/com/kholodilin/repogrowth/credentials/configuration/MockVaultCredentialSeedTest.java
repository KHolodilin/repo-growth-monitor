package com.kholodilin.repogrowth.credentials.configuration;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.model.DemoUiIds;
import com.kholodilin.repogrowth.credentials.service.CredentialPresence;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class MockVaultCredentialSeedTest {

  private static final String NORTHSTAR_QUOTA = "github:user:" + DemoUiIds.OWNER_GITHUB_ID;

  @Test
  void skipsWhenActiveCredentialExists() {
    CredentialVault vault = mock(CredentialVault.class);
    CredentialPresence presence = mock(CredentialPresence.class);
    when(presence.hasActiveCredential()).thenReturn(true);
    MockVaultCredentialSeed seed =
        new MockVaultCredentialSeed(vault, presence, "mock-github", "mock-token");
    seed.run(new DefaultApplicationArguments());
    verify(vault, never())
        .rotate(eq("mock-github"), eq("mock-token"), isNull(), eq(NORTHSTAR_QUOTA));
  }

  @Test
  void seedsDefaultRefWhenBlankAndMissing() {
    CredentialVault vault = mock(CredentialVault.class);
    CredentialPresence presence = mock(CredentialPresence.class);
    when(presence.hasActiveCredential()).thenReturn(false);
    MockVaultCredentialSeed blankRef = new MockVaultCredentialSeed(vault, presence, "  ", "tok");
    blankRef.run(new DefaultApplicationArguments());
    verify(vault).rotate(eq("mock-github"), eq("tok"), isNull(), eq(NORTHSTAR_QUOTA));

    MockVaultCredentialSeed nullRef = new MockVaultCredentialSeed(vault, presence, null, "tok2");
    nullRef.run(new DefaultApplicationArguments());
    verify(vault).rotate(eq("mock-github"), eq("tok2"), isNull(), eq(NORTHSTAR_QUOTA));

    MockVaultCredentialSeed custom =
        new MockVaultCredentialSeed(vault, presence, "custom-ref", "tok3");
    custom.run(new DefaultApplicationArguments());
    verify(vault).rotate(eq("custom-ref"), eq("tok3"), isNull(), eq(NORTHSTAR_QUOTA));
  }
}

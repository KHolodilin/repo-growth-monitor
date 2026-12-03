package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.github.GitHubOAuthMode;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class MockUserSyncRunner implements ApplicationRunner {

  private final AuthProvider provider;
  private final AuthProperties properties;
  private final AuthSettings settings;
  private final MockUserCatalog catalog;

  public MockUserSyncRunner(
      AuthProvider provider,
      AuthProperties properties,
      AuthSettings settings,
      MockUserCatalog catalog) {
    this.provider = provider;
    this.properties = properties;
    this.settings = settings;
    this.catalog = catalog;
  }

  @Override
  public void run(ApplicationArguments args) {
    boolean githubMock =
        provider == AuthProvider.GITHUB
            && properties.github().oauthMode() == GitHubOAuthMode.MOCK
            && !properties.production();
    if (provider == AuthProvider.MOCK || githubMock || settings.mock()) {
      catalog.syncMissingUsers();
    }
  }
}

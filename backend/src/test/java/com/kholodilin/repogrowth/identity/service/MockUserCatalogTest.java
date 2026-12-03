package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

@ExtendWith(MockitoExtension.class)
class MockUserCatalogTest {

  @Mock UserAccountService users;

  @Test
  void loadsUsersAndSkipsSyncWhenNotMock() {
    AuthSettings settings =
        new AuthSettings(
            Duration.ofHours(1), Duration.ofHours(2), null, "classpath:auth/mock-users.yml", false);
    MockUserCatalog catalog = new MockUserCatalog(settings, users, new DefaultResourceLoader());
    assertThat(catalog.find(null)).isEmpty();
    assertThat(catalog.find("admin")).isPresent();
    assertThat(catalog.all()).hasSize(5);
    assertThat(catalog.find("admin").orElseThrow().githubId()).isEqualTo(99_000_002L);
    assertThat(catalog.find("newcomer").orElseThrow().legacyIdentity()).isNull();
    assertThat(catalog.find("newcomer").orElseThrow().githubId()).isEqualTo(99_000_099L);
    catalog.syncMissingUsers();
    verify(users, never())
        .ensureMockUser(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void requireSyncedCreatesUser() {
    AuthSettings settings =
        new AuthSettings(
            Duration.ofHours(8), Duration.ofHours(24), null, "classpath:auth/mock-users.yml", true);
    MockUserCatalog catalog = new MockUserCatalog(settings, users, new DefaultResourceLoader());
    AppUser user =
        new AppUser(
            1L,
            "mock",
            "user",
            "Mock User",
            true,
            null,
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER));
    when(users.ensureMockUser(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(user);
    assertThat(catalog.requireSynced("user")).isEqualTo(user);
    assertThatThrownBy(() -> catalog.requireSynced("missing"))
        .isInstanceOf(IllegalArgumentException.class);
    catalog.syncMissingUsers();
    verify(users).ensureMockUser("mock", "admin", "Mock Admin");
    verify(users, never()).ensureMockUser("mock", "newcomer", "Mock Newcomer");
    verify(users)
        .linkExternalIdentity(
            org.mockito.ArgumentMatchers.eq(1L),
            org.mockito.ArgumentMatchers.eq("github-mock"),
            org.mockito.ArgumentMatchers.eq("99000002"),
            org.mockito.ArgumentMatchers.eq(99_000_002L),
            org.mockito.ArgumentMatchers.eq("admin"));
  }

  @Test
  void loadHandlesEmptyMalformedAndBooleanStrings() {
    String yaml =
        """
        users:
          - not-a-map
          - username: ""
          - username: "ok"
            password: "p"
            displayName: "Ok"
            enabled: "false"
            githubId: 99000111
            githubLogin: ok-gh
            legacyIdentity:
              issuer: mock
              subject: ok
          - username: "on"
            enabled: true
        """;
    AuthSettings settings =
        new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, "mem:users", true);
    MockUserCatalog catalog = new MockUserCatalog(settings, users, resourceLoader(yaml));
    assertThat(catalog.find("ok")).isPresent();
    assertThat(catalog.find("ok").orElseThrow().enabled()).isFalse();
    assertThat(catalog.find("ok").orElseThrow().githubId()).isEqualTo(99_000_111L);
    assertThat(catalog.find("ok").orElseThrow().githubLogin()).isEqualTo("ok-gh");
    assertThat(catalog.find("ok").orElseThrow().legacyIdentity().subject()).isEqualTo("ok");
    assertThat(catalog.find("on")).isPresent();
    assertThat(catalog.find("on").orElseThrow().githubId())
        .isEqualTo(MockUserCatalog.defaultGithubId("on"));
    assertThat(catalog.find("on").orElseThrow().githubLogin()).isEqualTo("on");
    assertThat(catalog.find("")).isEmpty();
  }

  @Test
  void loadReturnsEmptyWhenRootOrUsersMissing() {
    AuthSettings settings =
        new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, "mem:empty", true);
    assertThat(new MockUserCatalog(settings, users, resourceLoader("")).all()).isEmpty();
    assertThat(new MockUserCatalog(settings, users, resourceLoader("users: {}")).all()).isEmpty();
    assertThat(new MockUserCatalog(settings, users, resourceLoader("other: 1")).all()).isEmpty();
  }

  @Test
  void loadWrapsIoException() {
    AuthSettings properties =
        new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, "broken", true);
    ResourceLoader loader =
        new ResourceLoader() {
          @Override
          public Resource getResource(String location) {
            return new Resource() {
              @Override
              public java.io.InputStream getInputStream() throws IOException {
                throw new IOException("boom");
              }

              @Override
              public boolean exists() {
                return true;
              }

              @Override
              public java.net.URL getURL() {
                throw new UnsupportedOperationException();
              }

              @Override
              public java.net.URI getURI() {
                throw new UnsupportedOperationException();
              }

              @Override
              public java.io.File getFile() {
                throw new UnsupportedOperationException();
              }

              @Override
              public long contentLength() {
                return 0;
              }

              @Override
              public long lastModified() {
                return 0;
              }

              @Override
              public Resource createRelative(String relativePath) {
                throw new UnsupportedOperationException();
              }

              @Override
              public String getFilename() {
                return "broken";
              }

              @Override
              public String getDescription() {
                return "broken";
              }
            };
          }

          @Override
          public ClassLoader getClassLoader() {
            return getClass().getClassLoader();
          }
        };
    assertThatThrownBy(() -> new MockUserCatalog(properties, users, loader))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Could not load mock users");
  }

  private static ResourceLoader resourceLoader(String yaml) {
    byte[] bytes = yaml.getBytes(StandardCharsets.UTF_8);
    return new ResourceLoader() {
      @Override
      public Resource getResource(String location) {
        return new ByteArrayResource(bytes) {
          @Override
          public String getDescription() {
            return location;
          }
        };
      }

      @Override
      public ClassLoader getClassLoader() {
        return getClass().getClassLoader();
      }
    };
  }
}

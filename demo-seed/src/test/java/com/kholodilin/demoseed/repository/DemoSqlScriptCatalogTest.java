package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.util.StreamUtils;

class DemoSqlScriptCatalogTest {

  private final DemoSqlScriptCatalog catalog =
      new DemoSqlScriptCatalog("fixtures/bootstrap/", "fixtures/demo/");

  @Test
  void listSqlScriptsSortsByFilenameAndSkipsNonSql() {
    assertThat(catalog.listSqlScripts("fixtures/demo-discovery/"))
        .containsExactly("01-first.sql", "10-second.sql")
        .doesNotContain("README.md", "notes.txt", "nested");
  }

  @Test
  void listBootstrapAndFixtureScriptsDiscoverPackagedDirs() throws Exception {
    assertThat(catalog.listBootstrapScripts()).containsExactly("00-config-schema.sql");
    assertThat(catalog.listFixtureScripts())
        .containsExactly(
            "00-params.sql",
            "05-users.sql",
            "10-catalog.sql",
            "20-publication.sql",
            "30-traffic-stats.sql",
            "40-search-topics.sql",
            "50-events.sql");
    for (String file : catalog.listFixtureScripts()) {
      String path = Path.of("fixtures/demo", file).toString().replace('\\', '/');
      assertThat(
              StreamUtils.copyToString(
                  new ClassPathResource(path).getInputStream(), StandardCharsets.UTF_8))
          .isNotBlank();
    }
  }

  @Test
  void trailingSlashAndBareDirResolveSameScripts() {
    assertThat(
            new DemoSqlScriptCatalog("fixtures/bootstrap/", "fixtures/demo/")
                .listFixtureScripts())
        .isEqualTo(
            new DemoSqlScriptCatalog("fixtures/bootstrap", "fixtures/demo").listFixtureScripts());
  }

  @Test
  void blankFixturesDirRejected() {
    assertThatThrownBy(() -> new DemoSqlScriptCatalog("fixtures/bootstrap/", "  "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void blankBootstrapDirRejected() {
    assertThatThrownBy(() -> new DemoSqlScriptCatalog("  ", "fixtures/demo/"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void listSqlScriptsEmptyDirFails() {
    assertThatThrownBy(() -> catalog.listSqlScripts("fixtures/demo-discovery/nested/missing/"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No *.sql");
  }

  @Test
  void nullContextClassLoaderStillListsPackagedFixtures() {
    ClassLoader previous = Thread.currentThread().getContextClassLoader();
    Thread.currentThread().setContextClassLoader(null);
    try {
      assertThat(
              new DemoSqlScriptCatalog("fixtures/bootstrap/", "fixtures/demo/")
                  .listBootstrapScripts())
          .contains("00-config-schema.sql");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }

  @Test
  void listSqlScriptsPropagatesResourceIoErrors() throws Exception {
    ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);
    when(resolver.getResources(anyString())).thenThrow(new IOException("boom"));

    assertThatThrownBy(
            () ->
                new DemoSqlScriptCatalog("fixtures/bootstrap/", "fixtures/demo/", resolver)
                    .listFixtureScripts())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Could not list");
  }

  @Test
  void listSqlScriptsDiscoversJarClasspathEntries(@TempDir Path temp) throws Exception {
    Path jarPath = temp.resolve("fixtures.jar");
    try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(jarPath))) {
      jar.putNextEntry(new JarEntry("bundle/"));
      jar.closeEntry();
      jar.putNextEntry(new JarEntry("bundle/README.md"));
      jar.write("# no\n".getBytes());
      jar.closeEntry();
      jar.putNextEntry(new JarEntry("bundle/02-b.sql"));
      jar.write("SELECT 2;\n".getBytes());
      jar.closeEntry();
      jar.putNextEntry(new JarEntry("bundle/01-a.sql"));
      jar.write("SELECT 1;\n".getBytes());
      jar.closeEntry();
      jar.putNextEntry(new JarEntry("bundle/nested/x.sql"));
      jar.write("SELECT 9;\n".getBytes());
      jar.closeEntry();
    }
    ClassLoader previous = Thread.currentThread().getContextClassLoader();
    try (URLClassLoader loader = new URLClassLoader(new URL[] {jarPath.toUri().toURL()}, null)) {
      Thread.currentThread().setContextClassLoader(loader);
      DemoSqlScriptCatalog jarCatalog =
          new DemoSqlScriptCatalog(
              "bundle/", "bundle/", new PathMatchingResourcePatternResolver(loader));
      assertThat(jarCatalog.listFixtureScripts()).containsExactly("01-a.sql", "02-b.sql");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }
}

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
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;
import org.springframework.util.StreamUtils;

class DemoSqlScriptScannerTest {

  private final DemoSqlScriptScanner scanner = classpathScanner();

  private static DemoSqlScriptScanner classpathScanner() {
    return new DemoSqlScriptScanner(
        ResourcePatternUtils.getResourcePatternResolver(new DefaultResourceLoader()));
  }

  @Test
  void listReturnsFullClasspathPathsSortedByFilename() {
    assertThat(scanner.list("fixtures/demo-discovery/"))
        .containsExactly(
            "fixtures/demo-discovery/01-first.sql", "fixtures/demo-discovery/10-second.sql")
        .doesNotContain("README.md", "notes.txt", "nested");
  }

  @Test
  void listDiscoversPackagedBootstrapAndFixtureDirs() throws Exception {
    assertThat(scanner.list("fixtures/bootstrap/"))
        .containsExactly("fixtures/bootstrap/00-config-schema.sql");
    assertThat(scanner.list("fixtures/demo/"))
        .containsExactly(
            "fixtures/demo/00-params.sql",
            "fixtures/demo/05-users.sql",
            "fixtures/demo/10-catalog.sql",
            "fixtures/demo/20-publication.sql",
            "fixtures/demo/30-traffic-stats.sql",
            "fixtures/demo/40-search-topics.sql",
            "fixtures/demo/50-events.sql");
    for (String path : scanner.list("fixtures/demo/")) {
      assertThat(
              StreamUtils.copyToString(
                  new ClassPathResource(path).getInputStream(), StandardCharsets.UTF_8))
          .isNotBlank();
    }
  }

  @Test
  void trailingSlashAndBareDirCleanToSameFullPaths() {
    assertThat(scanner.list("fixtures/demo/")).isEqualTo(scanner.list("fixtures/demo"));
  }

  @Test
  void blankDirRejected() {
    assertThatThrownBy(() -> scanner.list("  ")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void nullDirRejected() {
    assertThatThrownBy(() -> scanner.list(null)).isInstanceOf(NullPointerException.class);
  }

  @Test
  void listEmptyDirFails() {
    assertThatThrownBy(() -> scanner.list("fixtures/demo-discovery/nested/missing/"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No *.sql");
  }

  @Test
  void nullContextClassLoaderStillListsPackagedFixtures() {
    ClassLoader previous = Thread.currentThread().getContextClassLoader();
    Thread.currentThread().setContextClassLoader(null);
    try {
      assertThat(classpathScanner().list("fixtures/bootstrap/"))
          .contains("fixtures/bootstrap/00-config-schema.sql");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }

  @Test
  void listPropagatesResourceIoErrors() throws Exception {
    ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);
    when(resolver.getResources(anyString())).thenThrow(new IOException("boom"));

    assertThatThrownBy(() -> new DemoSqlScriptScanner(resolver).list("fixtures/demo/"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Could not list");
  }

  @Test
  void listDiscoversJarClasspathEntries(@TempDir Path temp) throws Exception {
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
      DemoSqlScriptScanner jarScanner =
          new DemoSqlScriptScanner(new PathMatchingResourcePatternResolver(loader));
      assertThat(jarScanner.list("bundle/")).containsExactly("bundle/01-a.sql", "bundle/02-b.sql");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }
}

package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DemoSqlScriptRepositoryTest {

  private final DemoSqlScriptRepository repository = new DemoSqlScriptRepository("fixtures/demo/");

  @Test
  void listSqlScriptsSortsByFilenameAndSkipsNonSql() {
    assertThat(repository.listSqlScripts("fixtures/demo-discovery/"))
        .containsExactly("01-first.sql", "10-second.sql")
        .doesNotContain("README.md", "notes.txt", "nested");
  }

  @Test
  void listSqlScriptsDiscoversPackagedDemoFixturesInFilenameOrder() {
    assertThat(repository.listSqlScripts())
        .containsExactly(
            "00-config-schema.sql",
            "00-params.sql",
            "05-users.sql",
            "10-catalog.sql",
            "20-publication.sql",
            "30-traffic-stats.sql",
            "40-search-topics.sql",
            "50-events.sql",
            "seed.sql");
    for (String file : repository.listSqlScripts()) {
      assertThat(repository.readClasspath(repository.fixturesDir() + file)).isNotBlank();
    }
  }

  @Test
  void fixturesDirNormalizesTrailingSlash() {
    assertThat(new DemoSqlScriptRepository("fixtures/demo").fixturesDir())
        .isEqualTo("fixtures/demo/");
  }

  @Test
  void blankFixturesDirRejected() {
    assertThatThrownBy(() -> new DemoSqlScriptRepository("  "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void listSqlScriptsEmptyDirFails() {
    assertThatThrownBy(() -> repository.listSqlScripts("fixtures/demo-discovery/nested/missing/"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No *.sql");
  }

  @Test
  void readClasspathMissingThrows() {
    assertThatThrownBy(() -> repository.readClasspath("fixtures/demo/no-such.sql"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Could not read");
  }

  @Test
  void executeScriptRunsClasspathResourceViaSpringPopulator() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    // ScriptUtils loops getMoreResults/getUpdateCount until updateCount == -1.
    when(statement.execute(anyString())).thenReturn(false);
    when(statement.getUpdateCount()).thenReturn(-1);
    when(statement.getMoreResults()).thenReturn(false);

    DemoSqlScriptRepository discovery = new DemoSqlScriptRepository("fixtures/demo-discovery/");
    discovery.executeScript(connection, "01-first.sql");

    verify(statement).execute(anyString());
  }

  @Test
  void executeScriptWrapsScriptFailures() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    doThrow(new SQLException("boom")).when(statement).execute(anyString());

    assertThatThrownBy(() -> repository.executeScript(connection, "seed.sql"))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Failed in seed.sql");
  }

  @Test
  void collectSqlFileNamesIgnoresNonDirectoryFileUrl(@TempDir Path temp) throws Exception {
    Path file = temp.resolve("not-a-dir.txt");
    Files.writeString(file, "x");
    TreeSet<String> names = new TreeSet<>();
    DemoSqlScriptRepository.collectSqlFileNames(file.toUri().toURL(), "x/", names);
    assertThat(names).isEmpty();
  }

  @Test
  void collectSqlFileNamesIgnoresUnknownProtocols() throws Exception {
    TreeSet<String> names = new TreeSet<>();
    DemoSqlScriptRepository.collectSqlFileNames(new URL("https://example.test/x/"), "x/", names);
    assertThat(names).isEmpty();
  }

  @Test
  void nullContextClassLoaderStillListsPackagedFixtures() {
    ClassLoader previous = Thread.currentThread().getContextClassLoader();
    Thread.currentThread().setContextClassLoader(null);
    try {
      assertThat(new DemoSqlScriptRepository("fixtures/demo/").listSqlScripts())
          .contains("00-config-schema.sql");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }

  @Test
  void listSqlScriptsPropagatesResourceIoErrors() {
    ClassLoader previous = Thread.currentThread().getContextClassLoader();
    Thread.currentThread()
        .setContextClassLoader(
            new ClassLoader(null) {
              @Override
              public java.util.Enumeration<URL> getResources(String name)
                  throws java.io.IOException {
                throw new java.io.IOException("boom");
              }
            });
    try {
      assertThatThrownBy(() -> new DemoSqlScriptRepository("fixtures/demo/").listSqlScripts())
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("Could not list");
    } finally {
      Thread.currentThread().setContextClassLoader(previous);
    }
  }

  @Test
  void collectSqlFileNamesReadsJarEntries(@TempDir Path temp) throws Exception {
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
    URL root = new URL("jar:" + jarPath.toUri().toURL() + "!/bundle/");
    TreeSet<String> names = new TreeSet<>();
    DemoSqlScriptRepository.collectSqlFileNames(root, "bundle/", names);
    assertThat(names).containsExactly("01-a.sql", "02-b.sql");
  }
}

package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptException;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * Discovers classpath {@code <fixtures-dir>/*.sql} (filename-sorted) and applies them with Spring
 * {@link ResourceDatabasePopulator} / {@link ScriptUtils}.
 */
public class DemoSqlScriptRepository {

  private static final Logger log = LoggerFactory.getLogger(DemoSqlScriptRepository.class);

  private final String fixturesDir;

  public DemoSqlScriptRepository(String fixturesDir) {
    this.fixturesDir = normalizeDir(fixturesDir);
  }

  public String fixturesDir() {
    return fixturesDir;
  }

  /**
   * Discovers {@code *.sql} under {@link #fixturesDir()}, ignores non-SQL (e.g. README), sorts by
   * filename.
   */
  public List<String> listSqlScripts() {
    return listSqlScripts(fixturesDir);
  }

  /** Lists {@code *.sql} under an arbitrary classpath directory (tests / reuse). */
  public List<String> listSqlScripts(String classpathDir) {
    String dir = normalizeDir(classpathDir);
    TreeSet<String> names = new TreeSet<>();
    ClassLoader loader = classLoader();
    try {
      Enumeration<URL> roots = loader.getResources(trimTrailingSlash(dir));
      while (roots.hasMoreElements()) {
        collectSqlFileNames(roots.nextElement(), dir, names);
      }
      Enumeration<URL> rootsSlash = loader.getResources(dir);
      while (rootsSlash.hasMoreElements()) {
        collectSqlFileNames(rootsSlash.nextElement(), dir, names);
      }
    } catch (IOException ex) {
      log.error("SQL fixture discovery failed under {}", dir, ex);
      throw new IllegalStateException("Could not list " + dir, ex);
    }
    if (names.isEmpty()) {
      IllegalStateException empty =
          new IllegalStateException("No *.sql scripts under " + dir);
      log.error("SQL fixture discovery found no scripts under {}", dir, empty);
      throw empty;
    }
    return List.copyOf(names);
  }

  /**
   * Executes one classpath script via {@link ResourceDatabasePopulator}.
   *
   * <p>Uses {@link ScriptUtils#EOF_STATEMENT_SEPARATOR} so PostgreSQL {@code DO $$ … $$} bodies
   * that contain {@code ;} are not split by Spring's default separator.
   */
  public void executeScript(Connection connection, String fileName) throws SQLException {
    String path = fixturesDir + fileName;
    log.info("SQL script start: {}", fileName);
    log.debug("SQL script classpath path: {}", path);
    if (log.isDebugEnabled()) {
      log.debug("SQL script body ({}):\n{}", fileName, readClasspath(path));
    }
    ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
    populator.setSeparator(ScriptUtils.EOF_STATEMENT_SEPARATOR);
    populator.addScript(new ClassPathResource(path));
    try {
      populator.populate(connection);
      log.info("SQL script finish: {}", fileName);
    } catch (ScriptException ex) {
      log.error("SQL script failed: {}", fileName, ex);
      throw new SQLException("Failed in " + fileName + ": " + ex.getMessage(), ex);
    }
  }

  public String readClasspath(String path) {
    try (InputStream in = classLoader().getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("Could not read " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + path, ex);
    }
  }

  static void collectSqlFileNames(URL root, String classpathDir, TreeSet<String> names)
      throws IOException {
    String protocol = root.getProtocol();
    if ("file".equals(protocol)) {
      collectFromDirectory(root, names);
      return;
    }
    if ("jar".equals(protocol)) {
      collectFromJar(root, classpathDir, names);
    }
  }

  private static void collectFromDirectory(URL root, TreeSet<String> names) throws IOException {
    Path dir;
    try {
      dir = Path.of(root.toURI());
    } catch (URISyntaxException ex) {
      throw new IOException("Bad classpath directory URL " + root, ex);
    }
    if (!Files.isDirectory(dir)) {
      return;
    }
    try (Stream<Path> children = Files.list(dir)) {
      children
          .filter(Files::isRegularFile)
          .map(path -> Objects.requireNonNull(path.getFileName()).toString())
          .filter(DemoSqlScriptRepository::isSqlFile)
          .forEach(names::add);
    }
  }

  private static void collectFromJar(URL root, String classpathDir, TreeSet<String> names)
      throws IOException {
    URLConnection connection = root.openConnection();
    if (!(connection instanceof JarURLConnection jarConnection)) {
      return;
    }
    String prefix = jarEntryPrefix(jarConnection, classpathDir);
    try (JarFile jar = jarConnection.getJarFile()) {
      Enumeration<JarEntry> entries = jar.entries();
      while (entries.hasMoreElements()) {
        addSqlEntryName(entries.nextElement(), prefix, names);
      }
    }
  }

  private static String jarEntryPrefix(JarURLConnection jarConnection, String classpathDir) {
    String prefix = jarConnection.getEntryName();
    if (prefix == null || prefix.isBlank()) {
      prefix = classpathDir;
    }
    return normalizeDir(prefix);
  }

  private static void addSqlEntryName(JarEntry entry, String prefix, TreeSet<String> names) {
    if (entry.isDirectory()) {
      return;
    }
    String name = entry.getName();
    if (!name.startsWith(prefix)) {
      return;
    }
    String relative = name.substring(prefix.length());
    if (relative.isEmpty() || relative.contains("/")) {
      return;
    }
    if (isSqlFile(relative)) {
      names.add(relative);
    }
  }

  private static boolean isSqlFile(String fileName) {
    return fileName.toLowerCase(Locale.ROOT).endsWith(".sql");
  }

  private static ClassLoader classLoader() {
    ClassLoader loader = Thread.currentThread().getContextClassLoader();
    if (loader == null) {
      return DemoSqlScriptRepository.class.getClassLoader();
    }
    return loader;
  }

  private static String normalizeDir(String classpathDir) {
    Objects.requireNonNull(classpathDir, "fixturesDir");
    if (classpathDir.isBlank()) {
      throw new IllegalArgumentException("fixturesDir required");
    }
    String trimmed = classpathDir.trim();
    return trimmed.endsWith("/") ? trimmed : trimmed + "/";
  }

  private static String trimTrailingSlash(String dir) {
    return dir.endsWith("/") ? dir.substring(0, dir.length() - 1) : dir;
  }
}

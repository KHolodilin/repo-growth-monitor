package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptException;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

/**
 * Discovers classpath {@code <fixtures-dir>/*.sql} (filename-sorted) via {@link
 * ResourcePatternUtils} / {@code classpath*:…/*.sql} and applies them with {@link
 * ResourceDatabasePopulator}.
 */
@Repository
public class DemoSqlScriptRepository {

  private static final Logger log = LoggerFactory.getLogger(DemoSqlScriptRepository.class);

  private final String fixturesDir;
  private final ResourcePatternResolver resolver;

  /** Boot injects {@code demo-seed.fixtures-dir}; tests may pass a directory directly. */
  @Autowired
  public DemoSqlScriptRepository(
      @Value("${demo-seed.fixtures-dir:fixtures/demo/}") String fixturesDir) {
    this(fixturesDir, defaultResolver());
  }

  public DemoSqlScriptRepository(String fixturesDir, ResourcePatternResolver resolver) {
    this.fixturesDir = normalizeDir(fixturesDir);
    this.resolver = Objects.requireNonNull(resolver, "resolver");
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
    String pattern = classpathSqlGlob(dir);
    try {
      Resource[] resources = resolver.getResources(pattern);
      TreeSet<String> names = new TreeSet<>();
      for (Resource resource : resources) {
        String filename = resource.getFilename();
        if (StringUtils.hasText(filename)) {
          names.add(filename);
        }
      }
      if (names.isEmpty()) {
        IllegalStateException empty = new IllegalStateException("No *.sql scripts under " + dir);
        log.error("SQL fixture discovery found no scripts under {}", dir, empty);
        throw empty;
      }
      return List.copyOf(names);
    } catch (IOException ex) {
      log.error("SQL fixture discovery failed under {}", dir, ex);
      throw new IllegalStateException("Could not list " + dir, ex);
    }
  }

  /**
   * Executes one classpath script via {@link ResourceDatabasePopulator}.
   *
   * <p>Uses {@link ScriptUtils#EOF_STATEMENT_SEPARATOR} so PostgreSQL {@code DO $$ … $$} bodies
   * that contain {@code ;} are not split by Spring's default separator.
   */
  public void executeScript(Connection connection, String fileName) throws SQLException {
    executeScript(
        connection, new ClassPathResource(classpathChild(fixturesDir, fileName)), fileName);
  }

  public void executeScript(Connection connection, Resource script, String scriptName)
      throws SQLException {
    String name = StringUtils.hasText(scriptName) ? scriptName : String.valueOf(script);
    log.info("SQL script start: {}", name);
    log.debug("SQL script resource: {}", script);
    if (log.isDebugEnabled()) {
      log.debug("SQL script body ({}):\n{}", name, readResource(script));
    }
    ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
    populator.setSeparator(ScriptUtils.EOF_STATEMENT_SEPARATOR);
    populator.addScript(script);
    try {
      populator.populate(connection);
      log.info("SQL script finish: {}", name);
    } catch (ScriptException ex) {
      log.error("SQL script failed: {}", name, ex);
      throw new SQLException("Failed in " + name + ": " + ex.getMessage(), ex);
    }
  }

  public String readClasspath(String path) {
    return readResource(new ClassPathResource(path));
  }

  public String readResource(Resource resource) {
    try {
      return StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + resource, ex);
    }
  }

  private static ResourcePatternResolver defaultResolver() {
    return ResourcePatternUtils.getResourcePatternResolver(new DefaultResourceLoader());
  }

  private static String normalizeDir(String classpathDir) {
    Objects.requireNonNull(classpathDir, "fixturesDir");
    if (!StringUtils.hasText(classpathDir)) {
      throw new IllegalArgumentException("fixturesDir required");
    }
    String cleaned = StringUtils.cleanPath(classpathDir.trim());
    return cleaned.endsWith("/") ? cleaned : cleaned + "/";
  }

  /** {@code classpath*:&lt;dir&gt;/*.sql} via {@link Path} + {@link StringUtils#cleanPath}. */
  private static String classpathSqlGlob(String normalizedDir) {
    String relative =
        StringUtils.cleanPath(Path.of(trimTrailingSlash(normalizedDir), "*.sql").toString());
    return ResourcePatternResolver.CLASSPATH_ALL_URL_PREFIX + relative;
  }

  /** Classpath child under a directory (no string-concat {@code dir + file}). */
  private static String classpathChild(String normalizedDir, String fileName) {
    return StringUtils.cleanPath(
        StringUtils.applyRelativePath(normalizedDir, Objects.requireNonNull(fileName, "fileName")));
  }

  private static String trimTrailingSlash(String dir) {
    return StringUtils.trimTrailingCharacter(dir, '/');
  }
}

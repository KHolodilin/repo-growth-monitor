package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * Lists classpath {@code <fixtures-dir>/*.sql} in filename order via {@link ResourcePatternUtils} /
 * {@code classpath*:…/*.sql}. Does not execute scripts.
 */
@Repository
public class DemoSqlScriptCatalog {

  private static final Logger log = LoggerFactory.getLogger(DemoSqlScriptCatalog.class);

  private final String fixturesDir;
  private final ResourcePatternResolver resolver;

  /** Boot injects {@code demo-seed.fixtures-dir}; tests may pass a directory directly. */
  @Autowired
  public DemoSqlScriptCatalog(
      @Value("${demo-seed.fixtures-dir:fixtures/demo/}") String fixturesDir) {
    this(fixturesDir, defaultResolver());
  }

  public DemoSqlScriptCatalog(String fixturesDir, ResourcePatternResolver resolver) {
    this.fixturesDir = DemoSqlClasspath.normalizeDir(fixturesDir);
    this.resolver = Objects.requireNonNull(resolver, "resolver");
  }

  /**
   * Discovers {@code *.sql} under the injected fixtures directory, ignores non-SQL (e.g. README),
   * sorts by filename.
   */
  public List<String> listSqlScripts() {
    return listSqlScripts(fixturesDir);
  }

  /** Lists {@code *.sql} under an arbitrary classpath directory (tests / reuse). */
  public List<String> listSqlScripts(String classpathDir) {
    String dir = DemoSqlClasspath.normalizeDir(classpathDir);
    String pattern = DemoSqlClasspath.classpathSqlGlob(dir);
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

  private static ResourcePatternResolver defaultResolver() {
    return ResourcePatternUtils.getResourcePatternResolver(new DefaultResourceLoader());
  }
}

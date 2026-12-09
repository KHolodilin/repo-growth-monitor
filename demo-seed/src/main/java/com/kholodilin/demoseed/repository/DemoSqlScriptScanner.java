package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * Scans classpath {@code *.sql} under a caller-supplied directory in path order via {@link
 * ResourcePatternUtils} / {@code classpath*:…/*.sql}. Returns full classpath locations ({@code
 * dir/filename}). Does not execute scripts; directories come from the service (properties).
 */
@Slf4j
@Repository
public class DemoSqlScriptScanner {

  private final ResourcePatternResolver resolver;

  public DemoSqlScriptScanner() {
    this(defaultResolver());
  }

  /** Tests may pass a custom resolver. */
  public DemoSqlScriptScanner(ResourcePatternResolver resolver) {
    this.resolver = Objects.requireNonNull(resolver, "resolver");
  }

  /**
   * Discovers {@code *.sql} under {@code dir} and returns full classpath locations ({@code
   * dir/filename}), sorted.
   */
  public List<String> list(String dir) {
    String normalized = DemoSqlClasspath.normalizeDir(dir);
    String pattern = DemoSqlClasspath.classpathSqlGlob(normalized);
    try {
      Resource[] resources = resolver.getResources(pattern);
      TreeSet<String> paths = new TreeSet<>();
      for (Resource resource : resources) {
        String filename = resource.getFilename();
        if (StringUtils.hasText(filename)) {
          paths.add(DemoSqlClasspath.classpathChild(normalized, filename));
        }
      }
      if (paths.isEmpty()) {
        IllegalStateException empty =
            new IllegalStateException("No *.sql scripts under " + normalized);
        log.error("SQL fixture discovery found no scripts under {}", normalized, empty);
        throw empty;
      }
      return List.copyOf(paths);
    } catch (IOException ex) {
      log.error("SQL fixture discovery failed under {}", normalized, ex);
      throw new IllegalStateException("Could not list " + normalized, ex);
    }
  }

  private static ResourcePatternResolver defaultResolver() {
    return ResourcePatternUtils.getResourcePatternResolver(new DefaultResourceLoader());
  }
}

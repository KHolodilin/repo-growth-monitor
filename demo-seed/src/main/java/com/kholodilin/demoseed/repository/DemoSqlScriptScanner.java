package com.kholodilin.demoseed.repository;

import java.io.IOException;
import java.util.List;
import java.util.TreeSet;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
@RequiredArgsConstructor
public class DemoSqlScriptScanner {

  @NonNull private final ResourcePatternResolver resolver;

  /** Boot default: classpath pattern resolver. Tests may pass a custom resolver. */
  @Autowired
  public DemoSqlScriptScanner() {
    this(defaultResolver());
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

package com.kholodilin.demoseed.repository;

import com.kholodilin.demoseed.util.DemoClasspathPaths;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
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
 * Lists classpath {@code *.sql} under a caller-supplied directory (filename order) via {@link
 * ResourcePatternUtils} / {@code classpath*:…/*.sql}. Returns full classpath locations built with
 * {@link DemoClasspathPaths}. Sole place that {@code cleanPath} / trim / {@link Path#normalize}s
 * demo-seed script dirs; {@link DemoSqlScriptExecutor} runs the returned paths as-is.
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
   * dir/filename}), sorted. Cleans {@code dir} once here ({@link StringUtils#cleanPath} + {@link
   * Path#normalize}).
   */
  public List<String> list(String dir) {
    Objects.requireNonNull(dir, "dir");
    if (!StringUtils.hasText(dir)) {
      throw new IllegalArgumentException("dir required");
    }
    String cleaned = StringUtils.cleanPath(Path.of(dir.trim()).normalize().toString());
    String pattern = DemoClasspathPaths.classpathSqlGlob(cleaned);
    try {
      Resource[] resources = resolver.getResources(pattern);
      TreeSet<String> paths = new TreeSet<>();
      for (Resource resource : resources) {
        String filename = resource.getFilename();
        if (StringUtils.hasText(filename)) {
          paths.add(DemoClasspathPaths.classpathChild(cleaned, filename));
        }
      }
      if (paths.isEmpty()) {
        IllegalStateException empty =
            new IllegalStateException("No *.sql scripts under " + cleaned);
        log.error("SQL fixture discovery found no scripts under {}", cleaned, empty);
        throw empty;
      }
      return List.copyOf(paths);
    } catch (IOException ex) {
      log.error("SQL fixture discovery failed under {}", cleaned, ex);
      throw new IllegalStateException("Could not list " + cleaned, ex);
    }
  }

  private static ResourcePatternResolver defaultResolver() {
    return ResourcePatternUtils.getResourcePatternResolver(new DefaultResourceLoader());
  }
}

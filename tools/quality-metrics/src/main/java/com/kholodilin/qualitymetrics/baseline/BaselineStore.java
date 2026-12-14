package com.kholodilin.qualitymetrics.baseline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kholodilin.qualitymetrics.model.MetricStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Loads/stores baseline JSON keyed by exact baseSha + module + schema + fingerprint. Rejects
 * mismatched SHA or incompatible methodology rather than silently comparing.
 */
public final class BaselineStore {
  private final ObjectMapper mapper;
  private final Path directory;

  public BaselineStore(ObjectMapper mapper, Path directory) {
    this.mapper = Objects.requireNonNull(mapper);
    this.directory = Objects.requireNonNull(directory);
  }

  public Optional<JsonNode> findCompatible(BaselineKey key) throws Exception {
    Path file = directory.resolve(key.cacheFileName());
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    JsonNode node = mapper.readTree(file.toFile());
    if (!key.sourceSha().equals(text(node, "baseSha"))
        && !key.sourceSha().equals(text(node, "analyzedSha"))) {
      throw new IllegalStateException(
          "baseline SHA mismatch for " + file + " (expected " + key.sourceSha() + ")");
    }
    if (!key.schemaVersion().equals(text(node, "schemaVersion"))) {
      throw new IllegalStateException("baseline schema mismatch for " + file);
    }
    String fp = text(node, "measurementFingerprint");
    if (fp == null || !fp.equals(key.fingerprint())) {
      throw new IncomparableBaselineException(
          "methodology fingerprint mismatch for module " + key.module());
    }
    if (!key.module().equals(text(node, "module"))) {
      throw new IllegalStateException("baseline module mismatch for " + file);
    }
    return Optional.of(node);
  }

  public void save(BaselineKey key, JsonNode report) throws Exception {
    Files.createDirectories(directory);
    Path file = directory.resolve(key.cacheFileName());
    mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
  }

  public static MetricStatus modulePresence(
      boolean existsInBase, boolean existsInHead, boolean measuredInHead) {
    if (!existsInBase && existsInHead) {
      return MetricStatus.ADDED;
    }
    if (existsInBase && !existsInHead) {
      return MetricStatus.REMOVED;
    }
    if (!measuredInHead) {
      return MetricStatus.NOT_RUN;
    }
    return MetricStatus.MEASURED;
  }

  /** Detects modules on a historical tree that may lack the root parent reactor. */
  public static boolean hasModuleManifest(Path checkoutRoot, String module) {
    Path root = checkoutRoot.resolve(module);
    return switch (module) {
      case "backend", "github-collector", "collector-contracts" ->
          Files.isRegularFile(root.resolve("pom.xml"));
      case "frontend" -> Files.isRegularFile(root.resolve("package.json"));
      default -> Files.exists(root);
    };
  }

  public static boolean hasRootParentPom(Path checkoutRoot) {
    Path pom = checkoutRoot.resolve("pom.xml");
    if (!Files.isRegularFile(pom)) {
      return false;
    }
    try {
      String text = Files.readString(pom);
      return text.contains("<artifactId>repo-growth-monitor-parent</artifactId>")
          || text.contains("<packaging>pom</packaging>");
    } catch (Exception e) {
      return false;
    }
  }

  private static String text(JsonNode node, String field) {
    JsonNode child = node.get(field);
    return child == null || child.isNull() ? null : child.asText();
  }

  public static final class IncomparableBaselineException extends Exception {
    public IncomparableBaselineException(String message) {
      super(message);
    }
  }
}

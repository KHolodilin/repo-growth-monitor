package com.kholodilin.qualitymetrics.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Verifies contracts artifact manifest.json against file SHA-256 digests. */
public final class ManifestVerifier {
  private final ObjectMapper mapper;

  public ManifestVerifier(ObjectMapper mapper) {
    this.mapper = Objects.requireNonNull(mapper);
  }

  public record Result(boolean ok, String message, Map<String, String> expected, Map<String, String> actual) {}

  public Result verify(Path manifestPath, Path directory) throws Exception {
    if (!Files.isRegularFile(manifestPath)) {
      return new Result(false, "manifest.json missing", Map.of(), Map.of());
    }
    JsonNode root = mapper.readTree(manifestPath.toFile());
    JsonNode digests = root.get("sha256");
    if (digests == null || !digests.isObject()) {
      return new Result(false, "manifest.json missing sha256 object", Map.of(), Map.of());
    }
    Map<String, String> expected = new LinkedHashMap<>();
    Map<String, String> actual = new LinkedHashMap<>();
    var fields = digests.fields();
    while (fields.hasNext()) {
      var entry = fields.next();
      String name = entry.getKey();
      String want = entry.getValue().asText();
      expected.put(name, want);
      Path file = directory.resolve(name);
      if (!Files.isRegularFile(file)) {
        return new Result(false, "missing file listed in manifest: " + name, expected, actual);
      }
      String got = sha256(file);
      actual.put(name, got);
      if (!want.equalsIgnoreCase(got)) {
        return new Result(
            false, "SHA-256 mismatch for " + name + " expected=" + want + " actual=" + got, expected, actual);
      }
    }
    return new Result(true, "ok", expected, actual);
  }

  public static String sha256(Path file) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    try (InputStream in = Files.newInputStream(file);
        DigestInputStream din = new DigestInputStream(in, digest)) {
      din.transferTo(OutputNull.INSTANCE);
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  private static final class OutputNull extends java.io.OutputStream {
    static final OutputNull INSTANCE = new OutputNull();

    @Override
    public void write(int b) {}

    @Override
    public void write(byte[] b, int off, int len) {}
  }
}

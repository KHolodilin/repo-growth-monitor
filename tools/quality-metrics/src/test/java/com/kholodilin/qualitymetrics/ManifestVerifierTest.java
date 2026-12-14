package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kholodilin.qualitymetrics.report.ManifestVerifier;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ManifestVerifierTest {
  @Test
  void detectsMismatch(@TempDir Path dir) throws Exception {
    ObjectMapper mapper = new ObjectMapper();
    Path parent = dir.resolve("parent-pom.xml");
    Path pom = dir.resolve("collector-contracts.pom");
    Path jar = dir.resolve("collector-contracts.jar");
    Files.writeString(parent, "<project/>");
    Files.writeString(pom, "<project/>");
    Files.writeString(jar, "jar-bytes");
    ObjectNode manifest = mapper.createObjectNode();
    ObjectNode sha = manifest.putObject("sha256");
    sha.put("parent-pom.xml", ManifestVerifier.sha256(parent));
    sha.put("collector-contracts.pom", ManifestVerifier.sha256(pom));
    sha.put("collector-contracts.jar", "deadbeef");
    mapper.writerWithDefaultPrettyPrinter().writeValue(dir.resolve("manifest.json").toFile(), manifest);
    ManifestVerifier.Result result = new ManifestVerifier(mapper).verify(dir.resolve("manifest.json"), dir);
    assertThat(result.ok()).isFalse();
    assertThat(result.message()).contains("SHA-256 mismatch");
  }
}

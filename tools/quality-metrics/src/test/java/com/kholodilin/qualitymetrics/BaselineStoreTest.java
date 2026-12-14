package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kholodilin.qualitymetrics.baseline.BaselineKey;
import com.kholodilin.qualitymetrics.baseline.BaselineStore;
import com.kholodilin.qualitymetrics.model.MetricStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BaselineStoreTest {
  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void rejectsDifferentShaAndFingerprint(@TempDir Path dir) throws Exception {
    BaselineStore store = new BaselineStore(mapper, dir);
    String fp = BaselineKey.fingerprintOf("0.8.16", "1.30.2", "7.17.0", "main", "none", "verify");
    BaselineKey key = new BaselineKey("aaa", "backend", BaselineKey.SCHEMA_VERSION, fp);
    ObjectNode node = mapper.createObjectNode();
    node.put("schemaVersion", BaselineKey.SCHEMA_VERSION);
    node.put("module", "backend");
    node.put("baseSha", "bbb");
    node.put("analyzedSha", "bbb");
    node.put("measurementFingerprint", fp);
    store.save(key, node);
    // file name uses key SHA, but content SHA differs → mismatch when loaded with same key path
    Path file = dir.resolve(key.cacheFileName());
    mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), node);
    assertThatThrownBy(() -> store.findCompatible(key))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("SHA mismatch");

    node.put("baseSha", "aaa");
    node.put("analyzedSha", "aaa");
    node.put("measurementFingerprint", "different");
    mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), node);
    assertThatThrownBy(() -> store.findCompatible(key))
        .isInstanceOf(BaselineStore.IncomparableBaselineException.class);
  }

  @Test
  void addedRemovedAndBaseWithoutRootPom(@TempDir Path baseTree) throws Exception {
    Files.createDirectories(baseTree.resolve("backend"));
    Files.writeString(baseTree.resolve("backend/pom.xml"), "<project></project>");
    Files.createDirectories(baseTree.resolve("frontend"));
    Files.writeString(baseTree.resolve("frontend/package.json"), "{}");
    assertThat(BaselineStore.hasRootParentPom(baseTree)).isFalse();
    assertThat(BaselineStore.hasModuleManifest(baseTree, "backend")).isTrue();
    assertThat(BaselineStore.hasModuleManifest(baseTree, "frontend")).isTrue();
    assertThat(BaselineStore.hasModuleManifest(baseTree, "collector-contracts")).isFalse();
    assertThat(BaselineStore.modulePresence(false, true, true)).isEqualTo(MetricStatus.ADDED);
    assertThat(BaselineStore.modulePresence(true, false, false)).isEqualTo(MetricStatus.REMOVED);
  }
}

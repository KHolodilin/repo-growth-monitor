package com.kholodilin.repogrowth.architecture;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Reads PIT {@code mutations.xml} and computes per-layer mutation scores for {@code
 * com.kholodilin.repogrowth.badges.*}.
 *
 * <p>Detected = KILLED, TIMED_OUT, MEMORY_ERROR, RUN_ERROR, NON_VIABLE, etc. (anything that is not
 * SURVIVED or NO_COVERAGE). Score = detected / (detected + survived). NO_COVERAGE is tracked but
 * excluded from the score denominator. Layers with zero generated mutants are N/A (pass).
 */
public final class BadgesMutationScoreParser {

  public static final String BADGES_ROOT = "com.kholodilin.repogrowth.badges";
  public static final double DEFAULT_THRESHOLD = 0.60;

  /** Package layers under badges that the quality gate evaluates. */
  public static final Set<String> LAYER_SUFFIXES =
      Set.of(
          "controller",
          "service",
          "service.render",
          "service.export",
          "service.metrics",
          "service.tracking",
          "repository",
          "configuration");

  private BadgesMutationScoreParser() {}

  public static Map<String, LayerScore> parse(Path mutationsXml) throws IOException {
    try (InputStream in = Files.newInputStream(mutationsXml)) {
      return parse(in);
    }
  }

  public static Map<String, LayerScore> parse(InputStream mutationsXml) throws IOException {
    Document doc;
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setExpandEntityReferences(false);
      doc = factory.newDocumentBuilder().parse(mutationsXml);
    } catch (ParserConfigurationException | SAXException ex) {
      throw new IOException("Failed to parse PIT mutations.xml", ex);
    }

    Map<String, MutableCounts> byLayer = new LinkedHashMap<>();
    for (String suffix : LAYER_SUFFIXES) {
      byLayer.put(layerKey(suffix), new MutableCounts());
    }

    NodeList mutations = doc.getElementsByTagName("mutation");
    for (int i = 0; i < mutations.getLength(); i++) {
      Element mutation = (Element) mutations.item(i);
      String mutatedClass = text(mutation, "mutatedClass");
      if (mutatedClass == null || !mutatedClass.startsWith(BADGES_ROOT + ".")) {
        continue;
      }
      String layer = resolveLayer(mutatedClass);
      if (layer == null) {
        continue;
      }
      MutableCounts counts = byLayer.computeIfAbsent(layer, key -> new MutableCounts());
      Status status = Status.from(mutation.getAttribute("status"));
      counts.add(status);
    }

    Map<String, LayerScore> scores = new TreeMap<>();
    for (Map.Entry<String, MutableCounts> entry : byLayer.entrySet()) {
      scores.put(entry.getKey(), entry.getValue().toScore(entry.getKey()));
    }
    return scores;
  }

  /**
   * Returns failing layer keys (score present and below threshold). Empty map / N/A layers pass.
   */
  public static Map<String, LayerScore> failingLayers(
      Map<String, LayerScore> scores, double threshold) {
    Map<String, LayerScore> failing = new TreeMap<>();
    for (Map.Entry<String, LayerScore> entry : scores.entrySet()) {
      LayerScore score = entry.getValue();
      if (score.generated() == 0) {
        continue;
      }
      if (score.score().orElse(1.0) + 1e-12 < threshold) {
        failing.put(entry.getKey(), score);
      }
    }
    return failing;
  }

  static String resolveLayer(String mutatedClass) {
    if (!mutatedClass.startsWith(BADGES_ROOT + ".")) {
      return null;
    }
    String rest = mutatedClass.substring(BADGES_ROOT.length() + 1);
    // Prefer longer suffixes first (service.render before service).
    String matched = null;
    for (String suffix : LAYER_SUFFIXES) {
      if (rest.equals(suffix)
          || rest.startsWith(suffix + ".")
          || packageMatchesClass(rest, suffix)) {
        if (matched == null || suffix.length() > matched.length()) {
          matched = suffix;
        }
      }
    }
    return matched == null ? null : layerKey(matched);
  }

  private static boolean packageMatchesClass(String rest, String suffix) {
    // rest is "controller.Foo" or "service.render.Bar" — package prefix before simple name.
    int lastDot = rest.lastIndexOf('.');
    if (lastDot < 0) {
      return false;
    }
    String pkg = rest.substring(0, lastDot);
    return pkg.equals(suffix);
  }

  private static String layerKey(String suffix) {
    return BADGES_ROOT + "." + suffix;
  }

  private static String text(Element parent, String tag) {
    NodeList nodes = parent.getElementsByTagName(tag);
    if (nodes.getLength() == 0) {
      return null;
    }
    return nodes.item(0).getTextContent();
  }

  public enum Status {
    KILLED,
    TIMED_OUT,
    MEMORY_ERROR,
    RUN_ERROR,
    NON_VIABLE,
    SURVIVED,
    NO_COVERAGE,
    OTHER_DETECTED;

    static Status from(String raw) {
      if (raw == null || raw.isBlank()) {
        return OTHER_DETECTED;
      }
      try {
        return Status.valueOf(raw.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ex) {
        // PIT may add statuses; treat unknown non-survived as detected.
        if ("SURVIVED".equalsIgnoreCase(raw)) {
          return SURVIVED;
        }
        if ("NO_COVERAGE".equalsIgnoreCase(raw)) {
          return NO_COVERAGE;
        }
        return OTHER_DETECTED;
      }
    }

    boolean detected() {
      return this != SURVIVED && this != NO_COVERAGE;
    }
  }

  public record LayerScore(
      String layer, int detected, int survived, int noCoverage, int generated) {

    public java.util.OptionalDouble score() {
      int denom = detected + survived;
      if (denom == 0) {
        return java.util.OptionalDouble.empty();
      }
      return java.util.OptionalDouble.of((double) detected / (double) denom);
    }

    public boolean passes(double threshold) {
      if (generated == 0) {
        return true;
      }
      return score().orElse(1.0) + 1e-12 >= threshold;
    }

    @Override
    public String toString() {
      java.util.OptionalDouble s = score();
      if (s.isEmpty()) {
        return "%s N/A (no mutants)".formatted(layer);
      }
      return "%s score=%.1f%% detected=%d survived=%d noCoverage=%d"
          .formatted(layer, s.getAsDouble() * 100.0, detected, survived, noCoverage);
    }
  }

  private static final class MutableCounts {
    private final EnumMap<Status, Integer> counts = new EnumMap<>(Status.class);

    void add(Status status) {
      counts.merge(status, 1, Integer::sum);
    }

    LayerScore toScore(String layer) {
      int survived = counts.getOrDefault(Status.SURVIVED, 0);
      int noCoverage = counts.getOrDefault(Status.NO_COVERAGE, 0);
      int detected = 0;
      for (Map.Entry<Status, Integer> e : counts.entrySet()) {
        if (e.getKey().detected()) {
          detected += e.getValue();
        }
      }
      int generated = detected + survived + noCoverage;
      return new LayerScore(layer, detected, survived, noCoverage, generated);
    }
  }
}

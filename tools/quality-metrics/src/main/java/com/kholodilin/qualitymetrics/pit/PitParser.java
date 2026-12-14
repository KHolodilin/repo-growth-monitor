package com.kholodilin.qualitymetrics.pit;

import com.kholodilin.qualitymetrics.model.MetricStatus;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Parses PIT mutations.xml using native detected=true semantics.
 *
 * <p>Important for PIT 1.30.x: the root {@code partial} attribute is written from {@code
 * ReportOptions.shouldReportCoverage()} (see {@code XMLReportFactory} / {@code XMLReportListener}).
 * With default coverage reporting enabled it is {@code true} even for a finished, threshold-passing
 * run. It must not be treated as “incomplete mutation analysis”. True incompleteness is detected
 * from non-terminal mutant statuses ({@code NOT_STARTED}, {@code STARTED}).
 */
public final class PitParser {
  public enum MutationStatus {
    KILLED,
    SURVIVED,
    NO_COVERAGE,
    TIMED_OUT,
    MEMORY_ERROR,
    RUN_ERROR,
    NON_VIABLE,
    NOT_STARTED,
    STARTED,
    OTHER
  }

  public record PitReport(
      MetricStatus status,
      String reason,
      long total,
      long detected,
      Integer rawScorePercent,
      Integer nativeScorePercent,
      Map<MutationStatus, Long> distribution,
      boolean analysisComplete) {}

  public PitReport parse(Path xml) {
    if (xml == null || !Files.isRegularFile(xml)) {
      return incomplete(MetricStatus.NOT_RUN, "missing mutations.xml: " + xml);
    }
    try (InputStream in = Files.newInputStream(xml)) {
      return parse(in);
    } catch (Exception e) {
      return incomplete(MetricStatus.ERROR, "unreadable mutations.xml: " + e.getMessage());
    }
  }

  public PitReport parse(InputStream in) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    factory.setExpandEntityReferences(false);
    Document doc = factory.newDocumentBuilder().parse(in);
    Element root = doc.getDocumentElement();
    if (root == null || !"mutations".equals(root.getNodeName())) {
      return incomplete(MetricStatus.ERROR, "root element is not mutations");
    }
    Map<MutationStatus, Long> dist = new EnumMap<>(MutationStatus.class);
    for (MutationStatus s : MutationStatus.values()) {
      dist.put(s, 0L);
    }
    long total = 0;
    long detected = 0;
    long unfinished = 0;
    NodeList children = root.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node n = children.item(i);
      if (n.getNodeType() != Node.ELEMENT_NODE || !"mutation".equals(n.getNodeName())) {
        continue;
      }
      Element mutation = (Element) n;
      total++;
      boolean isDetected = Boolean.parseBoolean(mutation.getAttribute("detected"));
      if (isDetected) {
        detected++;
      }
      // PIT 1.30.x writes status as an XML attribute on <mutation>, not a child element.
      MutationStatus status = mapStatus(mutation.getAttribute("status"));
      if (status == MutationStatus.OTHER) {
        String child = textChild(mutation, "status");
        if (!child.isBlank()) {
          status = mapStatus(child);
        }
      }
      if (status == MutationStatus.NOT_STARTED || status == MutationStatus.STARTED) {
        unfinished++;
      }
      dist.put(status, dist.get(status) + 1);
    }
    if (total == 0) {
      return new PitReport(
          MetricStatus.NO_MUTANTS,
          "mutations.xml contains zero mutants",
          0,
          0,
          null,
          null,
          Map.copyOf(dist),
          true);
    }
    if (unfinished > 0) {
      return new PitReport(
          MetricStatus.ERROR,
          "mutations.xml contains "
              + unfinished
              + " unfinished mutant(s) (NOT_STARTED/STARTED); analysis incomplete",
          total,
          detected,
          null,
          null,
          Map.copyOf(dist),
          false);
    }
    double raw = 100.0 * detected / total;
    int nativeScore = PitPercentage.nativeScore(total, detected);
    return new PitReport(
        MetricStatus.MEASURED,
        null,
        total,
        detected,
        (int) Math.floor(raw),
        nativeScore,
        Map.copyOf(dist),
        true);
  }

  private static PitReport incomplete(MetricStatus status, String reason) {
    Map<MutationStatus, Long> dist = new EnumMap<>(MutationStatus.class);
    for (MutationStatus s : MutationStatus.values()) {
      dist.put(s, 0L);
    }
    return new PitReport(status, reason, 0, 0, null, null, Map.copyOf(dist), false);
  }

  private static String textChild(Element parent, String name) {
    NodeList list = parent.getElementsByTagName(name);
    if (list.getLength() == 0) {
      return "";
    }
    return Objects.toString(list.item(0).getTextContent(), "").trim();
  }

  private static MutationStatus mapStatus(String raw) {
    if (raw == null || raw.isBlank()) {
      return MutationStatus.OTHER;
    }
    String key = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    try {
      return MutationStatus.valueOf(key);
    } catch (IllegalArgumentException ex) {
      return MutationStatus.OTHER;
    }
  }
}

package com.kholodilin.qualitymetrics.jacoco;

import com.kholodilin.qualitymetrics.model.CoverageCounters;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Reads top-level JaCoCo report counters only (no package/class double counting). */
public final class JacocoParser {
  public record JacocoBundle(CoverageCounters line, CoverageCounters branch) {}

  public JacocoBundle parse(Path xml) {
    if (xml == null || !Files.isRegularFile(xml)) {
      return new JacocoBundle(
          CoverageCounters.error("missing jacoco.xml: " + xml),
          CoverageCounters.error("missing jacoco.xml: " + xml));
    }
    try (InputStream in = Files.newInputStream(xml)) {
      return parse(in);
    } catch (Exception e) {
      String msg = "unreadable jacoco.xml: " + e.getMessage();
      return new JacocoBundle(CoverageCounters.error(msg), CoverageCounters.error(msg));
    }
  }

  public JacocoBundle parse(InputStream in) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    // JaCoCo emits a DOCTYPE; allow it but block external entity resolution.
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    factory.setExpandEntityReferences(false);
    Document doc = factory.newDocumentBuilder().parse(in);
    Element report = doc.getDocumentElement();
    if (report == null || !"report".equals(report.getNodeName())) {
      throw new IOException("root element is not report");
    }
    Long lineCovered = null;
    Long lineMissed = null;
    Long branchCovered = null;
    Long branchMissed = null;
    NodeList children = report.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node n = children.item(i);
      if (n.getNodeType() != Node.ELEMENT_NODE || !"counter".equals(n.getNodeName())) {
        continue;
      }
      Element counter = (Element) n;
      String type = counter.getAttribute("type");
      long missed = Long.parseLong(counter.getAttribute("missed"));
      long covered = Long.parseLong(counter.getAttribute("covered"));
      if ("LINE".equals(type)) {
        lineCovered = covered;
        lineMissed = missed;
      } else if ("BRANCH".equals(type)) {
        branchCovered = covered;
        branchMissed = missed;
      }
    }
    if (lineCovered == null || lineMissed == null) {
      throw new IOException("report missing top-level LINE counter");
    }
    CoverageCounters line = CoverageCounters.measured(lineCovered, lineMissed);
    CoverageCounters branch =
        branchCovered == null || branchMissed == null
            ? CoverageCounters.error("report missing top-level BRANCH counter")
            : CoverageCounters.measured(branchCovered, branchMissed);
    return new JacocoBundle(line, branch);
  }
}

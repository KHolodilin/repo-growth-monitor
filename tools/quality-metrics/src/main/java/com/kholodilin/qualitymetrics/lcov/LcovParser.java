package com.kholodilin.qualitymetrics.lcov;

import com.kholodilin.qualitymetrics.model.CoverageCounters;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Aggregates LCOV LF/LH and BRF/BRH across records without double-counting. */
public final class LcovParser {
  public record LcovBundle(CoverageCounters line, CoverageCounters branch) {}

  public LcovBundle parse(Path path) {
    if (path == null || !Files.isRegularFile(path)) {
      return new LcovBundle(
          CoverageCounters.error("missing lcov.info: " + path),
          CoverageCounters.error("missing lcov.info: " + path));
    }
    try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
      return parse(reader);
    } catch (Exception e) {
      String msg = "unreadable lcov.info: " + e.getMessage();
      return new LcovBundle(CoverageCounters.error(msg), CoverageCounters.error(msg));
    }
  }

  public LcovBundle parse(BufferedReader reader) throws IOException {
    long lineFound = 0;
    long lineHit = 0;
    long branchFound = 0;
    long branchHit = 0;
    boolean sawRecord = false;
    String line;
    while ((line = reader.readLine()) != null) {
      if (line.startsWith("SF:")) {
        sawRecord = true;
      } else if (line.startsWith("LF:")) {
        lineFound += Long.parseLong(line.substring(3).trim());
      } else if (line.startsWith("LH:")) {
        lineHit += Long.parseLong(line.substring(3).trim());
      } else if (line.startsWith("BRF:")) {
        branchFound += Long.parseLong(line.substring(4).trim());
      } else if (line.startsWith("BRH:")) {
        branchHit += Long.parseLong(line.substring(4).trim());
      }
    }
    if (!sawRecord && lineFound == 0 && branchFound == 0) {
      return new LcovBundle(
          CoverageCounters.error("empty or corrupted lcov.info"),
          CoverageCounters.error("empty or corrupted lcov.info"));
    }
    if (lineHit > lineFound || branchHit > branchFound) {
      return new LcovBundle(
          CoverageCounters.error("hit exceeds found in lcov.info"),
          CoverageCounters.error("hit exceeds found in lcov.info"));
    }
    long lineMissed = lineFound - lineHit;
    long branchMissed = branchFound - branchHit;
    return new LcovBundle(
        CoverageCounters.measured(lineHit, lineMissed),
        CoverageCounters.measured(branchHit, branchMissed));
  }
}

package com.kholodilin.repogrowth.traffic.service;

import com.kholodilin.repogrowth.traffic.model.TrafficSettings;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * GitHub reports popular paths without saying who opened them, so the owner reading Insights lands
 * in the same list as a visitor reading the README. Paths under the repository tabs are treated as
 * service traffic: they are still stored, but hidden unless asked for.
 */
@RequiredArgsConstructor
@Service
public class ServicePathClassifier {

  private final TrafficSettings settings;

  public boolean isServicePath(String path) {
    if (path == null) {
      return false;
    }
    String withoutQuery = path.split("[?#]", 2)[0];
    String[] segments = withoutQuery.split("/");
    // segments[0] is empty for a leading slash, then owner, repo, and the tab we care about.
    if (segments.length < 4) {
      return false;
    }
    return serviceSegments().contains(segments[3].toLowerCase(Locale.ROOT));
  }

  private Set<String> serviceSegments() {
    return settings.servicePaths().stream()
        .map(segment -> segment.replace("/", "").toLowerCase(Locale.ROOT))
        .filter(segment -> !segment.isEmpty())
        .collect(Collectors.toUnmodifiableSet());
  }
}

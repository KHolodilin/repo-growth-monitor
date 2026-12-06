package com.kholodilin.repogrowth.collection.model;

import java.net.URI;
import java.time.Duration;
import java.util.List;

/** Plain, already validated collector orchestration settings. */
public record OrchestrationSettings(
    boolean enabled,
    String defaultPool,
    String destinationRef,
    Duration jobTimeout,
    Duration dispatchLease,
    Duration retryDelay,
    Duration connectTimeout,
    Duration readTimeout,
    boolean allowHttp,
    List<Node> nodes,
    List<Route> routes) {
  public OrchestrationSettings {
    nodes = nodes == null ? List.of() : List.copyOf(nodes);
    routes = routes == null ? List.of() : List.copyOf(routes);
  }

  public record Node(
      String key,
      String pool,
      URI endpoint,
      boolean enabled,
      String serviceToken,
      String resolveToken) {
    public Node(String key, String pool, URI endpoint, boolean enabled, String serviceToken) {
      this(key, pool, endpoint, enabled, serviceToken, null);
    }

    @Override
    public String toString() {
      return "Node[key="
          + key
          + ", pool="
          + pool
          + ", serviceToken=REDACTED, resolveToken=REDACTED]";
    }
  }

  public record Route(String owner, String repositoryGithubId, String pool) {}

  public String poolFor(String owner, String githubId) {
    for (Route route : routes) if (githubId.equals(route.repositoryGithubId())) return route.pool();
    for (Route route : routes)
      if (route.repositoryGithubId() == null && owner.equalsIgnoreCase(route.owner()))
        return route.pool();
    return defaultPool;
  }

  public Node trusted(String key, String endpoint) {
    return nodes.stream()
        .filter(n -> n.enabled() && n.key().equals(key) && endpoint(n).equals(endpoint))
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("Assignment endpoint is no longer trusted"));
  }

  public static String endpoint(Node node) {
    return node.endpoint().toString().replaceAll("/+$", "");
  }
}

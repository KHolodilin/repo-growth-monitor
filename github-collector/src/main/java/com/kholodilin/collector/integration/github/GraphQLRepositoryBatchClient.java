package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import com.kholodilin.collector.model.github.RepositoryObservation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One physical GraphQL POST for up to {@link GraphQLRepositoryBatchQuery#DEFAULT_MAX_TARGETS}
 * compatible repositories (TZ §7.2). Callers must ensure a single access context per batch.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled",
      "collector.execution.graphql-batch.enabled"
    },
    havingValue = "true",
    matchIfMissing = true)
public final class GraphQLRepositoryBatchClient {
  /** Successful observations plus per-alias GraphQL error messages from one physical POST. */
  public record BatchOutcome(
      Map<String, RepositoryObservation> observations,
      Map<String, String> errorsByAlias,
      String sharedError) {
    public BatchOutcome(
        Map<String, RepositoryObservation> observations, Map<String, String> errorsByAlias) {
      this(observations, errorsByAlias, null);
    }

    public BatchOutcome {
      observations = Map.copyOf(Objects.requireNonNull(observations, "observations"));
      errorsByAlias = Map.copyOf(Objects.requireNonNull(errorsByAlias, "errorsByAlias"));
      sharedError = sharedError == null || sharedError.isBlank() ? null : sharedError;
    }
  }

  private final GitHubSourceReader source;
  private final JsonMapper json;

  public Map<String, RepositoryObservation> fetch(
      String origin, JobRequest permitJob, List<Target> targets) {
    return fetchOutcome(origin, permitJob, targets).observations();
  }

  public BatchOutcome fetchOutcome(String origin, JobRequest permitJob, List<Target> targets) {
    Objects.requireNonNull(origin, "origin");
    Objects.requireNonNull(permitJob, "permitJob");
    Objects.requireNonNull(targets, "targets");
    if (targets.isEmpty()) {
      return new BatchOutcome(Map.of(), Map.of());
    }
    if (targets.size() > GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS) {
      throw new IllegalArgumentException("batch exceeds max targets");
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("query", GraphQLRepositoryBatchQuery.document(targets));
    body.put("variables", GraphQLRepositoryBatchQuery.variables(targets));
    JsonNode response =
        source.fetch(
            origin,
            permitJob,
            "repository-metrics-batch",
            "POST",
            "/graphql",
            json.writeValueAsString(body),
            false);
    String shared = GraphQLRepositoryBatchMapper.sharedPathlessError(response);
    if (shared != null) {
      return new BatchOutcome(Map.of(), Map.of(), shared);
    }
    Map<String, RepositoryObservation> mapped = GraphQLRepositoryBatchMapper.map(response, targets);
    Map<String, String> errors = GraphQLRepositoryBatchMapper.errorsByAlias(response);
    Map<String, RepositoryObservation> out = new LinkedHashMap<>(mapped);
    for (String alias : errors.keySet()) {
      // Keep successful siblings; failed aliases simply absent for caller retry/terminal.
      out.remove(alias);
    }
    return new BatchOutcome(Map.copyOf(out), errors);
  }

  /** Splits oversized candidate lists into physical batches of at most max targets. */
  public List<List<Target>> partition(List<Target> targets) {
    Objects.requireNonNull(targets, "targets");
    List<List<Target>> parts = new ArrayList<>();
    for (int i = 0; i < targets.size(); i += GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS) {
      parts.add(
          List.copyOf(
              targets.subList(
                  i,
                  Math.min(i + GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS, targets.size()))));
    }
    return List.copyOf(parts);
  }
}

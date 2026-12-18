package com.kholodilin.collector.integration.github;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Builds one multi-repository GraphQL document with aliases (TZ §7.2). Uses {@code
 * repository(owner,name)} aliases — never synthesizes opaque node IDs from numeric githubId.
 */
public final class GraphQLRepositoryBatchQuery {
  public record Target(String alias, String owner, String name) {
    public Target {
      Objects.requireNonNull(alias, "alias");
      Objects.requireNonNull(owner, "owner");
      Objects.requireNonNull(name, "name");
      if (alias.isBlank() || owner.isBlank() || name.isBlank()) {
        throw new IllegalArgumentException("alias/owner/name required");
      }
    }
  }

  private GraphQLRepositoryBatchQuery() {}

  public static final int DEFAULT_MAX_TARGETS = 10;

  /** GraphQL selection shared by STATS/GROWTH compatible public metadata. */
  public static String document(List<Target> targets) {
    Objects.requireNonNull(targets, "targets");
    if (targets.isEmpty()) {
      throw new IllegalArgumentException("batch requires at least one target");
    }
    if (targets.size() > DEFAULT_MAX_TARGETS) {
      throw new IllegalArgumentException("batch exceeds max targets");
    }
    StringBuilder query = new StringBuilder("query(");
    StringBuilder body = new StringBuilder("){");
    for (int i = 0; i < targets.size(); i++) {
      Target t = targets.get(i);
      if (i > 0) {
        query.append(',');
      }
      query.append("$o").append(i).append(":String!,$n").append(i).append(":String!");
      body.append(t.alias())
          .append(":repository(owner:$o")
          .append(i)
          .append(",name:$n")
          .append(i)
          .append("){")
          .append(
              "databaseId name nameWithOwner description isPrivate visibility defaultBranchRef{name} ")
          .append(
              "primaryLanguage{name} isFork isArchived stargazerCount watchers(first:1){totalCount} ")
          .append("forkCount issues(states:OPEN){totalCount} ")
          .append("pullRequests(states:OPEN){totalCount} url createdAt updatedAt pushedAt ")
          .append("owner{login __typename avatarUrl url ")
          .append("... on User{databaseId} ... on Organization{databaseId}} ")
          .append("homepageUrl licenseInfo{key}}");
    }
    body.append('}');
    return query.append(body).toString();
  }

  public static Map<String, Object> variables(List<Target> targets) {
    Map<String, Object> vars = new LinkedHashMap<>();
    for (int i = 0; i < targets.size(); i++) {
      Target t = targets.get(i);
      vars.put("o" + i, t.owner());
      vars.put("n" + i, t.name());
    }
    return Map.copyOf(vars);
  }
}

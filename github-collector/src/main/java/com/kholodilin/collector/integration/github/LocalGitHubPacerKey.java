package com.kholodilin.collector.integration.github;

import java.util.Objects;

final class LocalGitHubPacerKey {
  private final String identity;
  private final String resource;

  LocalGitHubPacerKey(String identity, String resource) {
    this.identity = identity;
    this.resource = resource;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof LocalGitHubPacerKey that)) return false;
    return Objects.equals(identity, that.identity) && Objects.equals(resource, that.resource);
  }

  @Override
  public int hashCode() {
    return Objects.hash(identity, resource);
  }
}

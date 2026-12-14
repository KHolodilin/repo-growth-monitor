package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GitHubJsonProjectorTest {
  JsonMapper json = JsonMapper.builder().build();
  GitHubJsonProjector projector = new GitHubJsonProjector(json);

  @Test
  void nullPayloadAndUnknownKeysPassThroughUnchanged() {
    JsonNode nullNode = json.readTree("null");
    assertThat(projector.project("repository", nullNode)).isSameAs(nullNode);

    JsonNode raw = json.readTree("{\"id\":1,\"extra\":true}");
    assertThat(projector.project("repository", raw)).isSameAs(raw);
  }

  @Test
  void socialPreviewErrorsCollapseToJsonNull() {
    JsonNode projected =
        projector.project("social-preview", json.readTree("{\"errors\":[{\"message\":\"x\"}]}"));
    assertThat(projected.isNull()).isTrue();
  }

  @Test
  void securityAndIssueTemplateMarkersBecomeExistsTrue() {
    assertThat(
            projector.project("security:SECURITY.md", json.readTree("{\"name\":\"SECURITY.md\"}")))
        .isEqualTo(json.readTree("{\"exists\":true}"));
    assertThat(
            projector.project(
                "issue-template:.github/ISSUE_TEMPLATE/bug.md",
                json.readTree("{\"name\":\"bug.md\"}")))
        .isEqualTo(json.readTree("{\"exists\":true}"));
  }

  @Test
  void listKeysProjectOnlyAssignedFieldsForObjectsAndArrays() {
    JsonNode issues =
        projector.project(
            "issues:1",
            json.readTree(
                """
                [
                  {"id":1,"number":2,"title":"Bug","state":"open","html_url":"https://i",
                   "created_at":"2026-01-01T00:00:00Z","user":{"login":"a"},"labels":[],"pull_request":{},
                   "extra":"drop"},
                  {"id":2,"title":"Only"}
                ]
                """));
    assertThat(issues.isArray()).isTrue();
    assertThat(issues.get(0).has("extra")).isFalse();
    assertThat(issues.get(0).get("title").asText()).isEqualTo("Bug");
    assertThat(issues.get(1).has("state")).isFalse();

    JsonNode pulls =
        projector.project(
            "pulls:1",
            json.readTree(
                "{\"id\":3,\"title\":\"PR\",\"merged\":true,\"html_url\":\"https://p\",\"created_at\":\"2026-01-01T00:00:00Z\",\"merged_at\":null,\"user\":{\"login\":\"b\"},\"noise\":1}"));
    assertThat(pulls.has("noise")).isFalse();
    assertThat(pulls.get("merged").asBoolean()).isTrue();

    JsonNode release =
        projector.project(
            "latest-release",
            json.readTree(
                "{\"id\":7,\"draft\":false,\"tag_name\":\"v1\",\"name\":\"One\",\"html_url\":\"https://r\",\"published_at\":\"2026-01-01T00:00:00Z\",\"created_at\":\"2026-01-01T00:00:00Z\",\"body\":\"drop\"}"));
    assertThat(release.has("body")).isFalse();
    assertThat(release.get("tag_name").asText()).isEqualTo("v1");

    JsonNode releases =
        projector.project(
            "releases:1",
            json.readTree(
                "[{\"id\":8,\"draft\":true,\"tag_name\":\"v2\",\"name\":\"Two\",\"html_url\":\"https://r2\",\"published_at\":null,\"created_at\":\"2026-01-02T00:00:00Z\"}]"));
    assertThat(releases.get(0).get("draft").asBoolean()).isTrue();

    JsonNode contributors =
        projector.project(
            "contributors:1",
            json.readTree(
                "[{\"id\":1,\"login\":\"carol\",\"type\":\"User\",\"contributions\":4,\"avatar_url\":\"x\"}]"));
    assertThat(contributors.get(0).has("avatar_url")).isFalse();
    assertThat(contributors.get(0).get("login").asText()).isEqualTo("carol");
  }
}

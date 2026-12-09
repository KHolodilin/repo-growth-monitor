package com.kholodilin.collector.integration.github;

import static com.kholodilin.collector.util.JsonObservationFields.*;
import static com.kholodilin.collector.util.JsonObservationScalars.*;

import com.kholodilin.collector.model.IncompleteObservationException;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.ContributorTotal;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.ReleasePage;
import com.kholodilin.collector.model.github.SocialPreview;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Maps content-oriented GitHub payloads (readme, community, commits, releases, social). */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class ContentObservationMapping {
  ContributorPage contributors(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<ContributorPage.ContributorEntry> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(
          new ContributorPage.ContributorEntry(
              optionalContributorLogin(row), optionalText(row, "type")));
    }
    return new ContributorPage(items, array.size() == requestedPageSize);
  }

  ContributorTotal contributorTotal(JsonNode count) {
    requireObject(count);
    return new ContributorTotal(requiredNonNegativeLong(count, "total"));
  }

  ReadmeObservation readme(JsonNode node) {
    if (isAbsentJson(node)) {
      return ReadmeObservation.absent();
    }
    requireObject(node);
    String encoding = optionalText(node, "encoding");
    String content = optionalText(node, "content");
    return ReadmeObservation.of(
        optionalText(node, "name"), optionalText(node, "sha"), decodeContent(content, encoding));
  }

  CommunityFilesObservation community(JsonNode node) {
    if (isAbsentJson(node)) {
      return CommunityFilesObservation.absent();
    }
    requireObject(node);
    JsonNode files = node.get("files");
    if (files == null || files.isNull()) {
      return new CommunityFilesObservation(true, false, false, false, false, false, false);
    }
    requireObject(files);
    return new CommunityFilesObservation(
        true,
        present(files.get("readme")),
        present(files.get("license")),
        present(files.get("code_of_conduct")) || present(files.get("code_of_conduct_file")),
        present(files.get("contributing")),
        present(files.get("issue_template")),
        present(files.get("pull_request_template")));
  }

  CommitObservation commits(JsonNode node) {
    if (isAbsentJson(node)) {
      return CommitObservation.absent();
    }
    JsonNode array = node.isArray() ? node : requireArrayNode(node);
    List<Instant> dates = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      Instant at = commitInstant(row);
      if (at != null) {
        dates.add(at);
      }
    }
    Instant latest = dates.isEmpty() ? null : dates.getFirst();
    return new CommitObservation(true, latest, dates);
  }

  ReleaseObservation release(JsonNode node) {
    if (isAbsentJson(node)) {
      return ReleaseObservation.absent();
    }
    requireObject(node);
    return new ReleaseObservation(
        true,
        Long.parseLong(requiredGithubId(node, "id")),
        optionalBoolean(node, "draft", false),
        optionalText(node, "tag_name"),
        optionalText(node, "name"),
        optionalText(node, "html_url"),
        optionalInstant(node, "published_at"),
        optionalInstant(node, "created_at"));
  }

  ReleasePage releasesPage(JsonNode data, int requestedPageSize) {
    requirePositivePageSize(requestedPageSize);
    JsonNode array = requireArrayNode(data);
    List<ReleaseObservation> items = new ArrayList<>();
    for (JsonNode row : array) {
      requireObject(row);
      items.add(release(row));
    }
    return new ReleasePage(items, array.size() == requestedPageSize);
  }

  SocialPreview socialPreview(JsonNode preview) {
    if (isAbsentJson(preview) || preview.hasNonNull("errors")) {
      return SocialPreview.unused();
    }
    requireObject(preview);
    JsonNode repository = preview.path("data").path("repository");
    if (repository.isMissingNode() || repository.isNull()) {
      return SocialPreview.unused();
    }
    requireObject(repository);
    Boolean custom =
        repository.hasNonNull("usesCustomOpenGraphImage")
                && repository.get("usesCustomOpenGraphImage").isBoolean()
            ? repository.get("usesCustomOpenGraphImage").asBoolean()
            : null;
    String url =
        repository.hasNonNull("openGraphImageUrl") && repository.get("openGraphImageUrl").isString()
            ? repository.get("openGraphImageUrl").asText()
            : null;
    return new SocialPreview(true, custom, url);
  }

  boolean contentPresent(JsonNode node) {
    if (isAbsentJson(node)) {
      return false;
    }
    if (!node.isObject()
        || !node.hasNonNull("exists")
        || !node.get("exists").isBoolean()
        || !node.get("exists").asBoolean()) {
      throw new IncompleteObservationException();
    }
    return true;
  }

  private static String decodeContent(String content, String encoding) {
    if (content == null || content.isBlank()) {
      return "";
    }
    if (encoding == null || encoding.isBlank() || "utf-8".equalsIgnoreCase(encoding)) {
      return content;
    }
    if ("base64".equalsIgnoreCase(encoding)) {
      byte[] decoded = Base64.getMimeDecoder().decode(content);
      return new String(decoded, StandardCharsets.UTF_8);
    }
    return content;
  }

  private static Instant commitInstant(JsonNode row) {
    JsonNode commit = row.get("commit");
    if (commit == null || !commit.isObject()) {
      return null;
    }
    Instant committer = nestedInstant(commit, "committer");
    if (committer != null) {
      return committer;
    }
    return nestedInstant(commit, "author");
  }

  private static Instant nestedInstant(JsonNode commit, String field) {
    JsonNode user = commit.get(field);
    if (user == null || !user.isObject() || !user.hasNonNull("date")) {
      return null;
    }
    JsonNode date = user.get("date");
    if (!date.isString()) {
      return null;
    }
    try {
      return Instant.parse(date.asText());
    } catch (DateTimeParseException error) {
      throw new IncompleteObservationException();
    }
  }

  private static String optionalContributorLogin(JsonNode row) {
    if (!row.has("login") || row.get("login").isNull()) {
      return null;
    }
    JsonNode login = row.get("login");
    if (!login.isString()) {
      throw new IncompleteObservationException();
    }
    String text = login.asText().trim();
    return text.isBlank() ? null : text;
  }
}

package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.github.CommitObservation;
import com.kholodilin.collector.model.github.CommunityFilesObservation;
import com.kholodilin.collector.model.github.ContributorPage;
import com.kholodilin.collector.model.github.ContributorTotal;
import com.kholodilin.collector.model.github.IssuePage;
import com.kholodilin.collector.model.github.LanguageBreakdown;
import com.kholodilin.collector.model.github.PopularSources;
import com.kholodilin.collector.model.github.PullPage;
import com.kholodilin.collector.model.github.ReadmeObservation;
import com.kholodilin.collector.model.github.ReleaseObservation;
import com.kholodilin.collector.model.github.ReleasePage;
import com.kholodilin.collector.model.github.RepositoryObservation;
import com.kholodilin.collector.model.github.RepositoryPage;
import com.kholodilin.collector.model.github.SearchObservation;
import com.kholodilin.collector.model.github.SocialPreview;
import com.kholodilin.collector.model.github.TrafficSeries;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Typed GitHub observation operations for assigned collection. Owns URL/GraphQL request formation
 * and delegates JSON→observation mapping; no checkpoint.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class AssignedGithubClient implements AssignedGithubSource {
  /** GitHub list page size used by assigned collection ({@code per_page}). */
  static final int PAGE_SIZE = 100;

  private final GitHubSourceReader source;
  private final ExecutionSettings settings;
  private final GitHubObservationMapper observations;
  private final JsonMapper json;

  @Override
  public int maximumPages() {
    return settings.maximumPages();
  }

  @Override
  public RepositoryObservation repository(String origin, JobRequest job) {
    return observations.repository(get(origin, job, "repository", repo(job), false));
  }

  @Override
  public ContributorPage contributorsPage(String origin, JobRequest job, int page) {
    return observations.contributors(
        get(
            origin,
            job,
            "contributors:" + page,
            pagePath(repo(job) + "/contributors?anon=true", page),
            false),
        PAGE_SIZE);
  }

  @Override
  public ContributorTotal contributorCount(String origin, JobRequest job) {
    return observations.contributorTotal(
        get(
            origin,
            job,
            "contributor-count",
            repo(job) + "/contributors?per_page=1&anon=true",
            false));
  }

  @Override
  public ReadmeObservation readme(String origin, JobRequest job) {
    return observations.readme(get(origin, job, "readme", repo(job) + "/readme", true));
  }

  @Override
  public SocialPreview socialPreview(String origin, JobRequest job) {
    String body =
        json.writeValueAsString(
            Map.of(
                "query",
                "query($owner:String!,$name:String!){repository(owner:$owner,name:$name){usesCustomOpenGraphImage openGraphImageUrl}}",
                "variables",
                Map.of("owner", job.repository().owner(), "name", job.repository().name())));
    return observations.socialPreview(
        source.fetch(origin, job, "social-preview", "POST", "/graphql", body, true));
  }

  @Override
  public CommunityFilesObservation community(String origin, JobRequest job) {
    return observations.community(
        get(origin, job, "community", repo(job) + "/community/profile", true));
  }

  @Override
  public CommitObservation latestCommit(String origin, JobRequest job) {
    return observations.commits(
        get(origin, job, "latest-commit", repo(job) + "/commits?per_page=1", true));
  }

  @Override
  public ReleaseObservation latestRelease(String origin, JobRequest job) {
    return observations.release(
        get(origin, job, "latest-release", repo(job) + "/releases/latest", true));
  }

  @Override
  public boolean contentExists(String origin, JobRequest job, String key, String relativePath) {
    return observations.contentPresent(
        get(origin, job, key, repo(job) + "/contents/" + relativePath, true));
  }

  @Override
  public IssuePage issuesPage(String origin, JobRequest job, int page) {
    return observations.issuesPage(
        get(
            origin,
            job,
            "issues:" + page,
            pagePath(repo(job) + "/issues?state=all&sort=created&direction=desc", page),
            false),
        PAGE_SIZE);
  }

  @Override
  public PullPage pullsPage(String origin, JobRequest job, int page) {
    return observations.pullsPage(
        get(
            origin,
            job,
            "pulls:" + page,
            pagePath(repo(job) + "/pulls?state=all&sort=created&direction=desc", page),
            false),
        PAGE_SIZE);
  }

  @Override
  public ReleasePage releasesPage(String origin, JobRequest job, int page) {
    return observations.releasesPage(
        get(origin, job, "releases:" + page, pagePath(repo(job) + "/releases", page), false),
        PAGE_SIZE);
  }

  @Override
  public CommitObservation readmeCommits(String origin, JobRequest job, String readmeName) {
    return observations.commits(
        get(
            origin,
            job,
            "readme-commit",
            repo(job)
                + "/commits?per_page=1&path="
                + URLEncoder.encode(readmeName, StandardCharsets.UTF_8),
            true));
  }

  @Override
  public RepositoryPage accessibleRepositoriesPage(String origin, JobRequest job, int page) {
    return observations.repositoriesPage(
        get(
            origin,
            job,
            "accessible-repositories:" + page,
            pagePath(
                "/user/repos?affiliation=owner,collaborator,organization_member&sort=full_name",
                page),
            false),
        PAGE_SIZE);
  }

  public List<RepositoryObservation> ownedRepositories(RepositoryPage page, String ownerLogin) {
    return observations.ownedRepositories(page, ownerLogin);
  }

  @Override
  public TrafficSeries views(String origin, JobRequest job) {
    return observations.views(get(origin, job, "views", repo(job) + "/traffic/views", false));
  }

  @Override
  public TrafficSeries clones(String origin, JobRequest job) {
    return observations.clones(get(origin, job, "clones", repo(job) + "/traffic/clones", false));
  }

  @Override
  public LanguageBreakdown languages(String origin, JobRequest job) {
    return observations.languages(get(origin, job, "languages", repo(job) + "/languages", false));
  }

  @Override
  public PopularSources referrers(String origin, JobRequest job) {
    return observations.referrers(
        get(origin, job, "sources", repo(job) + "/traffic/popular/referrers", false));
  }

  @Override
  public PopularSources popularPaths(String origin, JobRequest job) {
    return observations.popularPaths(
        get(origin, job, "sources", repo(job) + "/traffic/popular/paths", false));
  }

  @Override
  public SearchObservation search(String origin, JobRequest job, String checkpointKey) {
    return observations.search(
        get(origin, job, checkpointKey, searchPath(job), false), job.repository().githubId());
  }

  private JsonNode get(String origin, JobRequest job, String key, String path, boolean optional) {
    return source.fetch(origin, job, key, "GET", path, null, optional);
  }

  private String searchPath(JobRequest job) {
    int limit = job.parameters().resultLimit() == null ? 50 : job.parameters().resultLimit();
    String query = job.parameters().query();
    if (job.parameters().publicOnly()) query = query + " is:public";
    String path =
        "/search/repositories?q="
            + URLEncoder.encode(query, StandardCharsets.UTF_8)
            + "&per_page="
            + limit;
    String sort = job.parameters().sort();
    if (sort != null && !sort.isBlank())
      path +=
          "&sort="
              + URLEncoder.encode(sort, StandardCharsets.UTF_8)
              + "&order="
              + URLEncoder.encode(
                  Objects.requireNonNullElse(job.parameters().order(), "desc"),
                  StandardCharsets.UTF_8);
    return path;
  }

  private String repo(JobRequest job) {
    return "/repos/"
        + UriUtils.encodePathSegment(job.repository().owner(), StandardCharsets.UTF_8)
        + "/"
        + UriUtils.encodePathSegment(job.repository().name(), StandardCharsets.UTF_8);
  }

  private String pagePath(String path, int page) {
    return path + (path.contains("?") ? "&" : "?") + "per_page=" + PAGE_SIZE + "&page=" + page;
  }
}

package com.kholodilin.repogrowth.portfolio.controller;

import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay;
import com.kholodilin.repogrowth.collection.model.CollectionProgressOverlay.JobView;
import com.kholodilin.repogrowth.collection.service.AdminCollectionProgress;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.ActiveCollection;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.JobStatus;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse.RepositoryRow;
import com.kholodilin.repogrowth.portfolio.service.PortfolioDashboardService;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Portfolio/dashboard composite reads on the unified resource API (no {@code /admin} prefix). */
@RestController
@RequestMapping("/api/v1")
public class PortfolioDashboardController {

  @Autowired(required = false)
  private AdminCollectionProgress progress;

  private final PortfolioDashboardService dashboard;
  private final CurrentUserAccess currentUser;
  private final OwnerAccessPolicy ownerAccess;

  public PortfolioDashboardController(
      PortfolioDashboardService dashboard,
      CurrentUserAccess currentUser,
      OwnerAccessPolicy ownerAccess) {
    this.dashboard = dashboard;
    this.currentUser = currentUser;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping("/dashboard")
  public DashboardResponse dashboard(
      @RequestParam(defaultValue = "7d") String period,
      @RequestParam(required = false) String owner,
      Authentication authentication) {
    var scope =
        dashboard.dashboard(
            period,
            owner,
            currentUser.canSeePrivateRepositories(),
            ownerAccess.administeredOwnerIds(authentication));
    return progress == null
        ? scope.response()
        : merge(scope.response(), scope.collectionRepositoryIds(), progress);
  }

  @GetMapping("/portfolio")
  public PortfolioDashboardService.PortfolioSnapshot portfolio(
      @RequestParam(defaultValue = "7d") String period) {
    return dashboard.portfolio(period, currentUser.canSeePrivateRepositories());
  }

  private static DashboardResponse merge(
      DashboardResponse dashboard,
      Set<Long> collectionRepositoryIds,
      AdminCollectionProgress progress) {
    if (collectionRepositoryIds.isEmpty()) {
      return dashboard;
    }
    CollectionProgressOverlay overlay =
        progress.forRepositories(List.copyOf(collectionRepositoryIds));
    if (overlay.active() == null && overlay.jobsByRepository().isEmpty()) {
      return dashboard;
    }
    ActiveCollection active =
        overlay.active() == null
            ? dashboard.activeCollection()
            : new ActiveCollection(
                overlay.active().status(),
                overlay.active().successfulJobs(),
                overlay.active().plannedJobs());
    List<RepositoryRow> repositories = new ArrayList<>(dashboard.repositories().size());
    for (RepositoryRow row : dashboard.repositories()) {
      List<JobView> jobs =
          collectionRepositoryIds.contains(row.id())
              ? overlay.jobsByRepository().get(row.id())
              : null;
      if (jobs == null || jobs.isEmpty()) {
        repositories.add(row);
        continue;
      }
      repositories.add(
          new RepositoryRow(
              row.id(),
              row.fullName(),
              row.visitors(),
              row.views(),
              row.clones(),
              row.stars(),
              row.forks(),
              row.growthPercent(),
              "RUNNING",
              jobs.stream()
                  .map(job -> new JobStatus(job.jobType(), job.status(), job.errorMessage()))
                  .toList(),
              row.archived(),
              row.activityAt(),
              row.activityStatus(),
              row.discoverabilityPassed(),
              row.discoverabilityTotal(),
              row.accessible(),
              row.trafficPermissionMissing(),
              row.trafficNotice()));
    }
    return new DashboardResponse(
        dashboard.period(),
        dashboard.from(),
        dashboard.to(),
        dashboard.lastSyncAt(),
        dashboard.state(),
        dashboard.partialData(),
        dashboard.collectionWarning(),
        active,
        dashboard.summary(),
        dashboard.traffic(),
        List.copyOf(repositories),
        dashboard.highlights(),
        dashboard.stats());
  }
}

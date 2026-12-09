package com.kholodilin.repogrowth.collection.api;

import com.kholodilin.repogrowth.collection.domain.CollectionJob;
import com.kholodilin.repogrowth.collection.domain.CollectionRun;
import com.kholodilin.repogrowth.collection.persistence.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.persistence.CollectionRunJdbcRepository;
import com.kholodilin.repogrowth.collection.planner.CollectionPlanner;
import com.kholodilin.repogrowth.collection.planner.DailyPlanner;
import com.kholodilin.repogrowth.collection.planner.PlanningWindow;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.config.GitHubProperties;
import com.kholodilin.repogrowth.github.client.GitHubClient;
import com.kholodilin.repogrowth.github.exception.GitHubException;
import com.kholodilin.repogrowth.repository.application.RepositoryService;
import com.kholodilin.repogrowth.search.application.SearchQueryService;
import com.kholodilin.repogrowth.topic.application.TopicWatchSync;
import com.kholodilin.repogrowth.topic.planner.TopicPlanner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CollectionController {

    private final CollectionPlanner collectionPlanner;
    private final PlanningWindow planningWindow;
    private final DailyPlanner dailyPlanner;
    private final RepositoryService repositoryService;
    private final CollectionRunJdbcRepository runRepository;
    private final CollectionJobJdbcRepository jobRepository;
    private final GitHubProperties gitHubProperties;
    private final GitHubClient gitHubClient;
    private final SearchQueryService searchQueryService;
    private final TopicWatchSync topicWatchSync;
    private final TopicPlanner topicPlanner;

    @PostMapping("/repositories/{id}/collect")
    public CollectionRunResponse collect(@PathVariable long id) {
        if (!gitHubProperties.tokenConfigured()) {
            throw GitHubException.auth(401, "GitHub token is not configured");
        }
        if (gitHubClient.tokenRejected()) {
            throw GitHubException.auth(401, "GitHub rejected the token");
        }
        repositoryService.get(id);
        LocalDate businessDate = planningWindow.businessDate();
        log.info("Manual collect requested repositoryId={} businessDate={}", id, businessDate);
        CollectionRun run = collectionPlanner.planRepository(id, businessDate, true);
        searchQueryService.runAll(id);
        topicWatchSync.sync(id);
        topicPlanner.planRepository(id, businessDate);
        log.info("Manual collect queued repositoryId={} collectionRunId={}", id, run.id());
        return toResponse(run);
    }

    @PostMapping("/collection/plan")
    public DailyPlanner.PlannerResult plan() {
        log.info("Manual daily plan requested");
        DailyPlanner.PlannerResult result = dailyPlanner.planNow(true);
        log.info(
                "Manual daily plan finished businessDate={} collectionRepos={} searchQueries={} topicWatches={}",
                result.businessDate(),
                result.collectionRepositories(),
                result.searchQueries(),
                result.topicWatches()
        );
        return result;
    }

    @GetMapping("/collection-runs/{id}")
    public CollectionRunResponse getRun(@PathVariable long id) {
        CollectionRun run = runRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Collection run not found"));
        return toResponse(run);
    }

    public CollectionRunResponse toResponse(CollectionRun run) {
        List<CollectionJob> jobs = jobRepository.findByRun(run.id());
        return new CollectionRunResponse(
                run.id(),
                run.repositoryId(),
                run.businessDate().toString(),
                run.status().name(),
                run.plannedJobs(),
                run.successfulJobs(),
                run.failedJobs(),
                run.createdAt(),
                run.completedAt(),
                jobs.stream().map(job -> new CollectionJobResponse(
                        job.id(),
                        job.jobType().name(),
                        job.status().name(),
                        job.attempt(),
                        job.errorCode(),
                        job.errorMessage(),
                        job.startedAt(),
                        job.completedAt()
                )).toList()
        );
    }

    public record CollectionRunResponse(
            long id,
            long repositoryId,
            String businessDate,
            String status,
            int plannedJobs,
            int successfulJobs,
            int failedJobs,
            java.time.Instant createdAt,
            java.time.Instant completedAt,
            List<CollectionJobResponse> jobs
    ) {
    }

    public record CollectionJobResponse(
            long id,
            String jobType,
            String status,
            int attempt,
            String errorCode,
            String errorMessage,
            java.time.Instant startedAt,
            java.time.Instant completedAt
    ) {
    }
}

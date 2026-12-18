package com.kholodilin.repogrowth.topics.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.common.util.PublicRankPublication;
import com.kholodilin.repogrowth.topics.model.TopicResult;
import com.kholodilin.repogrowth.topics.repository.TopicResultJdbcRepository;
import com.kholodilin.repogrowth.topics.repository.TopicRunJdbcRepository;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Topics-owned persistence for TOPIC_WATCH collector snapshots. */
@RequiredArgsConstructor
@Service
public class TopicRankApply {
  private final TopicRunJdbcRepository topicRuns;
  private final TopicResultJdbcRepository topicResults;

  @Transactional
  public long applySuccess(long targetId, long repositoryId, JobRequest job, Snapshot snapshot) {
    topicRuns.insertIgnore(targetId, repositoryId, job.businessDate());
    long run = topicRuns.find(targetId, job.businessDate()).orElseThrow().id();
    List<RankedRepository> rankings = PublicRankPublication.publishableRankings(job, snapshot);
    List<TopicResult> rows = new ArrayList<>();
    for (RankedRepository item : rankings) {
      rows.add(
          new TopicResult(
              null,
              run,
              item.position(),
              Long.parseLong(item.githubId()),
              item.fullName(),
              item.ownerLogin() == null ? "" : item.ownerLogin(),
              Math.toIntExact(item.stars()),
              0,
              Math.toIntExact(item.forks()),
              item.language(),
              item.description(),
              item.htmlUrl()));
    }
    topicResults.replaceAll(run, rows);
    Integer tracked = PublicRankPublication.trackedAfterFilter(snapshot, rankings);
    topicRuns.markSuccess(run, Math.toIntExact(snapshot.totalResults()), tracked);
    topicRuns.updateSnapshotScope(
        run, snapshot.observedAt(), PublicRankPublication.publicScope(job, snapshot, rankings));
    return run;
  }

  @Transactional
  public void applyFailure(
      long targetId, long repositoryId, JobRequest job, String code, String message) {
    topicRuns.upsertFailed(targetId, repositoryId, job.businessDate(), code, message);
  }
}

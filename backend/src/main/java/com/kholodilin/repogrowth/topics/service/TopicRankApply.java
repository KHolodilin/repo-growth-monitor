package com.kholodilin.repogrowth.topics.service;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.repogrowth.topics.model.TopicResult;
import com.kholodilin.repogrowth.topics.repository.TopicResultJdbcRepository;
import com.kholodilin.repogrowth.topics.repository.TopicRunJdbcRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Topics-owned persistence for TOPIC_WATCH collector snapshots. */
@Service
public class TopicRankApply {
  private final TopicRunJdbcRepository topicRuns;
  private final TopicResultJdbcRepository topicResults;

  public TopicRankApply(TopicRunJdbcRepository topicRuns, TopicResultJdbcRepository topicResults) {
    this.topicRuns = topicRuns;
    this.topicResults = topicResults;
  }

  @Transactional
  public long applySuccess(long targetId, long repositoryId, JobRequest job, Snapshot snapshot) {
    topicRuns.insertIgnore(targetId, repositoryId, job.businessDate());
    long run = topicRuns.find(targetId, job.businessDate()).orElseThrow().id();
    List<TopicResult> rows = new ArrayList<>();
    for (RankedRepository item : snapshot.rankings()) {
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
    topicRuns.markSuccess(
        run, Math.toIntExact(snapshot.totalResults()), snapshot.trackedPosition());
    boolean publicRows =
        job.parameters().publicOnly() && Boolean.TRUE.equals(snapshot.publicScopeVerified());
    topicRuns.updateSnapshotScope(run, snapshot.observedAt(), publicRows);
    return run;
  }

  @Transactional
  public void applyFailure(
      long targetId, long repositoryId, JobRequest job, String code, String message) {
    topicRuns.upsertFailed(targetId, repositoryId, job.businessDate(), code, message);
  }
}

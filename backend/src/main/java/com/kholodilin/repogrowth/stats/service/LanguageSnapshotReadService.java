package com.kholodilin.repogrowth.stats.service;

import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import com.kholodilin.repogrowth.stats.repository.LanguageSnapshotRepository;
import java.util.Collection;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class LanguageSnapshotReadService {
  private final LanguageSnapshotRepository snapshots;

  public Map<Long, RepositoryLanguageSnapshot> latestSuccessByRepositoryIds(
      Collection<Long> repositoryIds) {
    return snapshots.findLatestSuccessByRepositoryIds(repositoryIds);
  }
}

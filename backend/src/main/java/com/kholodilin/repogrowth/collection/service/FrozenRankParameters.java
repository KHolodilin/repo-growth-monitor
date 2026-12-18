package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.repogrowth.collection.util.PreviouslyInTopPolicy;
import com.kholodilin.repogrowth.common.model.CollectorSearchSettings;
import com.kholodilin.repogrowth.common.model.PriorTrackedRank;
import com.kholodilin.repogrowth.search.model.SearchQuery;
import com.kholodilin.repogrowth.topics.model.TopicWatch;

/** Freezes previous-in-top onto a search or topic task without growing request creation. */
final class FrozenRankParameters {
  private FrozenRankParameters() {}

  static Parameters topic(TopicWatch watch, PriorTrackedRank prior, boolean knownPublic) {
    return new Parameters(
        watch.searchQuery(),
        watch.topic(),
        watch.language(),
        watch.resultLimit(),
        watch.sort(),
        watch.sortOrder(),
        knownPublic,
        inTop(watch.resultLimit(), prior));
  }

  static Parameters search(
      SearchQuery query,
      CollectorSearchSettings search,
      PriorTrackedRank prior,
      boolean knownPublic) {
    return new Parameters(
        query.query(),
        null,
        null,
        query.resultLimit(),
        search.githubSort(),
        search.githubOrder(),
        knownPublic,
        inTop(query.resultLimit(), prior));
  }

  private static boolean inTop(int resultLimit, PriorTrackedRank prior) {
    int limit = resultLimit > 0 ? resultLimit : 50;
    return PreviouslyInTopPolicy.freeze(prior.hadSuccessfulRun(), prior.position(), limit);
  }
}

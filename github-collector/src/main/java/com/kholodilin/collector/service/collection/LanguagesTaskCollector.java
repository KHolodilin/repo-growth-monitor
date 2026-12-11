package com.kholodilin.collector.service.collection;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytes;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import com.kholodilin.collector.integration.github.AssignedGithubSource;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CollectionDraft;
import com.kholodilin.collector.model.github.LanguageBreakdown;
import com.kholodilin.collector.service.ObservationCheckpoint;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** {@code LANGUAGES} collector — GitHub language → byte breakdown for one repository. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class LanguagesTaskCollector {
  private final ObservationCheckpoint checkpoint;
  private final AssignedGithubSource github;

  public void collect(
      CollectionContext context, String origin, JobRequest job, CollectionDraft draft) {
    LanguageBreakdown breakdown =
        checkpoint.get(
            context, "languages", LanguageBreakdown.class, () -> github.languages(origin, job));
    List<LanguageBytes> entries = new ArrayList<>(breakdown.bytesByLanguage().size());
    for (Map.Entry<String, Long> entry : breakdown.bytesByLanguage().entrySet()) {
      entries.add(new LanguageBytes(entry.getKey(), entry.getValue()));
    }
    draft.languages = new LanguageBytesObservation(entries);
  }
}

package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.common.model.SearchSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class ActivityClassifier {

  private final SearchSettings searchSettings;
  private final Clock clock;

  public ActivityClassifier(SearchSettings searchSettings, Clock clock) {
    this.searchSettings = searchSettings;
    this.clock = clock;
  }

  public ActivityStatus classify(Instant activityAt) {
    return classify(false, activityAt);
  }

  public ActivityStatus classify(boolean archived, Instant activityAt) {
    if (archived) {
      return ActivityStatus.ARCHIVED;
    }
    if (activityAt == null) {
      return ActivityStatus.UNKNOWN;
    }
    long days = Duration.between(activityAt, Instant.now(clock)).toDays();
    if (days <= searchSettings.activity().activeDays()) {
      return ActivityStatus.ACTIVE;
    }
    if (days <= searchSettings.activity().lowActivityDays()) {
      return ActivityStatus.LOW_ACTIVITY;
    }
    return ActivityStatus.INACTIVE;
  }
}

package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.model.ActivitySettings;
import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class ActivityClassifier {

  private final ActivitySettings activitySettings;
  private final Clock clock;

  public ActivityClassifier(ActivitySettings activitySettings, Clock clock) {
    this.activitySettings = activitySettings;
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
    if (days <= activitySettings.activeDays()) {
      return ActivityStatus.ACTIVE;
    }
    if (days <= activitySettings.lowActivityDays()) {
      return ActivityStatus.LOW_ACTIVITY;
    }
    return ActivityStatus.INACTIVE;
  }
}

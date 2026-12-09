package com.kholodilin.repogrowth.administration.util;

import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import com.kholodilin.repogrowth.common.model.PublicationSettings;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/** Validates publication policy updates before flags are written. */
public final class PublicationPolicyGuard {
  private PublicationPolicyGuard() {}

  public static void requirePublishable(
      Map<String, Object> row,
      PublicationPolicy policy,
      PublicationSettings settings,
      Clock clock) {
    if (policy.dashboard() && !PublicRoutes.owner((String) row.get("login")))
      throw ApiException.validation("Owner conflicts with reserved public namespace");
    if (policy.dashboard()) {
      requireVerifiedPublic(row, settings, clock);
    }
  }

  private static void requireVerifiedPublic(
      Map<String, Object> row, PublicationSettings settings, Clock clock) {
    Instant checked = (Instant) row.get("visibility_verified_at");
    Instant now = clock.instant();
    if (!"PUBLIC".equals(row.get("visibility"))
        || checked == null
        || checked.plus(settings.verificationMaxAge()).isBefore(now)
        || checked.isAfter(now))
      throw ApiException.validation("Verified public visibility is required before publication");
  }
}

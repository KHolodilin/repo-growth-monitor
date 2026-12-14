package com.kholodilin.collector.integration.delivery;

import com.kholodilin.collector.model.DeliveryOutcome;

/** Transport contract for one terminal result delivery attempt; callers see only the outcome. */
public interface ResultDeliveryTransport {
  DeliveryOutcome deliver(String origin, String destinationRef, String payload);
}

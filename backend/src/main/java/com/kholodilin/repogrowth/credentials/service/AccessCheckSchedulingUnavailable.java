package com.kholodilin.repogrowth.credentials.service;

/** Signals that an access-check job cannot be scheduled (orchestration off / no collector). */
public final class AccessCheckSchedulingUnavailable extends RuntimeException {

  public AccessCheckSchedulingUnavailable(String message) {
    super(message);
  }
}

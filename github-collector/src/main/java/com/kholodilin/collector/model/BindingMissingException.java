package com.kholodilin.collector.model;

/** Token grant refused because the assignment's binding number is no longer authorized. */
public final class BindingMissingException extends RuntimeException {
  public static final String CODE = "BINDING_MISSING";

  public BindingMissingException() {
    super("Collection cancelled: binding number is missing");
  }

  public String code() {
    return CODE;
  }
}

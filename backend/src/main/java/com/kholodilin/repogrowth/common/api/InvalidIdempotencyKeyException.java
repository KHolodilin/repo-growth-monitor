package com.kholodilin.repogrowth.common.api;

public final class InvalidIdempotencyKeyException extends IllegalArgumentException {
  public InvalidIdempotencyKeyException() {
    super("Idempotency-Key must contain 1..128 ASCII token characters");
  }
}

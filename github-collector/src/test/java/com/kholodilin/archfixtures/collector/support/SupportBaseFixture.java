package com.kholodilin.archfixtures.collector.support;

import org.junit.jupiter.api.BeforeEach;

/** Legal ArchUnit fixture: an abstract support base with lifecycle hooks but no own tests. */
public abstract class SupportBaseFixture {
  protected int prepared;

  @BeforeEach
  void prepare() {
    prepared++;
  }
}

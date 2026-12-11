package com.kholodilin.repogrowth.architecture.fixtures.supportok;

import com.kholodilin.repogrowth.architecture.ArchitectureFixture;
import org.junit.jupiter.api.BeforeEach;

/** Legal support-shaped fixture: an abstract base with lifecycle hooks but no own tests. */
@ArchitectureFixture("legal: abstract support base without tests")
public abstract class AbstractSupportBaseFixture {
  protected int prepared;

  @BeforeEach
  void prepare() {
    prepared++;
  }
}

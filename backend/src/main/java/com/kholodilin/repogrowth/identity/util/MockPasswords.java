package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.model.MockUserDefinition;

/** Pure password comparison for mock user definitions. */
public final class MockPasswords {

  private MockPasswords() {}

  public static boolean matches(MockUserDefinition definition, String submittedPassword) {
    return definition.password() != null && definition.password().equals(submittedPassword);
  }
}

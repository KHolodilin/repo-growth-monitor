package com.kholodilin.repogrowth.architecture;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a test-source class that exists only to prove an ArchUnit rule accepts or rejects a shape.
 * Annotated classes are imported explicitly by effectiveness checks, are never Surefire suites
 * (simple name ends with {@code Fixture}) and are exempt only from the test-source placement rules,
 * because some of them deliberately sit in unknown modules or unagreed layers.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ArchitectureFixture {
  /** What the fixture demonstrates, e.g. "illegal: foreign repository via Supplier". */
  String value();
}

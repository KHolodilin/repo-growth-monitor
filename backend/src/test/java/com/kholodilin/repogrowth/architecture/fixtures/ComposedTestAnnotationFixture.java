package com.kholodilin.repogrowth.architecture.fixtures;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Test;

/** Composed annotation meta-annotated with {@code @Test} for executable-test detection checks. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Test
public @interface ComposedTestAnnotationFixture {}

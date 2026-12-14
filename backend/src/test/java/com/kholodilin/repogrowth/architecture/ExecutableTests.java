package com.kholodilin.repogrowth.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Detects JUnit Jupiter executable test methods by annotation rather than by class-name suffix:
 * {@code @Test}, {@code @ParameterizedTest}, {@code @RepeatedTest}, {@code @TestFactory} and
 * {@code @TestTemplate}, directly or through composed (meta-)annotations. Concrete classes also
 * count inherited test methods; abstract bases and interfaces count only their own declarations.
 */
public final class ExecutableTests {
  static final List<String> TEST_ANNOTATIONS =
      List.of(
          "org.junit.jupiter.api.Test",
          "org.junit.jupiter.params.ParameterizedTest",
          "org.junit.jupiter.api.RepeatedTest",
          "org.junit.jupiter.api.TestFactory",
          "org.junit.jupiter.api.TestTemplate");

  private ExecutableTests() {}

  public static boolean isExecutableTestMethod(JavaMethod method) {
    for (String annotation : TEST_ANNOTATIONS) {
      if (method.isAnnotatedWith(annotation) || method.isMetaAnnotatedWith(annotation)) {
        return true;
      }
    }
    return false;
  }

  /** Executable test methods JUnit would run for this class (own, plus inherited if concrete). */
  public static Set<JavaMethod> executableTestMethods(JavaClass javaClass) {
    Set<JavaMethod> out = new LinkedHashSet<>();
    for (JavaMethod method : javaClass.getMethods()) {
      if (isExecutableTestMethod(method)) {
        out.add(method);
      }
    }
    boolean concrete =
        !javaClass.isInterface()
            && !javaClass.isAnnotation()
            && !javaClass.getModifiers().contains(JavaModifier.ABSTRACT);
    if (concrete) {
      for (JavaMethod method : javaClass.getAllMethods()) {
        if (isExecutableTestMethod(method)) {
          out.add(method);
        }
      }
    }
    return out;
  }

  public static DescribedPredicate<JavaClass> containExecutableTests() {
    return DescribedPredicate.describe(
        "contain executable JUnit test methods", c -> !executableTestMethods(c).isEmpty());
  }

  public static ArchCondition<JavaClass> notDeclareOrInheritExecutableTests() {
    return new ArchCondition<>("not declare or inherit executable JUnit test methods") {
      @Override
      public void check(JavaClass javaClass, ConditionEvents events) {
        for (JavaMethod method : executableTestMethods(javaClass)) {
          events.add(
              SimpleConditionEvent.violated(
                  javaClass,
                  javaClass.getName()
                      + " hosts executable test "
                      + method.getFullName()
                      + " in "
                      + method.getOwner().getName()));
        }
      }
    };
  }
}

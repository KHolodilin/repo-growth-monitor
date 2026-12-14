package com.kholodilin.repogrowth.architecture;

import static com.kholodilin.repogrowth.architecture.ModulePackages.functionalModule;
import static com.kholodilin.repogrowth.architecture.ModulePackages.isRepository;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Fails when a business-module class references a repository owned by another module. Uses the full
 * ArchUnit dependency set (fields, signatures, generics, inheritance, class literals, calls,
 * annotations, nested types) rather than raw field/parameter types alone.
 */
public final class ForeignRepositoryCondition extends ArchCondition<JavaClass> {
  public ForeignRepositoryCondition() {
    super("not depend on repositories owned by another functional module");
  }

  @Override
  public void check(JavaClass javaClass, ConditionEvents events) {
    String owner = functionalModule(javaClass);
    if (owner == null) {
      return;
    }
    for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
      for (JavaClass target : involvedClasses(dependency.getTargetClass())) {
        rejectIfForeign(javaClass, owner, target, events);
      }
    }
  }

  private static void rejectIfForeign(
      JavaClass source, String owner, JavaClass target, ConditionEvents events) {
    if (!isRepository(target)) {
      return;
    }
    String targetModule = functionalModule(target);
    if (targetModule != null && !targetModule.equals(owner)) {
      events.add(
          SimpleConditionEvent.violated(
              source,
              source.getName()
                  + " depends on foreign repository "
                  + target.getName()
                  + " owned by "
                  + targetModule));
    }
  }

  /** Target erasure plus array component and enclosing types. */
  static Set<JavaClass> involvedClasses(JavaClass target) {
    Set<JavaClass> out = new LinkedHashSet<>();
    collect(target, out);
    return out;
  }

  private static void collect(JavaClass type, Set<JavaClass> out) {
    if (type == null || !out.add(type)) {
      return;
    }
    type.tryGetComponentType().ifPresent(component -> collect(component, out));
    type.getEnclosingClass().ifPresent(enclosing -> collect(enclosing, out));
    for (JavaClass involved : type.getAllInvolvedRawTypes()) {
      collect(involved, out);
    }
  }
}

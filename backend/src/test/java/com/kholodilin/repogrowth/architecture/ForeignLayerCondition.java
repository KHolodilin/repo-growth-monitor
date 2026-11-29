package com.kholodilin.repogrowth.architecture;

import static com.kholodilin.repogrowth.architecture.ModulePackages.functionalModule;
import static com.kholodilin.repogrowth.architecture.ModulePackages.isLayer;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Fails when a business-module class references controller/integration (or another named layer) of
 * another module. Uses the full ArchUnit dependency set.
 */
public final class ForeignLayerCondition extends ArchCondition<JavaClass> {
  private final String layer;

  public ForeignLayerCondition(String layer, String description) {
    super(description);
    this.layer = layer;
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

  private void rejectIfForeign(
      JavaClass source, String owner, JavaClass target, ConditionEvents events) {
    if (!isLayer(target, layer)) {
      return;
    }
    String targetModule = functionalModule(target);
    if (targetModule != null && !targetModule.equals(owner)) {
      events.add(
          SimpleConditionEvent.violated(
              source,
              source.getName()
                  + " depends on foreign "
                  + layer
                  + " "
                  + target.getName()
                  + " owned by "
                  + targetModule));
    }
  }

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

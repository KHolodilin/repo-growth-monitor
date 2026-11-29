package com.kholodilin.repogrowth.architecture;

import static com.kholodilin.repogrowth.architecture.ModulePackages.functionalModule;
import static com.kholodilin.repogrowth.architecture.ModulePackages.isLayer;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/** Fails when a business-module class references controller/integration of another module. */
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
    for (JavaField field : javaClass.getAllFields()) {
      rejectIfForeign(javaClass, owner, field.getRawType(), events);
    }
    for (JavaConstructor constructor : javaClass.getConstructors()) {
      for (JavaClass parameter : constructor.getRawParameterTypes()) {
        rejectIfForeign(javaClass, owner, parameter, events);
      }
    }
    for (JavaMethod method : javaClass.getMethods()) {
      rejectIfForeign(javaClass, owner, method.getRawReturnType(), events);
      for (JavaClass parameter : method.getRawParameterTypes()) {
        rejectIfForeign(javaClass, owner, parameter, events);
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
}

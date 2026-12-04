package com.kholodilin.repogrowth.architecture;

import com.kholodilin.repogrowth.architecture.ModulePackages.Area;
import com.kholodilin.repogrowth.architecture.ModulePackages.AreaKind;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/**
 * Every production class under {@link ModulePackages#ROOT} belongs to a known area (business
 * module, technical area or the entry point) and sits in an agreed layer package. Unknown areas are
 * violations, never silently skipped.
 */
public final class KnownAreaLayerCondition extends ArchCondition<JavaClass> {
  public KnownAreaLayerCondition() {
    super("belong to a known area and an agreed layer");
  }

  @Override
  public void check(JavaClass javaClass, ConditionEvents events) {
    Area area = ModulePackages.area(javaClass);
    if (area.kind() == AreaKind.UNKNOWN) {
      events.add(
          SimpleConditionEvent.violated(
              javaClass,
              javaClass.getName()
                  + " resides in unknown area '"
                  + area.name()
                  + "'; known: "
                  + ModulePackages.BUSINESS_MODULES
                  + " + "
                  + ModulePackages.TECHNICAL_AREAS));
      return;
    }
    if (!ModulePackages.hasAgreedLayer(javaClass)) {
      events.add(
          SimpleConditionEvent.violated(
              javaClass,
              javaClass.getName()
                  + " in area '"
                  + area.name()
                  + "' is not in an agreed layer package"));
    }
  }
}

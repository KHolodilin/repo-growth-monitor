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
 * Fails on any dependency from one functional business module to another that is not listed in
 * {@link CrossModuleContracts#ALLOWED}. Targets in foreign repository/controller/integration layers
 * are reported by {@link ForeignRepositoryCondition} and {@link ForeignLayerCondition} instead.
 */
public final class CrossModuleContractCondition extends ArchCondition<JavaClass> {
  public CrossModuleContractCondition() {
    super("depend on other business modules only through CrossModuleContracts");
  }

  @Override
  public void check(JavaClass javaClass, ConditionEvents events) {
    String owner = functionalModule(javaClass);
    if (owner == null) {
      return;
    }
    Set<String> reported = new LinkedHashSet<>();
    for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
      for (JavaClass target :
          ForeignRepositoryCondition.involvedClasses(dependency.getTargetClass())) {
        String targetModule = functionalModule(target);
        if (targetModule == null
            || targetModule.equals(owner)
            || isLayer(target, "repository")
            || isLayer(target, "controller")
            || isLayer(target, "integration")
            || CrossModuleContracts.permits(owner, target)) {
          continue;
        }
        String targetName = CrossModuleContracts.outermost(target).getName();
        if (reported.add(targetName)) {
          events.add(
              SimpleConditionEvent.violated(
                  javaClass,
                  javaClass.getName()
                      + " violates cross-module contract "
                      + owner
                      + " -> "
                      + targetModule
                      + ": "
                      + targetName
                      + " is not allowlisted in CrossModuleContracts"));
        }
      }
    }
  }
}

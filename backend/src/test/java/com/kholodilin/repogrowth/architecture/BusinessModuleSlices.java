package com.kholodilin.repogrowth.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;

/**
 * One slice per functional business module. Technical areas ({@code common}), the entry point and
 * unknown areas are ignored here because the area-membership rule rejects unknown packages.
 */
public final class BusinessModuleSlices implements SliceAssignment {
  public static final BusinessModuleSlices INSTANCE = new BusinessModuleSlices();

  private BusinessModuleSlices() {}

  @Override
  public SliceIdentifier getIdentifierOf(JavaClass javaClass) {
    String module = ModulePackages.functionalModule(javaClass);
    return module == null ? SliceIdentifier.ignore() : SliceIdentifier.of(module);
  }

  @Override
  public String getDescription() {
    return "functional business modules under " + ModulePackages.ROOT;
  }
}

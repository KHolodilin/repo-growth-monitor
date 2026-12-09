package com.kholodilin.demoseed;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Thin layered CLI: main → configuration → service → repository. No controllers / web stack. */
@AnalyzeClasses(
    packages = "com.kholodilin.demoseed",
    importOptions = ImportOption.DoNotIncludeTests.class)
class DemoSeedArchitectureTest {

  private static final String ROOT = "com.kholodilin.demoseed";
  private static final String CONFIGURATION = ROOT + ".configuration..";
  private static final String SERVICE = ROOT + ".service..";
  private static final String REPOSITORY = ROOT + ".repository..";

  private static final DescribedPredicate<JavaClass> APPLICATION =
      DescribedPredicate.describe(
          "DemoSeedApplication entrypoint",
          c -> c.getPackageName().equals(ROOT) && c.getSimpleName().equals("DemoSeedApplication"));

  @ArchTest
  static final ArchRule layers =
      layeredArchitecture()
          .consideringAllDependencies()
          .layer("Application")
          .definedBy(APPLICATION)
          .layer("Configuration")
          .definedBy(CONFIGURATION)
          .layer("Service")
          .definedBy(SERVICE)
          .layer("Repository")
          .definedBy(REPOSITORY)
          .whereLayer("Application")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Configuration")
          .mayOnlyBeAccessedByLayers("Application", "Service")
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Application")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service");

  @ArchTest
  static final ArchRule noControllers =
      noClasses()
          .that()
          .resideInAPackage(ROOT + "..")
          .should()
          .haveSimpleNameEndingWith("Controller")
          .orShould()
          .resideInAPackage("..controller..")
          .because("demo-seed is a JDBC oneshot, not an HTTP service");
}

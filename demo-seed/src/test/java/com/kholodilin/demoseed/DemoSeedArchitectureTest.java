package com.kholodilin.demoseed;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.context.annotation.Bean;

/**
 * Thin layered CLI: main → configuration → service → repository (+ shared model). No controllers /
 * web stack.
 */
@AnalyzeClasses(
    packages = "com.kholodilin.demoseed",
    importOptions = ImportOption.DoNotIncludeTests.class)
class DemoSeedArchitectureTest {

  private static final String ROOT = "com.kholodilin.demoseed";
  private static final String CONFIGURATION = ROOT + ".configuration..";
  private static final String MODEL = ROOT + ".model..";
  private static final String SERVICE = ROOT + ".service..";
  private static final String REPOSITORY = ROOT + ".repository..";

  private static final DescribedPredicate<JavaClass> APPLICATION =
      DescribedPredicate.describe(
          "demo-seed application entrypoints", c -> c.getPackageName().equals(ROOT));

  @ArchTest
  static final ArchRule layers =
      layeredArchitecture()
          .consideringAllDependencies()
          .layer("Application")
          .definedBy(APPLICATION)
          .layer("Configuration")
          .definedBy(CONFIGURATION)
          .layer("Model")
          .definedBy(MODEL)
          .layer("Service")
          .definedBy(SERVICE)
          .layer("Repository")
          .definedBy(REPOSITORY)
          .whereLayer("Application")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Configuration")
          .mayOnlyBeAccessedByLayers("Application", "Service")
          .whereLayer("Model")
          .mayOnlyBeAccessedByLayers("Service", "Repository", "Application", "Configuration")
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Application")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service", "Application");

  @ArchTest
  static final ArchRule applicationEntrypointHasNoBeanWiring =
      methods()
          .that()
          .areDeclaredInClassesThat()
          .haveSimpleName("DemoSeedApplication")
          .should()
          .notBeAnnotatedWith(Bean.class)
          .because(
              "DemoSeedApplication is main-only; wire beans via stereotypes / configuration, not @Bean");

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

  @ArchTest
  static final ArchRule serviceOwnsNoJdbcTypes =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("java.sql..", "javax.sql..")
          .because("service only orchestrates; repository owns DataSource/Connection/JdbcTemplate");
}

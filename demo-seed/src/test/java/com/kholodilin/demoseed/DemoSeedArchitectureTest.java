package com.kholodilin.demoseed;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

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
  private static final String UTIL = ROOT + ".util..";

  private static final DescribedPredicate<JavaClass> APPLICATION =
      DescribedPredicate.describe(
          "demo-seed application entrypoints", c -> c.getPackageName().equals(ROOT));

  private static final ArchCondition<JavaClass> HAVE_AT_MOST_ONE_PUBLIC_CONSTRUCTOR =
      new ArchCondition<>("have at most one public constructor") {
        @Override
        public void check(JavaClass javaClass, ConditionEvents events) {
          long publicCtors =
              javaClass.getConstructors().stream()
                  .filter(ctor -> ctor.getModifiers().contains(JavaModifier.PUBLIC))
                  .count();
          if (publicCtors > 1) {
            events.add(
                SimpleConditionEvent.violated(
                    javaClass,
                    javaClass.getDescription()
                        + " has "
                        + publicCtors
                        + " public constructors"));
          }
        }
      };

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
          .optionalLayer("Util")
          .definedBy(UTIL)
          .whereLayer("Application")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Configuration")
          .mayOnlyBeAccessedByLayers("Application", "Service")
          .whereLayer("Model")
          .mayOnlyBeAccessedByLayers(
              "Service", "Repository", "Application", "Configuration", "Util")
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Application")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service", "Application")
          .whereLayer("Util")
          .mayOnlyBeAccessedByLayers("Repository", "Service", "Configuration", "Application");

  @ArchTest
  static final ArchRule demoClasspathPathsLivesInUtil =
      classes()
          .that()
          .haveSimpleName("DemoClasspathPaths")
          .should()
          .resideInAPackage(UTIL)
          .because("classpath path helpers live in util, not repository");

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

  @ArchTest
  static final ArchRule servicesArePublicServices =
      classes()
          .that()
          .resideInAPackage(SERVICE)
          .and()
          .areTopLevelClasses()
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Service.class)
          .because("service types are public @Service stereotypes");

  @ArchTest
  static final ArchRule repositoriesArePublicRepositories =
      classes()
          .that()
          .resideInAPackage(REPOSITORY)
          .and()
          .areTopLevelClasses()
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Repository.class)
          .because("repository types are public @Repository stereotypes");

  @ArchTest
  static final ArchRule topLevelRecordsLiveInModel =
      classes()
          .that()
          .areTopLevelClasses()
          .and()
          .areRecords()
          .should()
          .resideInAPackage(MODEL)
          .because(
              "top-level records/DTOs belong in model packages, not repository, service, or other layers")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule repositoryHoldsNoTopLevelRecords =
      classes()
          .that()
          .resideInAPackage(REPOSITORY)
          .and()
          .areTopLevelClasses()
          .should()
          .notBeRecords()
          .because("top-level records are model types, not repository types");

  @ArchTest
  static final ArchRule serviceHoldsNoTopLevelRecords =
      classes()
          .that()
          .resideInAPackage(SERVICE)
          .and()
          .areTopLevelClasses()
          .should()
          .notBeRecords()
          .because("top-level records are model types, not service types");

  @ArchTest
  static final ArchRule modelIsFrameworkFree =
      noClasses()
          .that()
          .resideInAPackage(MODEL)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..",
              "tools.jackson..",
              "com.fasterxml..",
              "jakarta..",
              "javax..",
              "java.net.http..",
              "java.sql..",
              "org.slf4j..")
          .because("model holds plain DTOs: no Spring, JSON, HTTP, or JDBC");

  @ArchTest
  static final ArchRule serviceLayerDoesNotUseBareComponent =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .should()
          .beAnnotatedWith(Component.class)
          .because("service-layer beans use @Service, not bare @Component");

  @ArchTest
  static final ArchRule stereotypeTypesHaveAtMostOnePublicConstructor =
      classes()
          .that()
          .areAnnotatedWith(Service.class)
          .or()
          .areAnnotatedWith(Repository.class)
          .should(HAVE_AT_MOST_ONE_PUBLIC_CONSTRUCTOR)
          .because(
              "stereotype types expose a single injectable constructor; no convenience @Autowired ctors");
}

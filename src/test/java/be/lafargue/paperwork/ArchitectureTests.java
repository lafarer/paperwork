package be.lafargue.paperwork;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Dependency rules from architecture.md 3 ("Structure des packages"). */
@AnalyzeClasses(
    packages = "be.lafargue.paperwork",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTests {

  @ArchTest
  static final ArchRule coreStaysFreeOfSpring =
      noClasses()
          .that()
          .resideInAPackage("be.lafargue.paperwork.core..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule coreDoesNotDependOnOtherModules =
      noClasses()
          .that()
          .resideInAPackage("be.lafargue.paperwork.core..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "be.lafargue.paperwork.inbox..",
              "be.lafargue.paperwork.extraction..",
              "be.lafargue.paperwork.storage..",
              "be.lafargue.paperwork.archiving..",
              "be.lafargue.paperwork.config..",
              "be.lafargue.paperwork.web..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule onlyFileHandlingModulesTouchDisk =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              "be.lafargue.paperwork.inbox..",
              "be.lafargue.paperwork.extraction..",
              "be.lafargue.paperwork.storage..",
              "be.lafargue.paperwork.archiving..")
          .should()
          .dependOnClassesThat()
          .haveFullyQualifiedName("java.nio.file.Files");

  @ArchTest
  static final ArchRule nothingDependsOnWeb =
      noClasses()
          .that()
          .resideOutsideOfPackage("be.lafargue.paperwork.web..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("be.lafargue.paperwork.web..");
}

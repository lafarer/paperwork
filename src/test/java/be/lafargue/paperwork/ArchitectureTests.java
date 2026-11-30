package be.lafargue.paperwork;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(
    packages = "be.lafargue.paperwork",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTests {

  // spec architecture 07: file moves only go through the `files` module.
  @ArchTest
  static final ArchRule onlyTheFilesModuleMovesFiles =
      noClasses()
          .that()
          .resideOutsideOfPackage("be.lafargue.paperwork.files..")
          .should()
          .dependOnClassesThat()
          .haveFullyQualifiedName("java.nio.file.Files");

  // spec architecture 01: the domain of a module is plain Java, with no Spring dependency.
  @ArchTest
  static final ArchRule domainStaysFreeOfSpring =
      noClasses()
          .that()
          .resideInAPackage("..domain..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework..")
          .allowEmptyShould(true);
}

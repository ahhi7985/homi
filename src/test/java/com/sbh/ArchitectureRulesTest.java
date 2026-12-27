package com.sbh;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "com.sbh", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    @ArchTest
    static final ArchRule media_must_not_depend_on_business_modules = noClasses()
            .that().resideInAPackage("..media..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..property..", "..contract..", "..metering..",
                    "..billing..", "..payment..", "..dispute..",
                    "..maintenance..", "..audit..");

    @ArchTest
    static final ArchRule controllers_must_not_access_repositories_directly = noClasses()
            .that().haveSimpleNameEndingWith("Controller")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository");
}

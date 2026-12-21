package com.ducami.gateway.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** The gateway has no business logic, so only the lightweight rules apply (no hexagon). */
@AnalyzeClasses(
        packages = "com.ducami.gateway",
        importOptions = ImportOption.DoNotIncludeTests.class)
class GatewayArchitectureTest {

    @ArchTest
    static final ArchRule nothing_depends_on_config =
            noClasses()
                    .that()
                    .resideOutsideOfPackage("..config..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("..config..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule gateway_has_no_business_layers =
            noClasses()
                    .should()
                    .resideInAnyPackage("..domain..", "..application..", "..adapter..")
                    .allowEmptyShould(true)
                    .because("gateway only routes; business logic belongs to the services");
}

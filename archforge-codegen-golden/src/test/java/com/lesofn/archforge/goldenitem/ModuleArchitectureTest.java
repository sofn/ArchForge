package com.lesofn.archforge.goldenitem;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.repository.Repository;
import org.springframework.web.bind.annotation.RestController;

/**
 * The module's own guard rails (ADR-0016). They travel with the module, so the shape holds wherever it is built —
 * including a repository that has no central architecture test.
 */
@Tag("contract")
class ModuleArchitectureTest {

    private static final String ROOT = "com.lesofn.archforge.goldenitem";
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    void moduleContainsOnlyApiAndInternal() {
        classes().should()
                .resideInAnyPackage(ROOT, ROOT + ".api..", ROOT + ".internal..")
                .because("a business module contains exactly api + internal")
                .check(CLASSES);
    }

    @Test
    void apiDoesNotDependOnInternal() {
        noClasses().that()
                .resideInAPackage(ROOT + ".api..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(ROOT + ".internal..")
                .because("api is the published contract")
                .check(CLASSES);
    }

    @Test
    void repositoriesAreInternalAndNamedRepository() {
        classes().that()
                .areAssignableTo(Repository.class)
                .should()
                .resideInAPackage(ROOT + ".internal.dao..")
                .andShould()
                .haveSimpleNameEndingWith("Repository")
                .because("persistence is a module detail")
                .check(CLASSES);
    }

    @Test
    void everyHandlerChecksAPermission() {
        methods().that()
                .areDeclaredInClassesThat()
                .areAnnotatedWith(RestController.class)
                .and()
                .arePublic()
                .should()
                .beAnnotatedWith(SaCheckPermission.class)
                .because("every admin handler carries its own permission")
                .check(CLASSES);
    }
}

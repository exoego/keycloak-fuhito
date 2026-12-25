package net.exoego.keycloak.fuhito;

import java.util.Set;
import java.util.stream.Collectors;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.jpa.JpaAttributeValues;
import net.exoego.keycloak.fuhito.jpa.ReadLimit;
import net.exoego.keycloak.fuhito.jpa.RowLocks;
import net.exoego.keycloak.fuhito.jpa.StatementTimeout;
import org.hibernate.annotations.Filter;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rules about which code may do what. They keep the places small where a mistake can open a hole.
 */
class ArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("net.exoego.keycloak.fuhito");

    // A query is where an injection can happen. So every query is in one package that is easy to review.
    @Test
    void onlyTheJpaPackageTalksToTheEntityManager() {
        noClasses().that().resideOutsideOfPackage("..fuhito.jpa..")
                .should().callMethodWhere(describe("is a method of the entity manager",
                        call -> call.getTargetOwner().isAssignableTo(EntityManager.class)))
                .because("queries belong in the jpa package")
                .check(CLASSES);
    }

    // JPQL names entities and fields that the compiler and Hibernate know. Native SQL has no such check. Only the fill
    // and the clear of the values of an attribute need it, as JPQL cannot change a value inside JSON text. So does the
    // lock of the cleanup of the change log, as JPA has no FOR KEY SHARE. So does the time limit of a statement, as a
    // setting of PostgreSQL is no entity. So does the limit of the reads, for the same reason.
    @Test
    void noCodeUsesNativeSql() {
        noClasses().that().doNotHaveFullyQualifiedName(JpaAttributeValues.class.getName())
                .and().doNotHaveFullyQualifiedName(RowLocks.class.getName())
                .and().doNotHaveFullyQualifiedName(StatementTimeout.class.getName())
                .and().doNotHaveFullyQualifiedName(ReadLimit.class.getName())
                .should().callMethodWhere(describe("creates a native query",
                        call -> call.getTargetOwner().isAssignableTo(EntityManager.class)
                                && call.getName().equals("createNativeQuery")))
                .because("every query is JPQL or a criteria query")
                .check(CLASSES);
    }

    // A client reads only its org units. The entities here have no filter for that, for one of these reasons.
    // The setup of the realm is of no org unit. The change log is for every reader. A name, a version, or the terms of a
    // period of service is read only through a row that has a filter. The others are in no read of a limited client.
    @Test
    void everyOtherEntityHasTheFilterOfTheReadLimit() {
        Set<String> unfiltered = CLASSES.stream()
                .filter(type -> type.isAnnotatedWith(Entity.class) && !type.isAnnotatedWith(Filter.class))
                .map(JavaClass::getSimpleName)
                .collect(Collectors.toSet());
        assertEquals(Set.of("AttributeDefinitionEntity", "HierarchyEntity", "RealmKindEntity", "RefItemEntity",
                "RefItemNameEntity", "RefKindNameEntity",
                "ChangeLogEntity",
                "AssignmentVersionEntity", "PeriodOfServiceTermsEntity", "OrgUnitVersionNameEntity", "PersonNameEntity",
                "PersonMaskEntity",
                "ChangeLogCounterEntity", "ErasureEntity", "JobRunEntity", "RealmWriteEntity", "RemovedIdEntity",
                "RemovedIdKeyEntity"), unfiltered);
    }

    // Hibernate closes the result set of a stream that is not closed only when the transaction ends. An import or a
    // restore writes all of its rows in one transaction, so the result sets of all of its queries would stay open.
    @Test
    void noQueryReadsItsRowsAsAStream() {
        noClasses().should().callMethodWhere(describe("reads the rows of a query as a stream",
                        call -> call.getName().equals("getResultStream")))
                .because("getResultList closes the result set once the rows are read")
                .check(CLASSES);
    }

    // The rows of the periods of an assignment have no version. A read that made assignments of them alone would
    // give a wrong version with no error.
    @Test
    void onlyOneClassMakesAssignmentsOutOfStoredRows() {
        noClasses().that().resideInAPackage("..fuhito.jpa..")
                .and().doNotHaveFullyQualifiedName("net.exoego.keycloak.fuhito.jpa.AssignmentReads")
                .should().callConstructorWhere(describe("makes an assignment",
                        call -> call.getTargetOwner().isEquivalentTo(Assignment.class)))
                .because("AssignmentReads reads the versions of the assignments with their rows")
                .check(CLASSES);
    }

    @Test
    void theDomainKnowsNoOtherLayer() {
        noClasses().that().resideInAPackage("..fuhito.domain..")
                .should().dependOnClassesThat().resideInAnyPackage("..fuhito.service..", "..fuhito.store..",
                        "..fuhito.jpa..", "..fuhito.rest..", "..fuhito.keycloak..", "org.keycloak..", "jakarta..")
                .check(CLASSES);
    }

    @Test
    void theServicesKnowNoStorageAndNoKeycloak() {
        noClasses().that().resideInAnyPackage("..fuhito.service..", "..fuhito.store..")
                .should().dependOnClassesThat().resideInAnyPackage("..fuhito.jpa..", "..fuhito.rest..",
                        "..fuhito.keycloak..", "org.keycloak..", "jakarta.persistence..")
                .check(CLASSES);
    }
}

package net.exoego.keycloak.fuhito.service;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.exoego.keycloak.fuhito.domain.AnyRefItemCode;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * IDs of names for the tests. A name always has the same ID.
 */
final class TestIds {

    private static final Map<String, String> PERSON_NAMES = new ConcurrentHashMap<>();
    private static final Map<AssignmentRowId, String> ROW_NAMES = new ConcurrentHashMap<>();

    private TestIds() {
    }

    /**
     * Gives the ID of a reference item of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static RefItemId itemId(String name) {
        return RestoreDocument.idNamed(name, RefItemId::new);
    }

    /**
     * Gives the ID of a hierarchy of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static HierarchyId hierarchyId(String name) {
        return RestoreDocument.idNamed(name, HierarchyId::new);
    }

    /**
     * Gives the ID of an org unit of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static OrgUnitId unitId(String name) {
        return RestoreDocument.idNamed(name, OrgUnitId::new);
    }

    /**
     * Gives the ID of an assignment of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static AssignmentId assignmentId(String name) {
        return RestoreDocument.idNamed(name, AssignmentId::new);
    }

    /**
     * Gives the ID of an employment of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static EmploymentId employmentId(String name) {
        return RestoreDocument.idNamed(name, EmploymentId::new);
    }

    /**
     * Gives the ID of a reporting line of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static ReportingLineId lineId(String name) {
        return RestoreDocument.idNamed(name, ReportingLineId::new);
    }

    /**
     * Gives the ID of a unit role of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static UnitRoleId unitRoleId(String name) {
        return RestoreDocument.idNamed(name, UnitRoleId::new);
    }

    /**
     * Gives the ID of a qualification of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static QualificationId qualificationId(String name) {
        return RestoreDocument.idNamed(name, QualificationId::new);
    }

    /**
     * Gives the ID of a row of an assignment of a name. The name is kept for {@link #assignmentRowName}.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static AssignmentRowId assignmentRowId(String name) {
        AssignmentRowId id = RestoreDocument.idNamed(name, AssignmentRowId::new);
        if (id != null) {
            ROW_NAMES.put(id, name);
        }
        return id;
    }

    /**
     * Gives the name of a row that {@link #assignmentRowId} gave the ID of.
     *
     * @param id the ID
     * @return the name, or the text of the ID for a row that has no name
     */
    static String assignmentRowName(AssignmentRowId id) {
        return ROW_NAMES.getOrDefault(id, id.value());
    }

    /**
     * Gives the ID of a version of an org unit of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static OrgUnitVersionId orgUnitVersionId(String name) {
        return RestoreDocument.idNamed(name, OrgUnitVersionId::new);
    }

    /**
     * Gives the ID of a row of an external ID of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static ExternalIdRowId externalIdRowId(String name) {
        return RestoreDocument.idNamed(name, ExternalIdRowId::new);
    }

    /**
     * Gives the ID of a period of service of a name.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static PeriodOfServiceId periodOfServiceId(String name) {
        return RestoreDocument.idNamed(name, PeriodOfServiceId::new);
    }

    /**
     * Gives the ID of a person of a name. The tests name a person as its user, so the name is kept for
     * {@link #personName}.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static PersonId personId(String name) {
        PersonId id = RestoreDocument.idNamed(name, PersonId::new);
        if (id != null) {
            PERSON_NAMES.put(id.value(), name);
        }
        return id;
    }

    /**
     * Gives the ID of a Keycloak user. Keycloak gives the form of its IDs, so the name is the ID.
     *
     * @param name the name, or null
     * @return the ID, or null for no name
     */
    static UserId userId(String name) {
        return name == null ? null : new UserId(name);
    }

    /**
     * Makes a system from its code.
     *
     * @param code the code, or null
     * @return the system, or null for no code
     */
    static SourceSystem sourceSystem(String code) {
        return code == null ? null : new SourceSystem(code);
    }

    /**
     * Makes a staff number from its text.
     *
     * @param number the text, or null
     * @return the staff number, or null for no text
     */
    static StaffNumber staffNumber(String number) {
        return number == null ? null : new StaffNumber(number);
    }

    /**
     * Makes the code of an org unit from its text.
     *
     * @param code the text, or null
     * @return the code, or null for no text
     */
    static OrgUnitCode orgUnitCode(String code) {
        return code == null ? null : new OrgUnitCode(code);
    }

    /**
     * Makes the code of a hierarchy from its text.
     *
     * @param code the text, or null
     * @return the code, or null for no text
     */
    static HierarchyCode hierarchyCode(String code) {
        return code == null ? null : new HierarchyCode(code);
    }

    /**
     * Makes the code of a kind from its text.
     *
     * @param code the text, or null
     * @return the code, or null for no text
     */
    static RefKindCode refKindCode(String code) {
        return code == null ? null : new RefKindCode(code);
    }

    /**
     * Makes the code of an item of any kind from its text.
     *
     * @param code the text, or null
     * @return the code, or null for no text
     */
    static AnyRefItemCode anyRefItemCode(String code) {
        return code == null ? null : new AnyRefItemCode(code);
    }

    /**
     * Makes a language from its tag.
     *
     * @param tag the tag, or null
     * @return the language, or null for no tag
     */
    static Locale languageOf(String tag) {
        return tag == null ? null : Locale.forLanguageTag(tag);
    }

    /**
     * Makes an ID of another system from its text.
     *
     * @param text the text, or null
     * @return the ID, or null for no text
     */
    static ExternalId externalId(String text) {
        return text == null ? null : new ExternalId(text);
    }

    /**
     * Gives the name of a person that {@link #personId} gave the ID of.
     *
     * @param text the text of the ID
     * @return the name, or the text when no test named the person
     */
    static String personName(String text) {
        return PERSON_NAMES.getOrDefault(text, text);
    }
}

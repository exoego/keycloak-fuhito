package net.exoego.keycloak.fuhito.store;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitRole;

/**
 * Reads every stored row of one realm page by page, for an export, and writes what the other stores cannot.
 * Each list is ordered by ID, and a page starts after an ID.
 */
public interface RealmExportStore {

    /**
     * A page of the rows of one list, by ID.
     *
     * @param <T> the type of the rows
     */
    @FunctionalInterface
    interface Page<T> {

        /**
         * Reads a page.
         *
         * @param afterId the ID after which the page starts, or null for the start
         * @param max the largest number of rows
         * @return the rows
         */
        List<T> readPage(String afterId, int max);
    }

    /**
     * Pages through the kinds of reference data that the realm added.
     *
     * @return the pages
     */
    Page<RealmKind> refKinds();

    /**
     * Tells whether a row of the database has one of some IDs already, in any realm. It does not tell which ID,
     * because the row can be one of another realm.
     *
     * @param list the list of an export, or a part of one such as {@code org-unit-versions}
     * @param field the field of a row of the list that has the IDs, such as {@code assignmentId}
     * @param ids the IDs
     * @return true when one of the IDs is taken
     */
    boolean anyTaken(String list, String field, Collection<String> ids);

    /**
     * Returns the longest text that each field of a row of a list can have, as its column takes it.
     *
     * @param list the list of an export, or a part of one such as {@code org-unit-versions}
     * @return the number of characters by the name of the field in the export. A field with no column, or with a
     *         column that takes any length, is not in it.
     */
    Map<String, Integer> fieldLengths(String list);

    /**
     * Pages through the reference items.
     *
     * @return the pages
     */
    Page<RefItem> refItems();

    /**
     * Lists every period of the names of some reference items.
     *
     * @param refItemIds the IDs
     * @return the periods, oldest first
     */
    List<RefItemPeriod> namesOf(Collection<RefItemId> refItemIds);

    /**
     * Pages through the definitions of free attributes.
     *
     * @return the pages
     */
    Page<AttributeDefinition> attributeDefinitions();

    /**
     * Pages through the hierarchies other than the default one.
     *
     * @return the pages
     */
    Page<Hierarchy> otherHierarchies();

    /**
     * Pages through the org units.
     *
     * @return the pages
     */
    Page<OrgUnit> orgUnits();

    /**
     * Lists every period of the details of some org units.
     *
     * @param orgUnitIds the IDs
     * @return the periods, by unit and then oldest first
     */
    List<OrgUnitVersion> versionsOf(Collection<OrgUnitId> orgUnitIds);

    /**
     * Lists every parent link of some org units, in every hierarchy.
     *
     * @param orgUnitIds the IDs of the children
     * @return the links
     */
    List<OrgUnitLink> parentLinksOf(Collection<OrgUnitId> orgUnitIds);

    /**
     * Lists the successions in which some org units are the predecessor.
     *
     * @param orgUnitIds the IDs of the predecessors
     * @return the successions
     */
    List<OrgUnitSuccession> successionsOf(Collection<OrgUnitId> orgUnitIds);

    /**
     * Pages through the people.
     *
     * @return the pages. A person of them has no names, and {@link #namesOfPeople} reads them.
     */
    Page<Person> allPeople();

    /**
     * Lists every period of the names of some people.
     *
     * @param personIds the IDs
     * @return the periods, oldest first
     */
    List<PersonNamePeriod> namesOfPeople(Collection<PersonId> personIds);

    /**
     * Returns the times of the masks of some people.
     *
     * @param personIds the IDs
     * @return the time for each person who was masked
     */
    Map<PersonId, Instant> maskedAt(Collection<PersonId> personIds);

    /**
     * Pages through the periods of service.
     *
     * @return the pages
     */
    Page<PeriodOfService> periodsOfService();

    /**
     * Lists every set of terms of some periods of service.
     *
     * @param periodOfServiceIds the IDs
     * @return the terms, by period of service and then oldest first
     */
    List<PeriodOfServiceTerms> termsOf(Collection<PeriodOfServiceId> periodOfServiceIds);

    /**
     * Pages through the IDs of the assignments.
     *
     * @return the pages
     */
    Page<String> assignmentIds();

    /**
     * Lists every row of some assignments.
     *
     * @param assignmentIds the IDs of the assignments
     * @return the rows, by assignment and then oldest first
     */
    List<Assignment> rowsOf(Collection<AssignmentId> assignmentIds);

    /**
     * Pages through the reporting lines.
     *
     * @return the pages
     */
    Page<ReportingLine> reportingLines();

    /**
     * Pages through the roles over org units.
     *
     * @return the pages
     */
    Page<UnitRole> unitRoles();

    /**
     * Pages through the qualifications.
     *
     * @return the pages
     */
    Page<Qualification> allQualifications();

    /**
     * Pages through the IDs that other systems have for resources.
     *
     * @return the pages
     */
    Page<ExternalIdRow> externalIds();

    /**
     * Pages through the change orders.
     *
     * @return the pages
     */
    Page<ChangeOrder> changeOrders();

    /**
     * Tells whether the realm has no data other than the default hierarchy.
     *
     * @return true when a restore may write into it
     */
    boolean isEmpty();

    /**
     * Returns the Keycloak organizations that the org units of the realm are linked to.
     *
     * @return the IDs of the organizations
     */
    List<OrganizationId> linkedOrganizations();

    /**
     * Deletes every row of the realm that an export has, before a restore that replaces them.
     * The change log and the runs of jobs stay.
     */
    void deleteData();

    /**
     * Returns the records of erases.
     *
     * @return the pages, ordered by the ID of the person
     */
    Page<Erasure> recordedErasures();

    /**
     * Keeps the record of an erase, unless the realm has one for the person already.
     *
     * @param erasure the record
     */
    void restoreErasure(Erasure erasure);

    /**
     * Erases again each person who has a record of an erase. A restore does it last, so that an older export never
     * brings their data back.
     */
    void eraseAgain();

    /**
     * A person whose data was erased.
     *
     * @param personId the ID of the person
     * @param erasedAt the time of the erase
     */
    record Erasure(PersonId personId, Instant erasedAt) {
    }

    /**
     * Stores the time when a person was masked.
     *
     * @param personId the ID of the person
     * @param maskedAt the time
     */
    void restoreMask(PersonId personId, Instant maskedAt);
}

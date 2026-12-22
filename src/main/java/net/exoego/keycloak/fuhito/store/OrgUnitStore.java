package net.exoego.keycloak.fuhito.store;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;

/**
 * Storage of the org units of one realm.
 */
public interface OrgUnitStore {

    /**
     * Returns the reads that follow the links between the units.
     *
     * @return the reads
     */
    OrgUnitTreeStore treeStore();

    /**
     * Returns the ID of the default hierarchy of the realm. Creates the hierarchy when it does not exist yet.
     *
     * @return the ID
     */
    HierarchyId defaultHierarchyId();

    /**
     * Returns the code of every hierarchy of the realm by its ID.
     *
     * @return the codes by ID
     */
    Map<HierarchyId, HierarchyCode> hierarchyCodes();

    /**
     * Finds an org unit by ID.
     *
     * @param id the ID
     * @return the unit, or empty when the realm has no such unit
     */
    Optional<OrgUnit> findUnit(OrgUnitId id);

    /**
     * Lists the org units with the given IDs.
     *
     * @param ids the IDs
     * @return the units that exist in the realm, in no order
     */
    List<OrgUnit> findUnits(Collection<OrgUnitId> ids);

    /**
     * Finds the org unit that has a code on a date.
     *
     * @param code the code
     * @param date the date
     * @return the unit, or empty when no unit has the code on the date
     */
    Optional<OrgUnit> findUnitByCode(OrgUnitCode code, LocalDate date);

    /**
     * Lists the details of every org unit that have one of some codes, over all time.
     *
     * @param codes the codes
     * @return the details, oldest first
     */
    List<OrgUnitVersion> versionsWithCodes(Collection<OrgUnitCode> codes);

    /**
     * Finds the org unit that is linked to a Keycloak organization.
     *
     * @param organizationId the ID of the organization
     * @return the unit, or empty when no unit is linked to it
     */
    Optional<OrgUnit> findUnitByOrganizationId(OrganizationId organizationId);

    /**
     * Stores the new state of an existing org unit.
     *
     * @param unit the unit
     */
    void updateUnit(OrgUnit unit);

    /**
     * Lists all org units of the realm.
     *
     * @return the units
     */
    List<OrgUnit> allUnits();

    /**
     * Lists the versions of all org units that are valid on a date.
     *
     * @param date the date
     * @return one version for each unit that exists on the date
     */
    List<OrgUnitVersion> versionsOn(LocalDate date);

    /**
     * The ID, the code and the primary name of an org unit on a date.
     *
     * @param id the ID of the unit
     * @param code the code, or null
     * @param name the primary name
     */
    record CodeAndName(OrgUnitId id, OrgUnitCode code, String name) {
    }

    /**
     * Lists the ID, the code and the primary name of each org unit that is valid on a date.
     *
     * @param date the date
     * @return one for each unit
     */
    default List<CodeAndName> codesAndNamesOn(LocalDate date) {
        return versionsOn(date).stream()
                .map(version -> new CodeAndName(version.orgUnitId(), version.code(),
                        version.names().primaryValue().name()))
                .toList();
    }

    /**
     * Lists the languages of the names of the org units on a date, other than the primary language of each unit.
     *
     * @param date the date
     * @return the languages
     */
    default Set<Locale> otherLanguagesOn(LocalDate date) {
        Set<Locale> languages = new HashSet<>();
        versionsOn(date).forEach(version -> version.names().byLanguage().keySet().stream()
                .filter(language -> !language.equals(version.names().primaryLanguage()))
                .forEach(languages::add));
        return languages;
    }

    /**
     * Lists the parent links of a hierarchy that are valid on a date.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param date the date
     * @return one link for each unit that has a parent on the date
     */
    List<OrgUnitLink> linksOn(HierarchyId hierarchyId, LocalDate date);

    /**
     * Lists the parent links of some hierarchies that are valid on a date, with one read.
     *
     * @param hierarchyIds the IDs of the hierarchies
     * @param date the date
     * @return one link for each unit that has a parent on the date, in each of the hierarchies
     */
    default List<OrgUnitLink> linksOn(Collection<HierarchyId> hierarchyIds, LocalDate date) {
        return hierarchyIds.stream().flatMap(id -> linksOn(id, date).stream()).toList();
    }

    /**
     * Counts the periods of service that name an org unit as their employer and start in a period.
     *
     * @param employerId the ID of the org unit
     * @param from the first date of the period
     * @param to the first date after the period, or null for no end
     * @return the number of periods of service
     */
    long periodsOfServiceStartingIn(OrgUnitId employerId, LocalDate from, LocalDate to);

    /**
     * Counts the periods of service that name an org unit as their employer and still hold on a date or after it.
     *
     * @param employerId the ID of the org unit
     * @param date the date
     * @return the number of periods of service
     */
    long periodsOfServiceHoldingFrom(OrgUnitId employerId, LocalDate date);

    /**
     * Counts the roles over an org unit that hold on a date or after it.
     *
     * @param orgUnitId the ID of the org unit
     * @param date the date
     * @return the number of roles
     */
    long unitRolesHoldingFrom(OrgUnitId orgUnitId, LocalDate date);

    /**
     * Lists the units that set a time zone or a day start of their own. Most realms have none.
     *
     * @return the units
     */
    List<OrgUnit> unitsWithOwnTime();

    /**
     * Returns the lives of some units, from the first date of the first version to the end of the last one.
     * The versions of a unit have no gaps.
     *
     * @param ids the IDs of the units
     * @return the life of each unit that has versions, by its ID
     */
    Map<OrgUnitId, ValidPeriod> livesOf(Collection<OrgUnitId> ids);

    /**
     * Stores a new org unit.
     *
     * @param unit the unit
     */
    void insertUnit(OrgUnit unit);

    /**
     * Stores new org units.
     *
     * @param units the units
     */
    void insertUnits(List<OrgUnit> units);

    /**
     * Lists all versions of an org unit, oldest first.
     *
     * @param orgUnitId the ID of the unit
     * @return the versions
     */
    List<OrgUnitVersion> versionsOf(OrgUnitId orgUnitId);

    /**
     * Lists all versions of some org units, oldest first for each unit.
     *
     * @param orgUnitIds the IDs of the units
     * @return the versions of each unit that has some, by the ID of the unit
     */
    Map<OrgUnitId, List<OrgUnitVersion>> versionsOf(Collection<OrgUnitId> orgUnitIds);

    /**
     * Stores a new version.
     *
     * @param version the version
     */
    void insertVersion(OrgUnitVersion version);

    /**
     * Stores the new state of an existing version.
     *
     * @param version the version
     */
    void updateVersion(OrgUnitVersion version);

    /**
     * Lists all parent links of an org unit in a hierarchy, oldest first.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param childId the ID of the unit
     * @return the links
     */
    List<OrgUnitLink> parentLinks(HierarchyId hierarchyId, OrgUnitId childId);

    /**
     * Lists all parent links of some org units in a hierarchy, oldest first for each unit.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param childIds the IDs of the units
     * @return the links of each unit that has some, by the ID of the unit
     */
    Map<OrgUnitId, List<OrgUnitLink>> parentLinksOf(HierarchyId hierarchyId, Collection<OrgUnitId> childIds);

    /**
     * Lists all parent links of an org unit in every hierarchy, oldest first.
     *
     * @param childId the ID of the unit
     * @return the links
     */
    List<OrgUnitLink> parentLinks(OrgUnitId childId);

    /**
     * Lists the links of a hierarchy to the children of a unit, over all time.
     *
     * @param hierarchyId the ID of the hierarchy
     * @param parentId the ID of the parent
     * @return the links, oldest first
     */
    List<OrgUnitLink> childLinks(HierarchyId hierarchyId, OrgUnitId parentId);

    /**
     * Counts the units that have a unit as their parent on a date or after it, in any hierarchy.
     *
     * @param parentId the ID of the parent
     * @param date the date
     * @return the number of children
     */
    long childrenHoldingFrom(OrgUnitId parentId, LocalDate date);

    /**
     * Stores a new parent link.
     *
     * @param link the link
     */
    void insertLink(OrgUnitLink link);

    /**
     * Stores the new state of an existing parent link.
     *
     * @param link the link
     */
    void updateLink(OrgUnitLink link);

    /**
     * Removes a parent link.
     *
     * @param id the ID of the link
     */
    void deleteLink(OrgUnitLinkId id);

    /**
     * Stores that one org unit follows another.
     *
     * @param succession the link
     */
    void insertSuccession(OrgUnitSuccession succession);

    /**
     * Lists the links of an org unit to the units before it and after it, oldest first.
     *
     * @param orgUnitId the ID of the org unit
     * @return the links where the unit is the predecessor or the successor
     */
    List<OrgUnitSuccession> successionsOf(OrgUnitId orgUnitId);
}

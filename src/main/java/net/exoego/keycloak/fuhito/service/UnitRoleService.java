package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.HolderFilter;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleCode;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * Operations on the roles that periods of service hold over org units in one realm.
 */
public class UnitRoleService {

    /**
     * A role with the code of its reference item.
     *
     * @param role the role
     * @param code the code of the role
     */
    public record View(UnitRole role, UnitRoleCode code) {
    }

    /**
     * A role on a date, with the names that show it.
     *
     * @param view the role with the code of its reference item
     * @param roleNames the names of the role on the date, or null when the role is unknown
     * @param orgUnitNames the names of the org unit on the date, or null when the unit does not exist on the
     *        date
     */
    public record Holder(View view, Localized<RefItemName> roleNames, Localized<OrgUnitName> orgUnitNames) {
    }

    /**
     * The values of a list of the roles of a date across the realm. They are not checked yet. A value that is null
     * keeps everything.
     *
     * @param role the code of the role
     * @param orgUnitId the ID of the org unit that the role is over. A unit above does not count.
     * @param asOf the date, or null for today of the realm
     */
    public record UnitRoleQuery(UnitRoleCode role, OrgUnitId orgUnitId, LocalDate asOf) {
    }

    /**
     * The stores that the service reads besides its own.
     *
     * @param periodsOfService the storage of periods of service of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     */
    public record Sources(PeriodOfServiceStore periodsOfService, OrgUnitStore orgUnits, RefItemStore refItems) {
    }

    private final UnitRoleStore store;
    private final Sources sources;
    private final OrgUnitAccess access;
    private final Today today;

    /**
     * Creates the service.
     *
     * @param store the storage of roles of the realm
     * @param sources the other stores of the realm
     * @param today the rule that decides what "today" is
     * @param access tells whether the caller may write for an org unit
     */
    public UnitRoleService(UnitRoleStore store, Sources sources, Today today,
            OrgUnitAccess access) {
        this.store = store;
        this.sources = sources;
        this.access = access;
        this.today = today;
    }

    /**
     * Gives a period of service a role over an org unit. With no end date, the role lasts as long as the period of
     * service.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param orgUnitId the ID of the org unit
     * @param role the code of the role
     * @param includesDescendants true when the role also covers the units below, or null for false
     * @param validFrom the first date of the role
     * @param validTo the first date after the role, or null
     * @return the new role
     * @throws FuhitoException when a value is bad, the role is not inside the period of service or the life of the org
     *         unit, or the period of service holds the same role over the unit on the same dates already
     */
    public View addUnitRole(PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId, UnitRoleCode role,
            Boolean includesDescendants, LocalDate validFrom, LocalDate validTo) {
        Checks.requiredValue("periodOfServiceId", periodOfServiceId);
        Checks.requiredValue("orgUnitId", orgUnitId);
        Checks.requiredValue("role", role);
        LocalDate from = Checks.requiredValue("validFrom", validFrom);
        LocalDate to = validTo;
        PeriodOfService periodOfService = sources.periodsOfService().findById(periodOfServiceId).orElseThrow((
                ) -> FuhitoException.invalidValue(
                "unit_role.period_of_service_unknown", Map.of("periodOfServiceId", periodOfServiceId)));
        ValidPeriod period = Checks.validPeriod(from, to == null ? periodOfService.period().to() : to);
        requireInsidePeriodOfService(periodOfServiceId, periodOfService.period(), period);
        List<OrgUnitVersion> versions = sources.orgUnits().versionsOf(orgUnitId);
        if (versions.isEmpty()) {
            throw FuhitoException.invalidValue("unit_role.org_unit_unknown", Map.of("orgUnitId", orgUnitId));
        }
        requireInsideOrgUnit(orgUnitId, new ValidPeriod(versions.getFirst().period().from(),
                versions.getLast().period().to()), period);
        access.requireUnit(orgUnitId, period);
        RefItem item = sources.refItems().findByCode(role)
                .filter(RefItem::active)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", role.refKind().name(), "code", role)));
        UnitRole added = new UnitRole(ExtensionId.randomId(UnitRoleId::new), periodOfServiceId,
                periodOfService.personId(), periodOfService.userId(), orgUnitId, item.id(),
                Boolean.TRUE.equals(includesDescendants), period, 1);
        requireNoSameRoleOnItsDates(added);
        store.insertNew(added);
        return new View(added, role);
    }

    private void requireNoSameRoleOnItsDates(UnitRole role) {
        store.findByPeriodOfService(role.periodOfServiceId()).stream()
                .filter(other -> !other.id().equals(role.id()) && other.orgUnitId().equals(role.orgUnitId())
                        && other.roleId().equals(role.roleId()) && other.period().overlapsPeriod(role.period()))
                .findFirst()
                .ifPresent(other -> {
                    throw FuhitoException.dataConflict("unit_role.overlap", Map.of("id", other.id()));
                });
    }

    /**
     * Requires that a role lies inside its period of service.
     *
     * @param periodOfServiceId the ID of the period of service
     * @param periodOfService the period of the period of service
     * @param period the period of the role
     * @throws FuhitoException when the role is not inside the period of service
     */
    static void requireInsidePeriodOfService(PeriodOfServiceId periodOfServiceId, ValidPeriod periodOfService,
            ValidPeriod period) {
        if (!periodOfService.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("unit_role.outside_period_of_service",
                    Map.of("periodOfServiceId", periodOfServiceId, "validFrom", period.from().toString()));
        }
    }

    /**
     * Requires that a role lies inside the life of its org unit.
     *
     * @param orgUnitId the ID of the org unit
     * @param life the life of the org unit
     * @param period the period of the role
     * @throws FuhitoException when the org unit does not exist on a date of the role
     */
    static void requireInsideOrgUnit(OrgUnitId orgUnitId, ValidPeriod life, ValidPeriod period) {
        if (!life.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("unit_role.org_unit_not_valid",
                    Map.of("orgUnitId", orgUnitId, "validFrom", period.from().toString()));
        }
    }

    /**
     * Returns a role.
     *
     * @param id the ID
     * @return the role
     * @throws FuhitoException when the realm has no such role
     */
    public View getUnitRole(UnitRoleId id) {
        return findUnitRole(id).orElseThrow(() -> FuhitoException.notFound("unit_role.not_found", Map.of("id", id)));
    }

    /**
     * Finds a role.
     *
     * @param id the ID
     * @return the role, or empty when the realm has no such role
     */
    public Optional<View> findUnitRole(UnitRoleId id) {
        return store.findById(id).map(role -> toViews(List.of(role)).getFirst());
    }

    /**
     * Lists the roles of a period of service, oldest first.
     *
     * @param periodOfServiceId the ID of the period of service
     * @return the roles
     */
    public List<View> ofPeriodOfService(PeriodOfServiceId periodOfServiceId) {
        return toViews(store.findByPeriodOfService(periodOfServiceId));
    }

    /**
     * Lists a page of the roles that hold on a date, ordered by ID.
     *
     * @param date the date
     * @param afterId the ID after which the page starts, or null for the start
     * @param max the largest number of roles
     * @return the roles
     */
    public List<View> listOn(LocalDate date, String afterId, int max) {
        return toViews(store.searchOn(new UnitRoleStore.UnitRoleFilter(null, null, date), afterId, 0, max));
    }

    /**
     * Lists a page of the roles of a date across the realm that match a search, ordered by ID, with their names.
     *
     * @param search what to keep and the date
     * @param page the part of the list to return
     * @param after the cursor after which the page starts, or null
     * @return the roles of the page
     * @throws FuhitoException when a value is bad, the role is unknown, or the cursor is not of this list
     */
    public List<Holder> listUnitRoles(UnitRoleQuery search, Page page, String after) {
        UnitRoleStore.UnitRoleFilter filter = toFilter(search);
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.UNIT_ROLES, after).getFirst();
        return withNames(store.searchOn(filter, afterId, page.first(), page.max()), filter.date());
    }

    /**
     * Lists every role of a person that holds today, with its names.
     *
     * @param personId the ID of the person
     * @return the roles, in the order of their start
     */
    public List<Holder> allOfPerson(PersonId personId) {
        LocalDate date = today.ofRealm();
        return withNames(store.ofPersonOn(personId, date, 0, Integer.MAX_VALUE), date);
    }

    private List<Holder> withNames(List<UnitRole> roles, LocalDate date) {
        Map<RefItemId, RefItem> items = new HashMap<>();
        sources.refItems().listByKind(RefKind.UNIT_ROLE, true, date)
                .forEach(item -> items.put(item.id(), item));
        Map<OrgUnitId, Localized<OrgUnitName>> unitNames = new HashMap<>();
        sources.orgUnits().treeStore().placedOn(sources.orgUnits().defaultHierarchyId(),
                        roles.stream().map(UnitRole::orgUnitId).distinct().toList(), date)
                .forEach(placed -> unitNames.put(placed.unit().id(), placed.version().names()));
        return roles.stream().map(role -> {
            Optional<RefItem> item = Optional.ofNullable(items.get(role.roleId()));
            return new Holder(new View(role, item.map(CodeKind.UNIT_ROLE::codeOf).orElse(null)),
                    item.map(RefItem::names).orElse(null), unitNames.get(role.orgUnitId()));
        }).toList();
    }

    /**
     * Counts the roles of a date across the realm that match a search.
     *
     * @param search what to keep and the date
     * @return the number of roles
     * @throws FuhitoException when a value is bad or the role is unknown
     */
    public long countUnitRoles(UnitRoleQuery search) {
        return store.countSearchOn(toFilter(search));
    }

    private UnitRoleStore.UnitRoleFilter toFilter(UnitRoleQuery search) {
        return new UnitRoleStore.UnitRoleFilter(roleId(search.role()), search.orgUnitId(), dateOfRealm(search.asOf()));
    }

    private LocalDate dateOfRealm(LocalDate asOf) {
        return asOf == null ? today.ofRealm() : asOf;
    }

    // A filter may name a role that is no longer active, because old rows may still use it.
    private RefItemId roleId(UnitRoleCode role) {
        return role == null ? null : sources.refItems().findByCode(role)
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", role.refKind().name(), "code", role)));
    }

    /**
     * Sets the end of a role. The end can move earlier or later.
     *
     * @param id the ID
     * @param validTo the first date on which the role no longer holds
     * @return the changed role
     * @throws FuhitoException when the role does not exist, the date is not after its start, or a later end takes the
     *         role out of its period of service or the life of its org unit, or onto a date of the same role
     */
    public View endUnitRole(UnitRoleId id, LocalDate validTo) {
        LocalDate to = Checks.requiredValue("validTo", validTo);
        UnitRole role = getUnitRole(id).role();
        return setEnd(role, Checks.validPeriod(role.period().from(), to).to());
    }

    /**
     * Removes the end of a role. The role then lasts as long as its period of service.
     *
     * @param id the ID
     * @return the changed role
     * @throws FuhitoException when the role does not exist, or the longer role is not inside the life of its org unit
     *         or shares a date with the same role
     */
    public View removeEnd(UnitRoleId id) {
        UnitRole role = getUnitRole(id).role();
        return setEnd(role, periodOfServiceOf(role).period().to());
    }

    private View setEnd(UnitRole role, LocalDate to) {
        UnitRole changed = role.withPeriod(role.period().endingAt(to));
        access.requireResource(role.id());
        boolean longer = role.period().to() != null && (to == null || to.isAfter(role.period().to()));
        if (longer) {
            requireInsidePeriodOfService(role.periodOfServiceId(), periodOfServiceOf(role).period(),
                    changed.period());
            List<OrgUnitVersion> versions = sources.orgUnits().versionsOf(role.orgUnitId());
            requireInsideOrgUnit(role.orgUnitId(), new ValidPeriod(versions.getFirst().period().from(),
                    versions.getLast().period().to()), changed.period());
            access.requireUnit(role.orgUnitId(), changed.period());
            requireNoSameRoleOnItsDates(changed);
        }
        store.updateExisting(changed);
        return getUnitRole(role.id());
    }

    private PeriodOfService periodOfServiceOf(UnitRole role) {
        return sources.periodsOfService().findById(role.periodOfServiceId()).orElseThrow();
    }

    /**
     * Deletes a role that was stored by mistake. Its entries in the change log stay.
     *
     * @param id the ID
     * @throws FuhitoException when the role does not exist
     */
    public void deleteUnitRole(UnitRoleId id) {
        getUnitRole(id);
        access.requireResource(id);
        store.deleteById(id);
    }

    /**
     * Lists a page of the roles over an org unit on a date, with their names. These are the roles over the unit, and
     * the roles over a unit above in the default hierarchy that cover the units below. The nearest unit comes first.
     *
     * @param orgUnitId the ID of the org unit
     * @param role the code of the role to keep, or null for every role
     * @param nearest true to keep, for each role, only the holders of the nearest unit
     * @param asOf the date, or null for today of the org unit
     * @param page the part of the list to return
     * @return the roles of the page
     * @throws FuhitoException when the org unit does not exist or the role is unknown
     */
    public List<Holder> listHolders(OrgUnitId orgUnitId, UnitRoleCode role, boolean nearest, LocalDate asOf,
            Page page) {
        OverUnit read = overUnit(orgUnitId, role, asOf);
        return withNames(store.holdersOn(new HolderFilter(sources.orgUnits().defaultHierarchyId(), orgUnitId,
                read.roleId(), nearest, read.date()), page.first(), page.max()), read.date());
    }

    /**
     * Counts the roles that {@link #listHolders} lists on all pages together.
     *
     * @param orgUnitId the ID of the org unit
     * @param role the code of the role to keep, or null for every role
     * @param nearest true to keep, for each role, only the holders of the nearest unit
     * @param asOf the date, or null for today of the org unit
     * @return the number of roles
     * @throws FuhitoException when the org unit does not exist or the role is unknown
     */
    public long countHolders(OrgUnitId orgUnitId, UnitRoleCode role, boolean nearest, LocalDate asOf) {
        OverUnit read = overUnit(orgUnitId, role, asOf);
        return store.countHoldersOn(new HolderFilter(sources.orgUnits().defaultHierarchyId(), orgUnitId,
                read.roleId(), nearest, read.date()));
    }

    private record OverUnit(RefItemId roleId, LocalDate date) {
    }

    private OverUnit overUnit(OrgUnitId orgUnitId, UnitRoleCode role, LocalDate asOf) {
        if (sources.orgUnits().findUnit(orgUnitId).isEmpty()) {
            throw FuhitoException.notFound("org_unit.not_found", Map.of("id", orgUnitId));
        }
        RefItemId roleId = roleId(role);
        return new OverUnit(roleId, asOf == null ? today.ofUnit(orgUnitId) : asOf);
    }

    /**
     * Lists a page of the roles of a person on a date, with their names.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today of the realm
     * @param page the part of the list to return
     * @return the roles of the page, in the order of their start
     */
    public List<Holder> ofPerson(PersonId personId, LocalDate asOf, Page page) {
        LocalDate date = dateOfRealm(asOf);
        return withNames(store.ofPersonOn(personId, date, page.first(), page.max()), date);
    }

    /**
     * Counts the roles that {@link #ofPerson} lists on all pages together.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today of the realm
     * @return the number of roles
     */
    public long countOfPerson(PersonId personId, LocalDate asOf) {
        return store.countOfPersonOn(personId, dateOfRealm(asOf));
    }

    private List<View> toViews(List<UnitRole> roles) {
        CodeLookup codes = RefItemLookup.codeLookup(sources.refItems(), roles.stream().map(UnitRole::roleId));
        return roles.stream().map(role -> new View(role, codes.codeOf(CodeKind.UNIT_ROLE, role.roleId()))).toList();
    }
}

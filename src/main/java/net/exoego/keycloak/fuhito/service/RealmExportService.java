package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import net.exoego.keycloak.fuhito.domain.AnyRefItemCode;
import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.RealmExport.AssignmentRows;
import net.exoego.keycloak.fuhito.service.RealmExport.PeriodOfServiceRow;
import net.exoego.keycloak.fuhito.service.RealmExport.PersonRow;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.AttributeDefinitionStore;
import net.exoego.keycloak.fuhito.store.ChangeOrderStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.HierarchyStore;
import net.exoego.keycloak.fuhito.store.LongWrite;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.QualificationStore;
import net.exoego.keycloak.fuhito.store.RealmExportStore;
import net.exoego.keycloak.fuhito.store.RealmKindStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Loads the rows of an export into a realm with no data, or in place of the data of a realm.
 */
public class RealmExportService {

    /**
     * The stores that an export reads and a restore writes.
     *
     * @param export the reads of every row and the writes that the other stores do not have
     * @param refKinds the kinds of reference data of the realm
     * @param refItems the reference items
     * @param attributeDefinitions the definitions of free attributes
     * @param hierarchies the hierarchies
     * @param orgUnits the org units
     * @param people the people
     * @param periodsOfService the periods of service
     * @param assignments the assignments
     * @param reportingLines the reporting lines
     * @param unitRoles the roles over org units
     * @param qualifications the qualifications
     * @param externalIds the IDs that systems have for the resources
     * @param changeOrders the change orders
     * @param users the users of the realm
     * @param organizations the Keycloak organizations of the realm
     */
    public record Stores(RealmExportStore export, RealmKindStore refKinds, RefItemStore refItems,
            AttributeDefinitionStore attributeDefinitions, HierarchyStore hierarchies, OrgUnitStore orgUnits,
            PersonStore people, PeriodOfServiceStore periodsOfService, AssignmentStore assignments,
            ReportingLineStore reportingLines, UnitRoleStore unitRoles, QualificationStore qualifications,
            ExternalIdStore externalIds, ChangeOrderStore changeOrders, UserDirectory users,
            OrganizationDirectory organizations) {
    }

    private final Stores stores;
    private final LongWrite longWrite;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param stores the stores of the realm
     * @param longWrite tells the storage when each row of a restore is done
     * @param clock the clock for the time of a restore
     */
    public RealmExportService(Stores stores, LongWrite longWrite, Clock clock) {
        this.stores = stores;
        this.longWrite = longWrite;
        this.clock = clock;
    }

    /**
     * Loads every list of an export into the realm, with the IDs of the export, all or nothing.
     *
     * @param document the export
     * @param replace true to delete the data of the realm first
     * @param linking checks each Keycloak organization that a unit is linked to, or was linked to before a replace,
     *        before anything is written
     * @return the number of rows of each list
     * @throws FuhitoException when the format is unknown, the realm has data and is not replaced, a value is empty or
     *         too long for its column, has spaces around it where a write rejects them, or is not in the form that a
     *         write stores, a time is not in the form that an export gives or is in the future, a choice or the names
     *         break a rule of a write, the attributes of a row break a rule of a write against the definitions of the
     *         export, a period does not end after it starts, two rows have the same key or overlap, a kind has the
     *         code of a fixed kind, a row names a row that the export does not have or a reference item of another
     *         kind, an item has a mark that its kind cannot have, a row breaks a rule between rows of the writes or
     *         between the fields of one row, a username has no user, or the realm has no organization with an alias
     */
    public Map<String, Integer> restoreRealm(RealmExport document, boolean replace, Consumer<OrganizationId> linking) {
        return longWrite.runWrite(() -> restoreLists(document, replace, linking));
    }

    private Map<String, Integer> restoreLists(RealmExport document, boolean replace, Consumer<OrganizationId> linking) {
        Checks.requiredValue("body", document);
        if (!RealmExport.FORMAT.equals(document.format())) {
            throw FuhitoException.invalidValue("restore.format", Map.of("format", String.valueOf(document.format())));
        }
        if (!replace && !stores.export().isEmpty()) {
            throw FuhitoException.dataConflict("restore.realm_not_empty", Map.of());
        }
        RestoreCheck.requireValues(document, stores.export()::fieldLengths, Instant.now(clock));
        RestoreCheck.requireReferences(document);
        RestoreKeys.checkDocument(document);
        RestoreKinds.checkDocument(document);
        RestoreAttributes.checkDocument(document);
        RestoreRules.checkDocument(document);
        Map<String, OrganizationId> organizations = organizationIdsByAlias(document);
        Map<String, UserId> users = userIdsByUsername(document);
        if (replace) {
            stores.export().linkedOrganizations().stream()
                    .filter(id -> !organizations.containsValue(id))
                    .forEach(linking);
        }
        organizations.values().forEach(linking);
        if (replace) {
            stores.export().deleteData();
        }
        requireFreeIds(document);
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("ref-kinds", writeEach("ref-kinds", document.refKinds(), k -> stores.refKinds().insertNew(
                new RealmKind(k.id(), RefKindCode.ofStored(k.code()),
                Localized.ofDocument(k.primaryLanguage(), k.names(), RefKindName::checkedNames),
                versionOrFirst(k.version())))));
        counts.put("ref-items", writeEach("ref-items", document.refItems(), this::restoreRefItem));
        counts.put("attribute-definitions", writeEach("attribute-definitions", document.attributeDefinitions(),
                d -> stores.attributeDefinitions().insertNew(toDefinition(d))));
        Map<String, HierarchyId> hierarchyIds = new HashMap<>();
        // A replace deleted the default hierarchy, and this makes it again.
        hierarchyIds.put(HierarchyCode.DEFAULT.value(), stores.hierarchies().defaultId());
        counts.put("hierarchies", writeEach("hierarchies", document.hierarchies(), h -> {
            // The default hierarchy of the empty realm has no links yet. The one of the export takes its place,
            // with its ID and its name. An export from before this change has none.
            if (h.code().equals(HierarchyCode.DEFAULT.value())) {
                stores.hierarchies().deleteById(hierarchyIds.get(HierarchyCode.DEFAULT.value()));
            }
            stores.hierarchies().insertNew(new Hierarchy(h.id(), HierarchyCode.ofStored(h.code()), h.name(),
                    versionOrFirst(h.version())));
            hierarchyIds.put(h.code(), h.id());
        }));
        writeList("org-units", () -> restoreOrgUnits(Optional.ofNullable(document.orgUnits()).orElse(List.of()),
                hierarchyIds, organizations, counts));
        counts.put("people", writeEach("people", document.people(), p -> {
            Person person = new Person(p.id(), users.get(p.username()), null, p.attributes(),
                    SourceSystem.ofStored(p.source()), versionOrFirst(p.version()));
            stores.people().insertNew(person, Optional.ofNullable(p.versions()).orElse(List.of()).stream()
                    .map(n -> new PersonNamePeriod(n.id(), p.id(), n.validFrom(), n.validTo(),
                            Localized.ofDocument(n.primaryLanguage(), n.names(), PersonName::checkedNamesOfPeriod)))
                    .toList());
            if (p.maskedAt() != null) {
                stores.export().restoreMask(p.id(), Instant.parse(p.maskedAt()));
            }
        }));
        writeList("periods-of-service", () -> restorePeriodsOfService(Optional.ofNullable(document.periodsOfService())
                .orElse(List.of()), counts));
        writeList("assignments", () -> restoreAssignments(Optional.ofNullable(document.assignments())
                .orElse(List.of()), counts));
        counts.put("reporting-lines", writeEach("reporting-lines", document.reportingLines(),
                l -> stores.reportingLines().insertNew(
                        new ReportingLine(l.id(), l.assignmentId(), l.managerPersonId(), null,
                                ReportingLine.LineKind.valueOf(l.kind()), new ValidPeriod(l.validFrom(), l.validTo()),
                                versionOrFirst(l.version())))));
        counts.put("unit-roles", writeEach("unit-roles", document.unitRoles(),
                r -> stores.unitRoles().insertNew(new UnitRole(r.id(), r.periodOfServiceId(), null,
                        null, r.orgUnitId(), r.roleId(), r.includesDescendants(),
                        new ValidPeriod(r.validFrom(), r.validTo()), versionOrFirst(r.version())))));
        counts.put("qualifications", writeEach("qualifications", document.qualifications(),
                q -> stores.qualifications().insertNew(
                        new Qualification(q.id(), q.personId(), null, q.kindId(), q.number(),
                                new ValidPeriod(q.validFrom(), q.validTo()), q.attributes(),
                                SourceSystem.ofStored(q.source()),
                                versionOrFirst(q.version())))));
        counts.put("change-orders", writeEach("change-orders", document.changeOrders(),
                o -> stores.changeOrders().insertNew(new ChangeOrder(
                        o.id(), o.number(), o.kind(), o.title(), o.note(), o.orderDate(),
                        o.effectiveDate(), users.get(o.approver()), users.get(o.requester()),
                        o.externalReference(), o.orgUnitId(), parseInstant(o.createdAt()),
                        parseInstant(o.announcedAt()), users.get(o.announcedBy()), versionOrFirst(o.version())))));
        // An ID of another system needs the resource that has it.
        counts.put("external-ids", writeEach("external-ids", document.externalIds(), x -> {
            ExternalIdRow.ResourceKind kind = ExternalIdRow.ResourceKind.valueOf(x.resourceType());
            stores.externalIds().insertNew(new ExternalIdRow(x.id(),
                    IdKind.ofResourceKind(kind).idOf(x.resourceId().value()), SourceSystem.ofStored(x.source()),
                    ExternalId.ofOptionalField("externalId", x.externalId()),
                    versionOrFirst(x.version())));
        }));
        counts.put("erasures", writeEach("erasures", document.erasures(), e -> stores.export().restoreErasure(
                new RealmExportStore.Erasure(e.personId(), Instant.parse(e.erasedAt())))));
        stores.export().eraseAgain();
        return counts;
    }

    // The IDs of the organizations by alias. One organization has one org unit.
    private Map<String, OrganizationId> organizationIdsByAlias(RealmExport document) {
        Map<String, OrganizationId> ids = new HashMap<>();
        Map<OrganizationId, OrgUnitId> unitOfOrganization = new HashMap<>();
        for (RealmExport.Unit unit : Optional.ofNullable(document.orgUnits()).orElse(List.of())) {
            String alias = unit.organizationAlias();
            if (alias == null) {
                continue;
            }
            OrganizationId id = ids.computeIfAbsent(alias, a -> stores.organizations().idOfAlias(a).orElseThrow(
                    () -> FuhitoException.invalidValue("restore.organization_unknown", Map.of("list", "org-units", "id",
                            unit.id(), "field", "organizationAlias", "alias", a))));
            OrgUnitId other = unitOfOrganization.putIfAbsent(id, unit.id());
            if (other != null) {
                throw RestoreKeys.duplicateError("org-units", unit.id().value(), "organizationAlias", other.value());
            }
        }
        return ids;
    }

    // The IDs of the users of the people and the change orders by username. One user has one person. Keycloak finds a
    // user by a username in any case, so two usernames can name one user.
    private Map<String, UserId> userIdsByUsername(RealmExport document) {
        Map<String, UserId> ids = new HashMap<>();
        Map<UserId, PersonId> personOfUser = new HashMap<>();
        for (PersonRow person : Optional.ofNullable(document.people()).orElse(List.of())) {
            if (person.username() == null) {
                continue;
            }
            UserId id = userId(ids, "people", person.id(), "username", person.username());
            PersonId other = personOfUser.putIfAbsent(id, person.id());
            if (other != null) {
                throw RestoreKeys.duplicateError("people", person.id().value(), "username", other.value());
            }
        }
        for (RealmExport.Order order : Optional.ofNullable(document.changeOrders()).orElse(List.of())) {
            userId(ids, "change-orders", order.id(), "approver", order.approver());
            userId(ids, "change-orders", order.id(), "requester", order.requester());
            userId(ids, "change-orders", order.id(), "announcedBy", order.announcedBy());
        }
        return ids;
    }

    private UserId userId(Map<String, UserId> ids, String list, ExtensionId id, String field, String username) {
        if (username == null) {
            return null;
        }
        return ids.computeIfAbsent(username, name -> stores.users().findIdByUsername(name).orElseThrow(
                () -> FuhitoException.invalidValue("restore.username_unknown", Map.of("list", list, "id", id,
                        "field", field, "username", name))));
    }

    // A copy into a second realm of the same database names the rows of the first one by their IDs. The error does
    // not name the ID, because the row can be one of another realm.
    private void requireFreeIds(RealmExport document) {
        for (RestoreKeys.Ids ids : RestoreKeys.idsOfLists(document)) {
            if (stores.export().anyTaken(ids.list(), ids.field(), ids.ids())) {
                throw FuhitoException.dataConflict("restore.id_taken", Map.of("list", ids.list()));
            }
        }
    }

    private void restoreRefItem(RealmExport.Item i) {
        RefItem item = new RefItem(i.id(), RefKindCode.ofStored(i.kind()), AnyRefItemCode.ofStored(i.code()), null,
                i.displayOrder(), i.attributes(), i.active(), i.actingHead(), Checks.optionalEnum("unitCategory",
                UnitCategory.class, i.unitCategory(), null), versionOrFirst(i.version()), null, null);
        stores.refItems().insertNew(item, Checks.requiredValue("versions", i.versions()).stream()
                .map(n -> new RefItemPeriod(n.id(), i.id(), n.validFrom(), n.validTo(),
                        Localized.ofDocument(n.primaryLanguage(), n.names(), RefItemName::checkedNames)))
                .toList());
    }

    // Every unit comes first, so that a parent or a successor exists when a link names it.
    private void restoreOrgUnits(List<RealmExport.Unit> units, Map<String, HierarchyId> hierarchyIds,
            Map<String, OrganizationId> organizations, Map<String, Integer> counts) {
        OrgUnitStore store = stores.orgUnits();
        for (RealmExport.Unit u : units) {
            store.insertUnit(new OrgUnit(u.id(), SourceSystem.ofStored(u.source()),
                    u.organizationAlias() == null ? null : organizations.get(u.organizationAlias()),
                    BusinessDay.unitZoneOf(u.timeZone()),
                    u.dayStart(), versionOrFirst(u.version())));
            longWrite.rowDone();
        }
        for (RealmExport.Unit u : units) {
            u.versions().forEach(v -> store.insertVersion(new OrgUnitVersion(v.id(), u.id(),
                    new ValidPeriod(v.validFrom(), v.validTo()), OrgUnitCode.ofStored(v.code()),
                    Localized.ofDocument(v.primaryLanguage(), v.names(), OrgUnitName::checkedNames),
                    v.unitTypeId(), v.workLocationId(),
                    v.costCenterId(), v.displayOrder(), v.attributes())));
            longWrite.rowDone();
        }
        for (RealmExport.Unit u : units) {
            u.parents().forEach(p -> store.insertLink(new OrgUnitLink(p.id(),
                    hierarchyIds.get(p.hierarchy()), u.id(), p.parentId(),
                    new ValidPeriod(p.validFrom(), p.validTo()))));
            u.successors().forEach(s -> store.insertSuccession(new OrgUnitSuccession(s.id(), u.id(),
                    s.successorId(), s.effectiveDate())));
            longWrite.rowDone();
        }
        counts.put("org-units", units.size());
    }

    // A period of service that continues another comes after it.
    private void restorePeriodsOfService(List<PeriodOfServiceRow> rows, Map<String, Integer> counts) {
        List<PeriodOfServiceRow> ordered = new ArrayList<>(rows);
        ordered.sort(Comparator.comparing((PeriodOfServiceRow e) -> e.continuesPeriodOfServiceId() != null)
                .thenComparing(PeriodOfServiceRow::validFrom));
        Map<EmploymentId, Employment> employments = new LinkedHashMap<>();
        ordered.forEach(e -> employments.putIfAbsent(e.employmentId(), new Employment(e.employmentId(),
                e.personId(), employerOf(e), StaffNumber.ofStored(e.staffNumber()))));
        stores.periodsOfService().insertEmployments(List.copyOf(employments.values()));
        for (PeriodOfServiceRow e : ordered) {
            stores.periodsOfService().insertNew(new PeriodOfService(e.id(), e.employmentId(),
                    e.personId(), null, employerOf(e), new ValidPeriod(e.validFrom(), e.validTo()),
                    StaffNumber.ofStored(e.staffNumber()), e.endReasonId(), SourceSystem.ofStored(e.source()),
                    e.continuesPeriodOfServiceId(), versionOrFirst(e.version())));
            e.terms().forEach(t -> stores.periodsOfService().insertTerms(new PeriodOfServiceTerms(t.id(),
                    e.id(), new ValidPeriod(t.validFrom(), t.validTo()),
                    t.employmentTypeId(), t.gradeId(),
                    EmploymentStatus.valueOf(t.status()), t.leaveReasonId(), t.workPercent(),
                    t.contractEndDate(), t.attributes())));
            longWrite.rowDone();
        }
        counts.put("periods-of-service", rows.size());
    }

    private static Employer employerOf(PeriodOfServiceRow e) {
        return new Employer(e.employerId(), e.externalEmployerId());
    }

    private void restoreAssignments(List<AssignmentRows> assignments, Map<String, Integer> counts) {
        List<RealmExport.Period> rows = new ArrayList<>(assignments.stream()
                .flatMap(a -> a.periods().stream()).toList());
        rows.sort(Comparator.comparing(RealmExport.Period::validFrom));
        Map<AssignmentRowId, AssignmentRows> assignmentOfRow = new HashMap<>();
        assignments.forEach(a -> a.periods().forEach(r -> assignmentOfRow.put(r.rowId(), a)));
        for (RealmExport.Period r : rows) {
            stores.assignments().insertNew(new Assignment(r.rowId(),
                    assignmentOfRow.get(r.rowId()).assignmentId(), r.periodOfServiceId(),
                    r.orgUnitId(), new ValidPeriod(r.validFrom(), r.validTo()),
                    r.jobTitleId(), r.occupationId(),
                    r.kindId(), r.workLocationId(),
                    r.costCenterId(), r.head(), r.primary(), r.allocationPercent(),
                    r.displayOrder(), r.attributes(), SourceSystem.ofStored(r.source()),
                    versionOrFirst(assignmentOfRow.get(r.rowId()).version())));
            longWrite.rowDone();
        }
        counts.put("assignments", assignments.size());
    }

    private <T> int writeEach(String list, List<T> rows, Consumer<T> write) {
        List<T> all = rows == null ? List.of() : rows;
        writeList(list, () -> all.forEach(row -> {
            write.accept(row);
            longWrite.rowDone();
        }));
        return all.size();
    }

    // A value that is missing, or that cannot be read, is an error of the export. The restore then writes nothing.
    private static void writeList(String list, Runnable write) {
        try {
            write.run();
        } catch (NullPointerException | IllegalArgumentException | DateTimeException e) {
            throw FuhitoException.invalidValue("restore.bad_value", Map.of("list", list)).causedBy(e);
        }
    }

    /**
     * Returns a definition of an export as the realm stores it.
     *
     * @param d the definition of an export, whose target and type are choices of a write
     * @return the definition
     */
    static AttributeDefinition toDefinition(RealmExport.Definition d) {
        return new AttributeDefinition(d.id(), AttributeDefinition.Target.valueOf(d.target()), d.name(),
                AttributeDefinition.Type.valueOf(d.type()), RefKindCode.ofStored(d.refKind()), d.multiple(),
                d.required(),
                versionOrFirst(d.version()));
    }

    // An export from before versions has none.
    private static long versionOrFirst(Long version) {
        return version == null ? 1 : version;
    }

    private static Instant parseInstant(String text) {
        return text == null ? null : Instant.parse(text);
    }
}

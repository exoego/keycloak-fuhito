package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.RealmExport.AssignmentRows;
import net.exoego.keycloak.fuhito.service.RealmExport.PeriodOfServiceRow;
import net.exoego.keycloak.fuhito.service.RealmExport.PersonRow;
import net.exoego.keycloak.fuhito.service.RealmExport.QualificationRow;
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
 * Takes every stored row of one realm out page by page, and loads such rows into a realm with no data, or in place
 * of the data of a realm.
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

    /**
     * One page of one list of an export.
     *
     * @param rows the rows
     * @param lastId the ID of the last row, after which the next page starts, or null for an empty page
     */
    public record ExportPage(List<?> rows, String lastId) {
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
     * Reads one page of one list.
     *
     * @param list the name of the list, one of {@link RealmExport#LISTS}
     * @param afterId the ID after which the page starts, or null for the start
     * @param max the largest number of rows
     * @return the page
     * @throws FuhitoException when the list is unknown
     */
    public ExportPage readPage(String list, String afterId, int max) {
        RealmExportStore export = stores.export();
        return switch (Checks.requiredValue("list", list)) {
            case "ref-kinds" -> toPage(export.refKinds().readPage(afterId, max), RealmKind::id,
                    kind -> new RealmExport.ExportRefKind(kind.id(), kind.version(), kind.code(),
                            kind.names().primaryLanguage(), kind.names().byLanguage()));
            case "ref-items" -> refItems(export.refItems().readPage(afterId, max));
            case "attribute-definitions" -> toPage(export.attributeDefinitions().readPage(afterId, max),
                    AttributeDefinition::id, d -> new RealmExport.Definition(d.id(), d.version(), d.target().name(),
                            d.name(), d.type().name(), d.refKind(), d.multiple(), d.required()));
            case "hierarchies" -> toPage(export.otherHierarchies().readPage(afterId, max), Hierarchy::id,
                    h -> new RealmExport.HierarchyRow(h.id(), h.version(), h.code(), h.name()));
            case "org-units" -> orgUnits(export.orgUnits().readPage(afterId, max));
            case "people" -> peoplePage(export.allPeople().readPage(afterId, max));
            case "periods-of-service" -> periodsOfService(export.periodsOfService().readPage(afterId, max));
            case "assignments" -> assignmentsPage(export.assignmentIds().readPage(afterId, max));
            case "reporting-lines" -> toPage(export.reportingLines().readPage(afterId, max), ReportingLine::id,
                    l -> new RealmExport.Line(l.id(), l.version(), l.assignmentId(), l.managerPersonId(),
                            l.kind().name(), fromText(l.period()), toText(l.period())));
            case "unit-roles" -> toPage(export.unitRoles().readPage(afterId, max), UnitRole::id,
                    r -> new RealmExport.Role(r.id(), r.version(), r.periodOfServiceId(), r.orgUnitId(), r.roleId(),
                            r.includesDescendants(), fromText(r.period()), toText(r.period())));
            case "qualifications" -> toPage(export.allQualifications().readPage(afterId, max), Qualification::id,
                    q -> new QualificationRow(q.id(), q.version(), q.personId(), q.kindId(), q.number(),
                            fromText(q.period()), toText(q.period()), q.attributes(), q.source()));
            case "external-ids" -> toPage(export.externalIds().readPage(afterId, max), ExternalId::id,
                    x -> new RealmExport.ExternalIdRow(x.id(), x.version(), x.kind().name(), x.resourceId(),
                            x.source(), x.externalId()));
            case "change-orders" -> changeOrders(export.changeOrders().readPage(afterId, max));
            case "erasures" -> toPage(export.recordedErasures().readPage(afterId, max),
                    RealmExportStore.Erasure::personId,
                    e -> new RealmExport.Erasure(e.personId(), e.erasedAt().toString()));
            default -> throw FuhitoException.notFound("export.list_unknown", Map.of("list", list));
        };
    }

    private static <T, R> ExportPage toPage(List<T> found, Function<T, String> idOf, Function<T, R> toRow) {
        return new ExportPage(found.stream().map(toRow).toList(), found.isEmpty() ? null : idOf.apply(found.getLast()));
    }

    private ExportPage refItems(List<RefItem> items) {
        if (items.isEmpty()) {
            return new ExportPage(List.of(), null);
        }
        Map<String, List<RealmExport.ItemNames>> names = stores.export()
                .namesOf(items.stream().map(RefItem::id).toList()).stream()
                .collect(Collectors.groupingBy(RefItemPeriod::refItemId, Collectors.mapping(
                        n -> new RealmExport.ItemNames(n.id(), textOf(n.validFrom()), textOf(n.validTo()),
                                n.names().primaryLanguage(), n.names().byLanguage()),
                        Collectors.toList())));
        return new ExportPage(items.stream()
                .map(i -> new RealmExport.Item(i.id(), i.version(), i.kind(), i.code(), i.displayOrder(),
                        i.attributes(), i.active(), i.legalEntity(), i.actingHead(), i.lateral(), i.rollup(),
                        names.get(i.id())))
                .toList(), items.getLast().id());
    }

    private ExportPage orgUnits(List<OrgUnit> units) {
        List<String> ids = units.stream().map(OrgUnit::id).toList();
        if (ids.isEmpty()) {
            return new ExportPage(List.of(), null);
        }
        Map<String, String> codes = stores.orgUnits().hierarchyCodes();
        Map<String, List<OrgUnitVersion>> versions = stores.export().versionsOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitVersion::orgUnitId));
        Map<String, List<OrgUnitLink>> links = stores.export().parentLinksOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitLink::childId));
        Map<String, List<OrgUnitSuccession>> successions = stores.export().successionsOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitSuccession::predecessorId));
        return toPage(units, OrgUnit::id, unit -> new RealmExport.Unit(unit.id(), unit.version(), unit.source(),
                unit.timeZone(), unit.dayStart(),
                versions.getOrDefault(unit.id(), List.of()).stream()
                        .map(v -> new RealmExport.Version(v.id(), fromText(v.period()), toText(v.period()), v.code(),
                                v.names().primaryLanguage(), v.names().byLanguage(), v.unitTypeId(),
                                v.workLocationId(), v.costCenterId(), v.displayOrder(), v.attributes()))
                        .toList(),
                // The ID of the default hierarchy differs between realms, so the code gives the order.
                links.getOrDefault(unit.id(), List.of()).stream()
                        .map(l -> new RealmExport.Parent(l.id(), codes.get(l.hierarchyId()), l.parentId(),
                                fromText(l.period()), toText(l.period())))
                        .sorted(Comparator.comparing(RealmExport.Parent::hierarchy)
                                .thenComparing(RealmExport.Parent::validFrom))
                        .toList(),
                successions.getOrDefault(unit.id(), List.of()).stream()
                        .map(s -> new RealmExport.Succession(s.id(), s.successorId(), s.effectiveDate().toString()))
                        .toList(),
                Optional.ofNullable(unit.keycloakOrganizationId()).flatMap(stores.organizations()::aliasOf)
                        .orElse(null)));
    }

    private ExportPage peoplePage(List<Person> found) {
        Map<String, Instant> masks = found.isEmpty() ? Map.of()
                : stores.export().maskedAt(found.stream().map(Person::id).toList());
        Map<String, String> usernames = found.isEmpty() ? Map.of()
                : stores.users().usernamesOf(found.stream().map(Person::userId).filter(Objects::nonNull).toList());
        return toPage(found, Person::id, p -> new PersonRow(p.id(), p.version(), usernames.get(p.userId()),
                p.names() == null ? null : p.names().primaryLanguage(),
                p.names() == null ? null : p.names().byLanguage(), p.attributes(), p.source(),
                Optional.ofNullable(masks.get(p.id())).map(Instant::toString).orElse(null)));
    }

    private ExportPage periodsOfService(List<PeriodOfService> found) {
        Map<String, List<EmploymentTerms>> terms = found.isEmpty() ? Map.of()
                : stores.export().termsOf(found.stream().map(PeriodOfService::id).toList()).stream()
                        .collect(Collectors.groupingBy(EmploymentTerms::periodOfServiceId));
        return toPage(found, PeriodOfService::id, e -> new PeriodOfServiceRow(e.id(), e.version(), e.employmentId(),
                e.personId(),
                e.employer().legalEntityId(), e.employer().externalEmployerId(),
                fromText(e.period()), toText(e.period()), e.staffNumber(), e.endReasonId(), e.source(),
                e.continuesPeriodOfServiceId(), terms.getOrDefault(e.id(), List.of()).stream()
                        .map(t -> new RealmExport.Terms(t.id(), fromText(t.period()), toText(t.period()),
                                t.employmentTypeId(), t.gradeId(), t.status().name(), t.leaveReasonId(),
                                t.workPercent(), Objects.toString(t.contractEndDate(), null), t.attributes()))
                        .toList()));
    }

    private ExportPage assignmentsPage(List<String> ids) {
        Map<String, List<Assignment>> rows = ids.isEmpty() ? Map.of()
                : stores.export().rowsOf(ids).stream().collect(Collectors.groupingBy(Assignment::assignmentId));
        // The rows of one assignment share its version.
        return toPage(ids, Function.identity(), id -> new AssignmentRows(id, rows.get(id).getFirst().version(),
                rows.get(id).stream()
                        .map(a -> new RealmExport.Period(a.rowId(), a.periodOfServiceId(), a.orgUnitId(),
                                fromText(a.period()), toText(a.period()), a.jobTitleId(), a.occupationId(), a.kindId(),
                                a.workLocationId(), a.costCenterId(), a.head(), a.primary(), a.allocationPercent(),
                                a.displayOrder(), a.attributes(), a.source()))
                        .toList()));
    }

    // A user that Keycloak no longer has gives no username. The restored record then has no link.
    private ExportPage changeOrders(List<ChangeOrder> found) {
        Map<String, String> usernames = found.isEmpty() ? Map.of() : stores.users().usernamesOf(found.stream()
                .flatMap(o -> Stream.of(o.approverUserId(), o.requesterUserId(), o.announcedByUserId()))
                .filter(Objects::nonNull).distinct().toList());
        return toPage(found, ChangeOrder::id, o -> new RealmExport.Order(o.id(), o.version(), o.number(), o.kind(),
                o.title(), o.note(), textOf(o.orderDate()), textOf(o.effectiveDate()),
                usernames.get(o.approverUserId()), usernames.get(o.requesterUserId()), o.externalReference(),
                textOf(o.createdAt()), textOf(o.announcedAt()),
                usernameInRealm(usernames.get(o.announcedByUserId()), o.announcedByUserId())));
    }

    // An admin of another realm, such as master, can act in this realm. Some Keycloak versions still find that
    // admin by ID, but a restore could not find the username here.
    private String usernameInRealm(String username, String userId) {
        return username != null && stores.users().findIdByUsername(username).filter(userId::equals).isPresent()
                ? username : null;
    }

    private static String fromText(ValidPeriod period) {
        return period.from().toString();
    }

    private static String toText(ValidPeriod period) {
        return textOf(period.to());
    }

    private static String textOf(Object value) {
        return Objects.toString(value, null);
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
    public Map<String, Integer> restoreRealm(RealmExport document, boolean replace, Consumer<String> linking) {
        return longWrite.runWrite(() -> restoreLists(document, replace, linking));
    }

    private Map<String, Integer> restoreLists(RealmExport document, boolean replace, Consumer<String> linking) {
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
        Map<String, String> organizations = organizationIdsByAlias(document);
        Map<String, String> users = userIdsByUsername(document);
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
                new RealmKind(k.id(), k.code(), RefKindName.checkedNames(k.primaryLanguage(), k.names()),
                        versionOrFirst(k.version())))));
        counts.put("ref-items", writeEach("ref-items", document.refItems(), this::restoreRefItem));
        counts.put("attribute-definitions", writeEach("attribute-definitions", document.attributeDefinitions(),
                d -> stores.attributeDefinitions().insertNew(toDefinition(d))));
        Map<String, String> hierarchyIds = new HashMap<>();
        // A replace deleted the default hierarchy, and this makes it again.
        hierarchyIds.put(Hierarchy.DEFAULT_CODE, stores.hierarchies().defaultId());
        counts.put("hierarchies", writeEach("hierarchies", document.hierarchies(), h -> {
            // The default hierarchy of the empty realm has no links yet. The one of the export takes its place,
            // with its ID and its name. An export from before this change has none.
            if (h.code().equals(Hierarchy.DEFAULT_CODE)) {
                stores.hierarchies().deleteById(hierarchyIds.get(Hierarchy.DEFAULT_CODE));
            }
            stores.hierarchies().insertNew(new Hierarchy(h.id(), h.code(), h.name(), versionOrFirst(h.version())));
            hierarchyIds.put(h.code(), h.id());
        }));
        writeList("org-units", () -> restoreOrgUnits(Optional.ofNullable(document.orgUnits()).orElse(List.of()),
                hierarchyIds, organizations, counts));
        counts.put("people", writeEach("people", document.people(), p -> {
            stores.people().insertNew(new Person(p.id(), users.get(p.username()),
                    PersonName.checkedNames(p.primaryLanguage(), p.names()), p.attributes(), p.source(),
                    versionOrFirst(p.version())));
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
                                ReportingLine.LineKind.valueOf(l.kind()), parsePeriod(l.validFrom(), l.validTo()),
                                versionOrFirst(l.version())))));
        counts.put("unit-roles", writeEach("unit-roles", document.unitRoles(),
                r -> stores.unitRoles().insertNew(new UnitRole(r.id(),
                        r.periodOfServiceId(), null, null, r.orgUnitId(), r.roleId(), r.includesDescendants(),
                        parsePeriod(r.validFrom(), r.validTo()), versionOrFirst(r.version())))));
        counts.put("qualifications", writeEach("qualifications", document.qualifications(),
                q -> stores.qualifications().insertNew(
                        new Qualification(q.id(), q.personId(), null, q.kindId(), q.number(), parsePeriod(q.validFrom(),
                                q.validTo()), q.attributes(), q.source(), versionOrFirst(q.version())))));
        counts.put("change-orders", writeEach("change-orders", document.changeOrders(),
                o -> stores.changeOrders().insertNew(new ChangeOrder(
                        o.id(), o.number(), o.kind(), o.title(), o.note(), parseDate(o.orderDate()),
                        parseDate(o.effectiveDate()), users.get(o.approver()), users.get(o.requester()),
                        o.externalReference(), parseInstant(o.createdAt()), parseInstant(o.announcedAt()),
                        users.get(o.announcedBy()), versionOrFirst(o.version())))));
        // An ID of another system needs the resource that has it.
        counts.put("external-ids", writeEach("external-ids", document.externalIds(),
                x -> stores.externalIds().insertNew(new ExternalId(
                        x.id(), ExternalId.ResourceKind.valueOf(x.resourceType()), x.resourceId(), x.source(),
                        x.externalId(), versionOrFirst(x.version())))));
        counts.put("erasures", writeEach("erasures", document.erasures(), e -> stores.export().restoreErasure(
                new RealmExportStore.Erasure(Objects.requireNonNull(e.personId()), Instant.parse(e.erasedAt())))));
        stores.export().eraseAgain();
        return counts;
    }

    // The IDs of the organizations by alias. One organization has one org unit.
    private Map<String, String> organizationIdsByAlias(RealmExport document) {
        Map<String, String> ids = new HashMap<>();
        Map<String, String> unitOfOrganization = new HashMap<>();
        for (RealmExport.Unit unit : Optional.ofNullable(document.orgUnits()).orElse(List.of())) {
            String alias = unit.organizationAlias();
            if (alias == null) {
                continue;
            }
            String id = ids.computeIfAbsent(alias, a -> stores.organizations().idOfAlias(a).orElseThrow(
                    () -> FuhitoException.invalidValue("restore.organization_unknown", Map.of("list", "org-units", "id",
                            unit.id(), "field", "organizationAlias", "alias", a))));
            String other = unitOfOrganization.putIfAbsent(id, unit.id());
            if (other != null) {
                throw RestoreKeys.duplicateError("org-units", unit.id(), "organizationAlias", other);
            }
        }
        return ids;
    }

    // The IDs of the users of the people and the change orders by username. One user has one person. Keycloak finds a
    // user by a username in any case, so two usernames can name one user.
    private Map<String, String> userIdsByUsername(RealmExport document) {
        Map<String, String> ids = new HashMap<>();
        Map<String, String> personOfUser = new HashMap<>();
        for (PersonRow person : Optional.ofNullable(document.people()).orElse(List.of())) {
            if (person.username() == null) {
                continue;
            }
            String id = userId(ids, "people", person.id(), "username", person.username());
            String other = personOfUser.putIfAbsent(id, person.id());
            if (other != null) {
                throw RestoreKeys.duplicateError("people", person.id(), "username", other);
            }
        }
        for (RealmExport.Order order : Optional.ofNullable(document.changeOrders()).orElse(List.of())) {
            userId(ids, "change-orders", order.id(), "approver", order.approver());
            userId(ids, "change-orders", order.id(), "requester", order.requester());
            userId(ids, "change-orders", order.id(), "announcedBy", order.announcedBy());
        }
        return ids;
    }

    private String userId(Map<String, String> ids, String list, String id, String field, String username) {
        if (username == null) {
            return null;
        }
        return ids.computeIfAbsent(username, name -> stores.users().findIdByUsername(name).orElseThrow(
                () -> FuhitoException.invalidValue("restore.username_unknown", Map.of("list", list, "id", id, "field",
                        field, "username", name))));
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
        RefItem item = new RefItem(i.id(), i.kind(), i.code(), null, i.displayOrder(), i.attributes(), i.active(),
                i.legalEntity(), i.actingHead(), i.lateral(), i.rollup(), versionOrFirst(i.version()), null, null);
        stores.refItems().insertNew(item, Checks.requiredValue("versions", i.versions()).stream()
                .map(n -> new RefItemPeriod(n.id(), i.id(), parseDate(n.validFrom()), parseDate(n.validTo()),
                        RefItemName.checkedNames(n.primaryLanguage(), n.names())))
                .toList());
    }

    // Every unit comes first, so that a parent or a successor exists when a link names it.
    private void restoreOrgUnits(List<RealmExport.Unit> units, Map<String, String> hierarchyIds,
            Map<String, String> organizations, Map<String, Integer> counts) {
        OrgUnitStore store = stores.orgUnits();
        for (RealmExport.Unit u : units) {
            store.insertUnit(new OrgUnit(u.id(), u.source(),
                    u.organizationAlias() == null ? null : organizations.get(u.organizationAlias()), u.timeZone(),
                    u.dayStart(), versionOrFirst(u.version())));
            longWrite.rowDone();
        }
        for (RealmExport.Unit u : units) {
            u.versions().forEach(v -> store.insertVersion(new OrgUnitVersion(v.id(), u.id(), parsePeriod(v.validFrom(),
                    v.validTo()), v.code(), Localized.checkedValues(v.primaryLanguage(), v.names(),
                    (field, name) -> name.checkedAt(field)), v.unitTypeId(),
                    v.workLocationId(), v.costCenterId(), v.displayOrder(), v.attributes())));
            longWrite.rowDone();
        }
        for (RealmExport.Unit u : units) {
            u.parents().forEach(p -> store.insertLink(new OrgUnitLink(p.id(), hierarchyIds.get(p.hierarchy()),
                    u.id(), p.parentId(), parsePeriod(p.validFrom(), p.validTo()))));
            u.successors().forEach(s -> store.insertSuccession(new OrgUnitSuccession(s.id(), u.id(),
                    s.successorId(), LocalDate.parse(s.effectiveDate()))));
            longWrite.rowDone();
        }
        counts.put("org-units", units.size());
    }

    // A period of service that continues another comes after it.
    private void restorePeriodsOfService(List<PeriodOfServiceRow> rows, Map<String, Integer> counts) {
        List<PeriodOfServiceRow> ordered = new ArrayList<>(rows);
        ordered.sort(Comparator.comparing((PeriodOfServiceRow e) -> e.continuesPeriodOfServiceId() != null)
                .thenComparing(PeriodOfServiceRow::validFrom));
        Map<String, Employment> employments = new LinkedHashMap<>();
        ordered.forEach(e -> employments.putIfAbsent(e.employmentId(), new Employment(e.employmentId(), e.personId(),
                new Employer(e.employerId(), e.externalEmployerId()), e.staffNumber())));
        stores.periodsOfService().insertEmployments(List.copyOf(employments.values()));
        for (PeriodOfServiceRow e : ordered) {
            stores.periodsOfService().insertNew(new PeriodOfService(e.id(), e.employmentId(), e.personId(), null,
                    new Employer(e.employerId(), e.externalEmployerId()),
                    parsePeriod(e.validFrom(), e.validTo()), e.staffNumber(), e.endReasonId(), e.source(),
                    e.continuesPeriodOfServiceId(), versionOrFirst(e.version())));
            e.terms().forEach(t -> stores.periodsOfService().insertTerms(new EmploymentTerms(t.id(), e.id(),
                    parsePeriod(t.validFrom(), t.validTo()), t.employmentTypeId(), t.gradeId(),
                    EmploymentStatus.valueOf(t.status()), t.leaveReasonId(), t.workPercent(),
                    parseDate(t.contractEndDate()), t.attributes())));
            longWrite.rowDone();
        }
        counts.put("periods-of-service", rows.size());
    }

    private void restoreAssignments(List<AssignmentRows> assignments, Map<String, Integer> counts) {
        List<RealmExport.Period> rows = new ArrayList<>(assignments.stream()
                .flatMap(a -> a.periods().stream()).toList());
        rows.sort(Comparator.comparing(RealmExport.Period::validFrom));
        Map<String, AssignmentRows> assignmentOfRow = new HashMap<>();
        assignments.forEach(a -> a.periods().forEach(r -> assignmentOfRow.put(r.rowId(), a)));
        for (RealmExport.Period r : rows) {
            stores.assignments().insertNew(new Assignment(r.rowId(),
                    assignmentOfRow.get(r.rowId()).assignmentId(), r.periodOfServiceId(), r.orgUnitId(),
                    parsePeriod(r.validFrom(), r.validTo()), r.jobTitleId(), r.occupationId(), r.kindId(),
                    r.workLocationId(), r.costCenterId(), r.head(), r.primary(), r.allocationPercent(),
                    r.displayOrder(), r.attributes(), r.source(),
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
                AttributeDefinition.Type.valueOf(d.type()), d.refKind(), d.multiple(), d.required(),
                versionOrFirst(d.version()));
    }

    // An export from before versions has none.
    private static long versionOrFirst(Long version) {
        return version == null ? 1 : version;
    }

    private static ValidPeriod parsePeriod(String from, String to) {
        return new ValidPeriod(LocalDate.parse(from), to == null ? null : LocalDate.parse(to));
    }

    private static LocalDate parseDate(String text) {
        return text == null ? null : LocalDate.parse(text);
    }

    private static Instant parseInstant(String text) {
        return text == null ? null : Instant.parse(text);
    }
}

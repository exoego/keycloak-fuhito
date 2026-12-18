package net.exoego.keycloak.fuhito.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.EmploymentTermsId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccessionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.RefItemPeriodId;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.service.RealmExport.AssignmentRows;
import net.exoego.keycloak.fuhito.service.RealmExport.PeriodOfServiceRow;
import net.exoego.keycloak.fuhito.service.RealmExport.PersonRow;
import net.exoego.keycloak.fuhito.service.RealmExport.QualificationRow;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;
import net.exoego.keycloak.fuhito.store.RealmExportStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Reads every stored row of one realm out page by page, in the form of an export.
 */
public final class RealmExportPages {

    /**
     * One page of one list of an export.
     *
     * @param rows the rows
     * @param lastId the ID of the last row, after which the next page starts, or null for an empty page
     */
    public record ExportPage(List<?> rows, String lastId) {
    }

    private final RealmExportStore export;
    private final OrgUnitStore orgUnits;
    private final UserDirectory users;
    private final OrganizationDirectory organizations;

    /**
     * Creates the reads of one realm.
     *
     * @param export the reads of every row
     * @param orgUnits the org units, for the codes of the hierarchies
     * @param users the users of the realm, for their usernames
     * @param organizations the Keycloak organizations of the realm, for their aliases
     */
    public RealmExportPages(RealmExportStore export, OrgUnitStore orgUnits, UserDirectory users,
            OrganizationDirectory organizations) {
        this.export = export;
        this.orgUnits = orgUnits;
        this.users = users;
        this.organizations = organizations;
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
        return switch (Checks.requiredValue("list", list)) {
            case "ref-kinds" -> toPage(export.refKinds().readPage(afterId, max), RealmKind::id,
                    kind -> new RealmExport.ExportRefKind(new RefKindId(kind.id()), kind.version(), kind.code(),
                            kind.names().primaryLanguage(), kind.names().byLanguage()));
            case "ref-items" -> refItems(export.refItems().readPage(afterId, max));
            case "attribute-definitions" -> toPage(export.attributeDefinitions().readPage(afterId, max),
                    AttributeDefinition::id, d -> new RealmExport.Definition(new AttributeDefinitionId(d.id()),
                            d.version(), d.target().name(), d.name(), d.type().name(), d.refKind(), d.multiple(),
                            d.required()));
            case "hierarchies" -> toPage(export.otherHierarchies().readPage(afterId, max), Hierarchy::id,
                    h -> new RealmExport.HierarchyRow(new HierarchyId(h.id()), h.version(), h.code(), h.name()));
            case "org-units" -> orgUnits(export.orgUnits().readPage(afterId, max));
            case "people" -> peoplePage(export.allPeople().readPage(afterId, max));
            case "periods-of-service" -> periodsOfService(export.periodsOfService().readPage(afterId, max));
            case "assignments" -> assignmentsPage(export.assignmentIds().readPage(afterId, max));
            case "reporting-lines" -> toPage(export.reportingLines().readPage(afterId, max), ReportingLine::id,
                    l -> new RealmExport.Line(new ReportingLineId(l.id()), l.version(),
                            new AssignmentId(l.assignmentId()), new PersonId(l.managerPersonId()), l.kind().name(),
                            l.period().from(), l.period().to()));
            case "unit-roles" -> toPage(export.unitRoles().readPage(afterId, max), UnitRole::id,
                    r -> new RealmExport.Role(new UnitRoleId(r.id()), r.version(),
                            new PeriodOfServiceId(r.periodOfServiceId()), new OrgUnitId(r.orgUnitId()),
                            new RefItemId(r.roleId()), r.includesDescendants(), r.period().from(), r.period().to()));
            case "qualifications" -> toPage(export.allQualifications().readPage(afterId, max), Qualification::id,
                    q -> new QualificationRow(new QualificationId(q.id()), q.version(), new PersonId(q.personId()),
                            new RefItemId(q.kindId()), q.number(), q.period().from(), q.period().to(),
                            q.attributes(), q.source()));
            case "external-ids" -> toPage(export.externalIds().readPage(afterId, max), ExternalId::id,
                    x -> new RealmExport.ExternalIdRow(new ExternalIdRowId(x.id()), x.version(), x.kind().name(),
                            new ResourceId(x.resourceId()), x.source(), x.externalId()));
            case "change-orders" -> changeOrders(export.changeOrders().readPage(afterId, max));
            case "erasures" -> toPage(export.recordedErasures().readPage(afterId, max),
                    RealmExportStore.Erasure::personId,
                    e -> new RealmExport.Erasure(new PersonId(e.personId()), e.erasedAt().toString()));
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
        Map<String, List<RealmExport.ItemNames>> names = export
                .namesOf(items.stream().map(RefItem::id).toList()).stream()
                .collect(Collectors.groupingBy(RefItemPeriod::refItemId, Collectors.mapping(
                        n -> new RealmExport.ItemNames(new RefItemPeriodId(n.id()), n.validFrom(), n.validTo(),
                                n.names().primaryLanguage(), n.names().byLanguage()),
                        Collectors.toList())));
        return new ExportPage(items.stream()
                .map(i -> new RealmExport.Item(new RefItemId(i.id()), i.version(), i.kind(), i.code(),
                        i.displayOrder(), i.attributes(), i.active(), i.legalEntity(), i.actingHead(), i.lateral(),
                        i.rollup(), names.get(i.id())))
                .toList(), items.getLast().id());
    }

    private ExportPage orgUnits(List<OrgUnit> units) {
        List<String> ids = units.stream().map(OrgUnit::id).toList();
        if (ids.isEmpty()) {
            return new ExportPage(List.of(), null);
        }
        Map<String, String> codes = orgUnits.hierarchyCodes();
        Map<String, List<OrgUnitVersion>> versions = export.versionsOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitVersion::orgUnitId));
        Map<String, List<OrgUnitLink>> links = export.parentLinksOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitLink::childId));
        Map<String, List<OrgUnitSuccession>> successions = export.successionsOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitSuccession::predecessorId));
        return toPage(units, OrgUnit::id, unit -> new RealmExport.Unit(new OrgUnitId(unit.id()), unit.version(),
                unit.source(), unit.timeZone(), unit.dayStart(),
                versions.getOrDefault(unit.id(), List.of()).stream()
                        .map(v -> new RealmExport.Version(new OrgUnitVersionId(v.id()), v.period().from(),
                                v.period().to(), v.code(), v.names().primaryLanguage(), v.names().byLanguage(),
                                itemIdOf(v.unitTypeId()), itemIdOf(v.workLocationId()), itemIdOf(v.costCenterId()),
                                v.displayOrder(), v.attributes()))
                        .toList(),
                // The ID of the default hierarchy differs between realms, so the code gives the order.
                links.getOrDefault(unit.id(), List.of()).stream()
                        .map(l -> new RealmExport.Parent(new OrgUnitLinkId(l.id()), codes.get(l.hierarchyId()),
                                new OrgUnitId(l.parentId()), l.period().from(), l.period().to()))
                        .sorted(Comparator.comparing(RealmExport.Parent::hierarchy)
                                .thenComparing(RealmExport.Parent::validFrom))
                        .toList(),
                successions.getOrDefault(unit.id(), List.of()).stream()
                        .map(s -> new RealmExport.Succession(new OrgUnitSuccessionId(s.id()),
                                new OrgUnitId(s.successorId()), s.effectiveDate()))
                        .toList(),
                Optional.ofNullable(unit.keycloakOrganizationId()).flatMap(organizations::aliasOf)
                        .orElse(null)));
    }

    private ExportPage peoplePage(List<Person> found) {
        Map<String, Instant> masks = found.isEmpty() ? Map.of()
                : export.maskedAt(found.stream().map(Person::id).toList());
        Map<String, String> usernames = found.isEmpty() ? Map.of()
                : users.usernamesOf(found.stream().map(Person::userId).filter(Objects::nonNull).toList());
        return toPage(found, Person::id, p -> new PersonRow(new PersonId(p.id()), p.version(),
                usernames.get(p.userId()), p.names() == null ? null : p.names().primaryLanguage(),
                p.names() == null ? null : p.names().byLanguage(), p.attributes(), p.source(),
                Optional.ofNullable(masks.get(p.id())).map(Instant::toString).orElse(null)));
    }

    private ExportPage periodsOfService(List<PeriodOfService> found) {
        Map<String, List<EmploymentTerms>> terms = found.isEmpty() ? Map.of()
                : export.termsOf(found.stream().map(PeriodOfService::id).toList()).stream()
                        .collect(Collectors.groupingBy(EmploymentTerms::periodOfServiceId));
        return toPage(found, PeriodOfService::id, e -> new PeriodOfServiceRow(new PeriodOfServiceId(e.id()),
                e.version(), new EmploymentId(e.employmentId()), new PersonId(e.personId()),
                ExtensionId.ofText(e.employer().legalEntityId(), OrgUnitId::new),
                itemIdOf(e.employer().externalEmployerId()), e.period().from(), e.period().to(), e.staffNumber(),
                itemIdOf(e.endReasonId()), e.source(),
                ExtensionId.ofText(e.continuesPeriodOfServiceId(), PeriodOfServiceId::new),
                terms.getOrDefault(e.id(), List.of()).stream()
                        .map(t -> new RealmExport.Terms(new EmploymentTermsId(t.id()), t.period().from(),
                                t.period().to(), itemIdOf(t.employmentTypeId()), itemIdOf(t.gradeId()),
                                t.status().name(), itemIdOf(t.leaveReasonId()), t.workPercent(), t.contractEndDate(),
                                t.attributes()))
                        .toList()));
    }

    private ExportPage assignmentsPage(List<String> ids) {
        Map<String, List<Assignment>> rows = ids.isEmpty() ? Map.of()
                : export.rowsOf(ids).stream().collect(Collectors.groupingBy(Assignment::assignmentId));
        // The rows of one assignment share its version.
        return toPage(ids, Function.identity(), id -> new AssignmentRows(new AssignmentId(id),
                rows.get(id).getFirst().version(), rows.get(id).stream()
                        .map(a -> new RealmExport.Period(new AssignmentRowId(a.rowId()),
                                new PeriodOfServiceId(a.periodOfServiceId()), new OrgUnitId(a.orgUnitId()),
                                a.period().from(), a.period().to(), itemIdOf(a.jobTitleId()),
                                itemIdOf(a.occupationId()), itemIdOf(a.kindId()), itemIdOf(a.workLocationId()),
                                itemIdOf(a.costCenterId()), a.head(), a.primary(), a.allocationPercent(),
                                a.displayOrder(), a.attributes(), a.source()))
                        .toList()));
    }

    // A user that Keycloak no longer has gives no username. The restored record then has no link.
    private ExportPage changeOrders(List<ChangeOrder> found) {
        Map<String, String> usernames = found.isEmpty() ? Map.of() : users.usernamesOf(found.stream()
                .flatMap(o -> Stream.of(o.approverUserId(), o.requesterUserId(), o.announcedByUserId()))
                .filter(Objects::nonNull).distinct().toList());
        return toPage(found, ChangeOrder::id, o -> new RealmExport.Order(new ChangeOrderId(o.id()), o.version(),
                o.number(), o.kind(), o.title(), o.note(), o.orderDate(), o.effectiveDate(),
                usernames.get(o.approverUserId()), usernames.get(o.requesterUserId()), o.externalReference(),
                textOf(o.createdAt()), textOf(o.announcedAt()),
                usernameInRealm(usernames.get(o.announcedByUserId()), o.announcedByUserId())));
    }

    // An admin of another realm, such as master, can act in this realm. Some Keycloak versions still find that
    // admin by ID, but a restore could not find the username here.
    private String usernameInRealm(String username, String userId) {
        return username != null && users.findIdByUsername(username).filter(userId::equals).isPresent()
                ? username : null;
    }

    private static String textOf(Object value) {
        return Objects.toString(value, null);
    }

    private static RefItemId itemIdOf(String id) {
        return ExtensionId.ofText(id, RefItemId::new);
    }
}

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
import net.exoego.keycloak.fuhito.domain.BusinessDay;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriod;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemPeriod;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;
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
            case "ref-kinds" -> toPage(export.refKinds().readPage(afterId, max), kind -> kind.id().value(),
                    kind -> new RealmExport.ExportRefKind(kind.id(), kind.version(), kind.code().value(),
                            LanguageTags.textOf(kind.names().primaryLanguage()),
                            LanguageTags.keysAsText(kind.names().byLanguage())));
            case "ref-items" -> refItems(export.refItems().readPage(afterId, max));
            case "attribute-definitions" -> toPage(export.attributeDefinitions().readPage(afterId, max),
                    d -> d.id().value(), d -> new RealmExport.Definition(d.id(),
                            d.version(), d.target().name(), d.name(), d.type().name(), RefKindCode.textOf(d.refKind()),
                            d.multiple(),
                            d.required()));
            case "hierarchies" -> toPage(export.otherHierarchies().readPage(afterId, max), h -> h.id().value(),
                    h -> new RealmExport.HierarchyRow(h.id(), h.version(), h.code().value(), h.name()));
            case "org-units" -> orgUnits(export.orgUnits().readPage(afterId, max));
            case "people" -> peoplePage(export.allPeople().readPage(afterId, max));
            case "periods-of-service" -> periodsOfService(export.periodsOfService().readPage(afterId, max));
            case "assignments" -> assignmentsPage(export.assignmentIds().readPage(afterId, max));
            case "reporting-lines" -> toPage(export.reportingLines().readPage(afterId, max), line -> line.id().value(),
                    l -> new RealmExport.Line(l.id(), l.version(),
                            l.assignmentId(), l.managerPersonId(), l.kind().name(),
                            l.period().from(), l.period().to()));
            case "unit-roles" -> toPage(export.unitRoles().readPage(afterId, max), role -> role.id().value(),
                    r -> new RealmExport.Role(r.id(), r.version(),
                            r.periodOfServiceId(), r.orgUnitId(),
                            r.roleId(), r.includesDescendants(), r.period().from(), r.period().to()));
            case "qualifications" -> toPage(export.allQualifications().readPage(afterId, max), q -> q.id().value(),
                    q -> new QualificationRow(q.id(), q.version(), q.personId(),
                            q.kindId(), q.number(), q.period().from(), q.period().to(),
                            q.attributes(), SourceSystem.textOf(q.source())));
            case "external-ids" -> toPage(export.externalIds().readPage(afterId, max), x -> x.id().value(),
                    x -> new RealmExport.ExternalIdRow(x.id(), x.version(), x.resourceKind().name(),
                            new AnyResourceId(x.resourceId().value()), SourceSystem.textOf(x.source()),
                            ExternalId.textOf(x.externalId())));
            case "change-orders" -> changeOrders(export.changeOrders().readPage(afterId, max));
            case "erasures" -> toPage(export.recordedErasures().readPage(afterId, max),
                    e -> e.personId().value(), e -> new RealmExport.Erasure(e.personId(), e.erasedAt().toString()));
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
        Map<RefItemId, List<RealmExport.ItemNames>> names = export
                .namesOf(items.stream().map(RefItem::id).toList()).stream()
                .collect(Collectors.groupingBy(RefItemPeriod::refItemId, Collectors.mapping(
                        n -> new RealmExport.ItemNames(n.id(), n.validFrom(), n.validTo(),
                                LanguageTags.textOf(n.names().primaryLanguage()),
                                LanguageTags.keysAsText(n.names().byLanguage())),
                        Collectors.toList())));
        return new ExportPage(items.stream()
                .map(i -> new RealmExport.Item(i.id(), i.version(), i.kind().value(), i.code().value(),
                        i.displayOrder(), i.attributes(), i.active(), i.actingHead(),
                        i.unitCategory() == null ? null : i.unitCategory().name(), names.get(i.id())))
                .toList(), items.getLast().id().value());
    }

    private ExportPage orgUnits(List<OrgUnit> units) {
        List<OrgUnitId> ids = units.stream().map(OrgUnit::id).toList();
        if (ids.isEmpty()) {
            return new ExportPage(List.of(), null);
        }
        Map<HierarchyId, HierarchyCode> codes = orgUnits.hierarchyCodes();
        Map<OrgUnitId, List<OrgUnitVersion>> versions = export.versionsOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitVersion::orgUnitId));
        Map<OrgUnitId, List<OrgUnitLink>> links = export.parentLinksOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitLink::childId));
        Map<OrgUnitId, List<OrgUnitSuccession>> successions = export.successionsOf(ids).stream()
                .collect(Collectors.groupingBy(OrgUnitSuccession::predecessorId));
        return toPage(units, unit -> unit.id().value(), unit -> new RealmExport.Unit(unit.id(), unit.version(),
                SourceSystem.textOf(unit.source()), BusinessDay.textOf(unit.timeZone()), unit.dayStart(),
                versions.getOrDefault(unit.id(), List.of()).stream()
                        .map(v -> new RealmExport.Version(v.id(), v.period().from(),
                                v.period().to(), OrgUnitCode.textOf(v.code()),
                                LanguageTags.textOf(v.names().primaryLanguage()),
                                LanguageTags.keysAsText(v.names().byLanguage()),
                                v.unitTypeId(), v.workLocationId(), v.costCenterId(),
                                v.displayOrder(), v.attributes()))
                        .toList(),
                // The ID of the default hierarchy differs between realms, so the code gives the order.
                links.getOrDefault(unit.id(), List.of()).stream()
                        .map(l -> new RealmExport.Parent(l.id(), codes.get(l.hierarchyId()).value(),
                                l.parentId(), l.period().from(), l.period().to()))
                        .sorted(Comparator.comparing(RealmExport.Parent::hierarchy)
                                .thenComparing(RealmExport.Parent::validFrom))
                        .toList(),
                successions.getOrDefault(unit.id(), List.of()).stream()
                        .map(s -> new RealmExport.Succession(s.id(),
                                s.successorId(), s.effectiveDate()))
                        .toList(),
                Optional.ofNullable(unit.keycloakOrganizationId()).flatMap(organizations::aliasOf)
                        .orElse(null)));
    }

    private ExportPage peoplePage(List<Person> found) {
        Map<PersonId, Instant> masks = found.isEmpty() ? Map.of()
                : export.maskedAt(found.stream().map(Person::id).toList());
        Map<UserId, String> usernames = found.isEmpty() ? Map.of()
                : users.usernamesOf(found.stream().map(Person::userId).filter(Objects::nonNull).toList());
        Map<PersonId, List<RealmExport.PersonRowNames>> names = found.isEmpty() ? Map.of()
                : export.namesOfPeople(found.stream().map(Person::id).toList()).stream()
                        .collect(Collectors.groupingBy(PersonNamePeriod::personId, Collectors.mapping(
                                n -> new RealmExport.PersonRowNames(n.id(), n.validFrom(), n.validTo(),
                                        LanguageTags.textOf(n.names().primaryLanguage()),
                                        LanguageTags.keysAsText(n.names().byLanguage())),
                                Collectors.toList())));
        return toPage(found, p -> p.id().value(), p -> new PersonRow(p.id(), p.version(),
                usernames.get(p.userId()), p.attributes(), SourceSystem.textOf(p.source()),
                Optional.ofNullable(masks.get(p.id())).map(Instant::toString).orElse(null),
                names.getOrDefault(p.id(), List.of())));
    }

    private ExportPage periodsOfService(List<PeriodOfService> found) {
        Map<PeriodOfServiceId, List<PeriodOfServiceTerms>> terms = found.isEmpty() ? Map.of()
                : export.termsOf(found.stream().map(PeriodOfService::id).toList()).stream()
                        .collect(Collectors.groupingBy(PeriodOfServiceTerms::periodOfServiceId));
        return toPage(found, e -> e.id().value(), e -> new PeriodOfServiceRow(e.id(),
                e.version(), e.employmentId(), e.personId(),
                e.employer().legalEntityId(),
                e.employer().externalEmployerId(), e.period().from(), e.period().to(),
                StaffNumber.textOf(e.staffNumber()),
                e.endReasonId(), SourceSystem.textOf(e.source()),
                e.continuesPeriodOfServiceId(),
                terms.getOrDefault(e.id(), List.of()).stream()
                        .map(t -> new RealmExport.Terms(t.id(), t.period().from(),
                                t.period().to(), t.employmentTypeId(), t.gradeId(),
                                t.status().name(), t.leaveReasonId(), t.workPercent(), t.contractEndDate(),
                                t.attributes()))
                        .toList()));
    }

    private ExportPage assignmentsPage(List<String> texts) {
        List<AssignmentId> ids = texts.stream().map(AssignmentId::new).toList();
        Map<AssignmentId, List<Assignment>> rows = ids.isEmpty() ? Map.of()
                : export.rowsOf(ids).stream().collect(Collectors.groupingBy(Assignment::assignmentId));
        // The rows of one assignment share its version.
        return toPage(ids, AssignmentId::value, id -> new AssignmentRows(id,
                rows.get(id).getFirst().version(), rows.get(id).stream()
                        .map(a -> new RealmExport.Period(a.rowId(),
                                a.periodOfServiceId(), a.orgUnitId(),
                                a.period().from(), a.period().to(), a.jobTitleId(),
                                a.occupationId(), a.kindId(), a.workLocationId(),
                                a.costCenterId(), a.head(), a.primary(), a.allocationPercent(),
                                a.displayOrder(), a.attributes(), SourceSystem.textOf(a.source())))
                        .toList()));
    }

    // A user that Keycloak no longer has gives no username. The restored record then has no link.
    private ExportPage changeOrders(List<ChangeOrder> found) {
        Map<UserId, String> usernames = found.isEmpty() ? Map.of() : users.usernamesOf(found.stream()
                .flatMap(o -> Stream.of(o.approverUserId(), o.requesterUserId(), o.announcedByUserId()))
                .filter(Objects::nonNull).distinct().toList());
        return toPage(found, o -> o.id().value(), o -> new RealmExport.Order(o.id(), o.version(),
                o.number(), o.kind(), o.title(), o.note(), o.orderDate(), o.effectiveDate(),
                usernames.get(o.approverUserId()), usernames.get(o.requesterUserId()), o.externalReference(),
                o.orgUnitId(), textOf(o.createdAt()), textOf(o.announcedAt()),
                usernameInRealm(usernames.get(o.announcedByUserId()), o.announcedByUserId())));
    }

    // An admin of another realm, such as master, can act in this realm. Some Keycloak versions still find that
    // admin by ID, but a restore could not find the username here.
    private String usernameInRealm(String username, UserId userId) {
        return username != null && users.findIdByUsername(username).filter(userId::equals).isPresent()
                ? username : null;
    }

    private static String textOf(Object value) {
        return Objects.toString(value, null);
    }
}

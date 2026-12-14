package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnitLink;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersion;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.store.LongRead;
import net.exoego.keycloak.fuhito.store.OrganizationDirectory;

/**
 * Writes a list of the realm on a date as a CSV that the CSV import loads again with no change.
 */
public class CsvExportService {

    // The mark that tells a spreadsheet that the file is UTF-8.
    private static final String BYTE_ORDER_MARK = "﻿";
    private static final int ROWS_AT_A_TIME = 1000;
    /** The lists, as the paths of the CSV export name them. */
    public static final List<String> LISTS = List.of("ref-kinds", "attribute-definitions", "ref-items",
            "hierarchies", "org-units", "org-unit-parents", "people", "periods-of-service", "assignments",
            "reporting-lines", "unit-roles", "qualifications", "external-ids", "change-orders");
    private static final Set<String> UNDATED = Set.of("ref-kinds", "attribute-definitions", "hierarchies", "people",
            "external-ids", "change-orders");

    private final RefItemService refItems;
    private final Supplier<List<RealmKindService.View>> kinds;
    private final OrgUnitService orgUnits;
    private final PersonService people;
    private final EmploymentService periodsOfService;
    private final AssignmentService assignments;
    private final Today today;
    private final HierarchyService hierarchies;
    private final OrganizationDirectory organizations;
    private final ReportingLineService reportingLines;
    private final UnitRoleService unitRoles;
    private final QualificationService qualifications;
    private final ExternalIdService externalIds;
    private final ChangeOrderService changeOrders;
    private final Function<AttributeDefinition.Target, List<AttributeDefinition>> definitions;
    private final LongRead pages;

    /**
     * Creates the service.
     *
     * @param refItems the operations on reference items of the realm
     * @param kinds the kinds of reference items, the fixed ones and the ones of the realm
     * @param orgUnits the operations on org units of the realm
     * @param people the operations on people of the realm
     * @param periodsOfService the operations on periods of service of the realm
     * @param assignments the operations on assignments of the realm
     * @param today what today is for the realm
     * @param hierarchies the operations on the hierarchies of the realm
     * @param organizations the Keycloak organizations of the realm
     * @param reportingLines the operations on the reporting lines of the realm
     * @param unitRoles the operations on the roles over org units of the realm
     * @param qualifications the operations on the qualifications of the realm
     * @param externalIds the operations on the IDs of other systems of the realm
     * @param changeOrders the operations on the change orders of the realm
     * @param definitions the definitions of free attributes of the realm, by the resource that has them
     * @param pages lets go of what the storage keeps for a page once its rows are written
     */
    public CsvExportService(RefItemService refItems, Supplier<List<RealmKindService.View>> kinds,
            OrgUnitService orgUnits,
            PersonService people, EmploymentService periodsOfService, AssignmentService assignments, Today today,
            HierarchyService hierarchies, OrganizationDirectory organizations, ReportingLineService reportingLines,
            UnitRoleService unitRoles, QualificationService qualifications, ExternalIdService externalIds,
            ChangeOrderService changeOrders,
            Function<AttributeDefinition.Target, List<AttributeDefinition>> definitions, LongRead pages) {
        this.changeOrders = changeOrders;
        this.externalIds = externalIds;
        this.unitRoles = unitRoles;
        this.qualifications = qualifications;
        this.reportingLines = reportingLines;
        this.hierarchies = hierarchies;
        this.organizations = organizations;
        this.refItems = refItems;
        this.kinds = kinds;
        this.orgUnits = orgUnits;
        this.people = people;
        this.periodsOfService = periodsOfService;
        this.assignments = assignments;
        this.today = today;
        this.definitions = definitions;
        this.pages = pages;
    }

    /**
     * The rows of a list as CSV. They are written in parts, so that a large list is never in memory as a whole.
     */
    @FunctionalInterface
    public interface Rows {

        /**
         * Reads the rows in pages and writes them.
         *
         * @param csv takes each part of the CSV, in order. The first part is the byte order mark.
         */
        void writeTo(Consumer<String> csv);
    }

    /**
     * Checks a request for a list on a date, and returns its rows.
     *
     * @param list the list, as the path of the CSV import names it, for example {@code org-units}
     * @param asOf the date as {@code YYYY-MM-DD}, or null for today. For the qualifications, null is every date. A
     *        list with no date takes no date.
     * @param header {@code en} or null for the English names of the columns, or {@code ja} for the Japanese ones
     * @return the rows. Nothing is read before they are written.
     * @throws FuhitoException when the list or the header is unknown, the date is bad, or the list has no date and
     *         the request gives one
     */
    public Rows rowsOfList(String list, String asOf, String header) {
        boolean japanese = switch (Objects.requireNonNullElse(header, "en")) {
            case "en" -> false;
            case "ja" -> true;
            default -> throw FuhitoException.invalidValue("invalid.choice", Map.of("field", "header", "value", header));
        };
        String name = String.valueOf(list);
        if (Checks.optionalDate("asOf", asOf) != null && UNDATED.contains(name)) {
            throw FuhitoException.invalidValue("csv.export_no_date", Map.of("field", "asOf", "list", name));
        }
        return switch (name) {
            case "ref-kinds" -> csv -> writeRefKinds(csv, japanese);
            case "attribute-definitions" -> csv -> writeAttributeDefinitions(csv, japanese);
            case "hierarchies" -> csv -> writeHierarchies(csv, japanese);
            case "org-unit-parents" -> csv -> writeOrgUnitParents(csv, asOf, japanese);
            case "ref-items" -> csv -> writeRefItems(csv, asOf, japanese);
            case "org-units" -> csv -> writeOrgUnits(csv, asOf, japanese);
            case "people" -> csv -> writePeople(csv, japanese);
            case "periods-of-service" -> csv -> writePeriodsOfService(csv, asOf, japanese);
            case "assignments" -> csv -> writeAssignments(csv, asOf, japanese);
            case "reporting-lines" -> csv -> writeReportingLines(csv, asOf, japanese);
            case "unit-roles" -> csv -> writeUnitRoles(csv, asOf, japanese);
            case "qualifications" -> csv -> writeQualifications(csv, asOf, japanese);
            case "external-ids" -> csv -> writeExternalIds(csv, japanese);
            case "change-orders" -> csv -> writeChangeOrders(csv, japanese);
            default -> throw FuhitoException.invalidValue("csv.export_list_unknown",
                    Map.of("list", String.valueOf(list), "lists", String.join(", ", LISTS)));
        };
    }

    // Only the kinds that the realm added. A fixed kind is in every realm.
    private void writeRefKinds(Consumer<String> csv, boolean japanese) {
        List<RealmKindService.View> added = kinds.get().stream().filter(kind -> !kind.fixed()).toList();
        SortedSet<String> languages = new TreeSet<>();
        added.forEach(kind -> addOtherLanguages(kind.names(), languages));
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "code", "primaryLanguage", "name")) {
            header.add(headerOf(field, japanese));
        }
        languages.forEach(language -> header.add(headerOf("name", japanese) + ":" + language));
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.REF_KIND,
                added.stream().map(RealmKindService.View::id).toList());
        for (RealmKindService.View kind : added) {
            List<String> cells = new ArrayList<>(withIds(ids, kind.id(), kind.code(), kind.names().primaryLanguage(),
                    kind.names().primaryValue().name()));
            languages.forEach(language -> cells.add(nameCell(otherLanguage(kind.names(), language))));
            writeLine(csv, cells);
        }
    }

    private void writeHierarchies(Consumer<String> csv, boolean japanese) {
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, List.of(headerOf("id", japanese), headerOf("externalId", japanese), headerOf("source", japanese),
                headerOf("code", japanese), headerOf("name", japanese)));
        for (int first = 0;; first += ROWS_AT_A_TIME) {
            List<Hierarchy> page = hierarchies.listHierarchies(Page.ofRequest(first, ROWS_AT_A_TIME));
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.HIERARCHY,
                    page.stream().map(Hierarchy::id).toList());
            page.forEach(hierarchy -> writeLine(csv, withIds(ids, hierarchy.id(), hierarchy.code(), hierarchy.name())));
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
        }
    }

    // The parents of the default hierarchy are in the list of org units.
    private void writeOrgUnitParents(Consumer<String> csv, String asOf, boolean japanese) {
        LocalDate date = asOf == null ? today.ofRealm() : Checks.requiredDate("asOf", asOf);
        List<Hierarchy> all = new ArrayList<>();
        for (int first = 0;; first += ROWS_AT_A_TIME) {
            List<Hierarchy> page = hierarchies.listHierarchies(Page.ofRequest(first, ROWS_AT_A_TIME));
            all.addAll(page);
            if (page.size() < ROWS_AT_A_TIME) {
                break;
            }
        }
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, List.of(headerOf("hierarchy", japanese), headerOf("orgUnitId", japanese),
                headerOf("parentId", japanese)));
        List<Hierarchy> others = all.stream().filter(hierarchy -> !hierarchy.isDefault()).toList();
        Map<String, List<OrgUnitLink>> links = orgUnits.parentLinks(others, date);
        for (Hierarchy hierarchy : others) {
            links.getOrDefault(hierarchy.id(), List.of()).stream()
                    .sorted(Comparator.comparing(OrgUnitLink::childId))
                    .forEach(link -> writeLine(csv, List.of(hierarchy.code(), link.childId(), link.parentId())));
        }
    }

    private void writeAttributeDefinitions(Consumer<String> csv, boolean japanese) {
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "target", "name", "type", "refKind", "multiple",
                "required")) {
            header.add(headerOf(field, japanese));
        }
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        for (AttributeDefinition.Target target : AttributeDefinition.Target.values()) {
            List<AttributeDefinition> defined = definitions.apply(target);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.ATTRIBUTE_DEFINITION,
                    defined.stream().map(AttributeDefinition::id).toList());
            for (AttributeDefinition definition : defined) {
                writeLine(csv, withIds(ids, definition.id(), target.name(), definition.name(), definition.type().name(),
                        textOf(definition.refKind()), Boolean.toString(definition.multiple()),
                        Boolean.toString(definition.required())));
            }
        }
    }

    // A mark is left blank for a kind that cannot have it, as a blank cell means no mark for a new item.
    // The file has the names of the date and no validFrom, so that a changed name loads as names from the
    // effective date of the import.
    private void writeRefItems(Consumer<String> csv, String asOf, boolean japanese) {
        List<RefItem> items = new ArrayList<>();
        for (String kind : kinds.get().stream().map(RealmKindService.View::code).toList()) {
            for (int first = 0;; first += ROWS_AT_A_TIME) {
                List<RefItem> page = refItems.listItems(kind, true, asOf, Page.ofRequest(first, ROWS_AT_A_TIME));
                items.addAll(page);
                if (page.size() < ROWS_AT_A_TIME) {
                    break;
                }
            }
        }
        SortedSet<String> languages = new TreeSet<>();
        items.forEach(item -> addOtherLanguages(item.names(), languages));
        List<String> attributes = definitions.apply(AttributeDefinition.Target.REF_ITEM).stream()
                .map(AttributeDefinition::name)
                .toList();
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "kind", "code", "primaryLanguage", "name")) {
            header.add(headerOf(field, japanese));
        }
        languages.forEach(language -> header.add(headerOf("name", japanese) + ":" + language));
        for (String field : List.of("displayOrder", "active", "legalEntity", "actingHead", "lateral", "rollup")) {
            header.add(headerOf(field, japanese));
        }
        attributes.forEach(attribute -> header.add(CsvImportService.ATTRIBUTE_COLUMN + attribute));
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.REF_ITEM,
                items.stream().map(RefItem::id).toList());
        for (RefItem item : items) {
            List<String> cells = new ArrayList<>(withIds(ids, item.id(), item.kind(), item.code(),
                    item.names().primaryLanguage(), item.names().primaryValue().name()));
            languages.forEach(language -> cells.add(nameCell(otherLanguage(item.names(), language))));
            cells.add(Integer.toString(item.displayOrder()));
            cells.add(Boolean.toString(item.active()));
            boolean unitType = item.isOfKind(RefKind.UNIT_TYPE);
            cells.add(unitType ? Boolean.toString(item.legalEntity()) : "");
            cells.add(item.isOfKind(RefKind.ASSIGNMENT_KIND) ? Boolean.toString(item.actingHead()) : "");
            cells.add(unitType ? Boolean.toString(item.lateral()) : "");
            cells.add(unitType ? Boolean.toString(item.rollup()) : "");
            attributes.forEach(attribute -> cells.add(textOf(Optional.ofNullable(item.attributes())
                    .map(values -> values.get(attribute)).orElse(null))));
            writeLine(csv, cells);
        }
    }

    // The list of people can be large. It is read twice in pages, first for the languages of the names. The link
    // to a Keycloak user is left out: a blank cell keeps it, and the ID of a removed user would not load again.
    private void writePeople(Consumer<String> csv, boolean japanese) {
        SortedSet<String> languages = new TreeSet<>();
        eachPage(page -> page.stream().map(Person::names).filter(Objects::nonNull)
                .forEach(names -> addOtherLanguages(names, languages)));
        List<String> attributes = definitions.apply(AttributeDefinition.Target.PERSON).stream()
                .map(AttributeDefinition::name)
                .toList();
        List<String> nameFields = List.of("name", "phoneticName");
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "primaryLanguage", "name", "phoneticName")) {
            header.add(headerOf(field, japanese));
        }
        languages.forEach(language -> nameFields.forEach(field -> header.add(headerOf(field, japanese) + ":"
                + language)));
        attributes.forEach(attribute -> header.add(CsvImportService.ATTRIBUTE_COLUMN + attribute));
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        eachPage(page -> {
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.PERSON,
                    page.stream().map(Person::id).toList());
            for (Person person : page) {
                Localized<PersonName> names = person.names();
                List<String> cells = new ArrayList<>(List.of(person.id(),
                        textOf(ids.externalIdOf(person.id(), person.source())), textOf(person.source()),
                        names == null ? "" : names.primaryLanguage()));
                cells.addAll(nameCells(names == null ? null : names.primaryValue()));
                languages.forEach(language -> cells.addAll(nameCells(names == null ? null
                        : otherLanguage(names, language))));
                attributes.forEach(attribute -> cells.add(textOf(Optional.ofNullable(person.attributes())
                        .map(values -> values.get(attribute)).orElse(null))));
                writeLine(csv, cells);
            }
        });
    }

    // The periods of service that hold on the date, with the terms of that date. The person and the employer are named
    // by ID, as many have no external ID of the source of the row. An external employer is named by its code.
    private void writePeriodsOfService(Consumer<String> csv, String asOf, boolean japanese) {
        LocalDate date = asOf == null ? today.ofRealm() : Checks.requiredDate("asOf", asOf);
        List<String> attributes = definitions.apply(AttributeDefinition.Target.EMPLOYMENT_TERMS).stream()
                .map(AttributeDefinition::name)
                .toList();
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "personId", "staffNumber", "employerId",
                "externalEmployer", "employmentType", "grade", "status", "leaveReason", "workPercent",
                "contractEndDate", "validFrom", "validTo", "endReason", "continuesPeriodOfServiceId")) {
            header.add(headerOf(field, japanese));
        }
        attributes.forEach(attribute -> header.add(CsvImportService.ATTRIBUTE_COLUMN + attribute));
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<PeriodOfServiceView> page = periodsOfService.listPeriodsOfService(
                    new EmploymentService.PeriodOfServiceQuery(null, null, date.toString()),
                    Page.ofRequest(0, ROWS_AT_A_TIME), after);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.PERIOD_OF_SERVICE,
                    page.stream().map(view -> view.periodOfService().id()).toList());
            for (PeriodOfServiceView view : page) {
                PeriodOfService periodOfService = view.periodOfService();
                Optional<PeriodOfServiceView.TermsView> terms = view.terms().stream()
                        .filter(t -> t.terms().period().containsDate(date))
                        .findFirst();
                List<String> cells = new ArrayList<>(List.of(periodOfService.id(),
                        textOf(ids.externalIdOf(periodOfService.id(), periodOfService.source())), textOf(periodOfService
                        .source()), periodOfService.personId(), textOf(periodOfService.staffNumber()),
                        textOf(periodOfService.employer().legalEntityId()), textOf(view.externalEmployer())));
                cells.add(textOf(terms.map(PeriodOfServiceView.TermsView::employmentType).orElse(null)));
                cells.add(textOf(terms.map(PeriodOfServiceView.TermsView::grade).orElse(null)));
                cells.add(textOf(terms.map(t -> t.terms().status().name()).orElse(null)));
                cells.add(textOf(terms.map(PeriodOfServiceView.TermsView::leaveReason).orElse(null)));
                cells.add(plainNumber(terms.map(t -> t.terms().workPercent()).orElse(null)));
                cells.add(textOf(terms.map(t -> t.terms().contractEndDate()).orElse(null)));
                cells.add(periodOfService.period().from().toString());
                cells.add(textOf(periodOfService.period().to()));
                cells.add(textOf(view.endReason()));
                cells.add(textOf(periodOfService.continuesPeriodOfServiceId()));
                attributes.forEach(attribute -> cells.add(textOf(terms.map(t -> t.terms().attributes())
                        .map(values -> values.get(attribute)).orElse(null))));
                writeLine(csv, cells);
            }
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = Cursor.encodeValues(Cursor.PERIODS_OF_SERVICE, page.getLast().periodOfService().id());
        }
    }

    // The assignments that hold on the date, with the details of that date and the dates of the whole assignment.
    private void writeAssignments(Consumer<String> csv, String asOf, boolean japanese) {
        LocalDate date = asOf == null ? today.ofRealm() : Checks.requiredDate("asOf", asOf);
        List<String> attributes = definitions.apply(AttributeDefinition.Target.ASSIGNMENT).stream()
                .map(AttributeDefinition::name)
                .toList();
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "periodOfServiceId", "orgUnitId", "jobTitle",
                "occupation", "assignmentKind", "workLocation", "costCenter", "head", "primary", "allocationPercent",
                "displayOrder", "validFrom", "validTo")) {
            header.add(headerOf(field, japanese));
        }
        attributes.forEach(attribute -> header.add(CsvImportService.ATTRIBUTE_COLUMN + attribute));
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<AssignmentView> page = assignments.listOn(date, after, ROWS_AT_A_TIME);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.ASSIGNMENT,
                    page.stream().map(AssignmentView::assignmentId).toList());
            for (AssignmentView view : page) {
                AssignmentView.Row current = view.rows().stream()
                        .filter(r -> r.row().period().containsDate(date))
                        .findFirst()
                        .orElseThrow();
                Assignment row = current.row();
                List<String> cells = new ArrayList<>(List.of(view.assignmentId(),
                        textOf(ids.externalIdOf(view.assignmentId(), row.source())), textOf(row.source()), row
                        .periodOfServiceId(), row.orgUnitId(), textOf(current.jobTitle()),
                        textOf(current.occupation()), textOf(current.kind()), textOf(current.places().workLocation()),
                        textOf(current.places().costCenter()), Boolean.toString(row.head()),
                        Boolean.toString(row.primary()), plainNumber(row.allocationPercent()),
                        Integer.toString(row.displayOrder()), view.period().from().toString(),
                        textOf(view.period().to())));
                attributes.forEach(attribute -> cells.add(textOf(Optional.ofNullable(row.attributes())
                        .map(values -> values.get(attribute)).orElse(null))));
                writeLine(csv, cells);
            }
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = page.getLast().assignmentId();
        }
    }

    private void writeReportingLines(Consumer<String> csv, String asOf, boolean japanese) {
        LocalDate date = asOf == null ? today.ofRealm() : Checks.requiredDate("asOf", asOf);
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "assignmentId", "managerPersonId", "kind",
                "validFrom", "validTo")) {
            header.add(headerOf(field, japanese));
        }
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<ReportingLine> page = reportingLines.listOn(date, after, ROWS_AT_A_TIME);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.REPORTING_LINE,
                    page.stream().map(ReportingLine::id).toList());
            page.forEach(l -> writeLine(csv, withIds(ids, l.id(), l.assignmentId(), l.managerPersonId(),
                    l.kind().name(), l.period().from().toString(), textOf(l.period().to()))));
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = page.getLast().id();
        }
    }

    // Every order, newest effective date first. The announcement is a fact of its own, so it is not in the file.
    private void writeChangeOrders(Consumer<String> csv, boolean japanese) {
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "number", "kind", "title", "note", "orderDate",
                "effectiveDate", "approverUserId", "requesterUserId", "externalReference")) {
            header.add(headerOf(field, japanese));
        }
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        for (int first = 0;; first += ROWS_AT_A_TIME) {
            List<ChangeOrder> page = changeOrders.listChangeOrders(null, null, first, ROWS_AT_A_TIME);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.CHANGE_ORDER,
                    page.stream().map(ChangeOrder::id).toList());
            page.forEach(order -> writeLine(csv, withIds(ids, order.id(), textOf(order.number()), textOf(order.kind()),
                    order.title(), textOf(order.note()), textOf(order.orderDate()), order.effectiveDate().toString(),
                    textOf(order.approverUserId()), textOf(order.requesterUserId()),
                    textOf(order.externalReference()))));
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
        }
    }

    // Every ID of every system. The list of a resource has the ID of the system that made it again.
    private void writeExternalIds(Consumer<String> csv, boolean japanese) {
        List<String> header = new ArrayList<>();
        for (String field : List.of("resourceType", "resourceId", "source", "externalId")) {
            header.add(headerOf(field, japanese));
        }
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<ExternalIdService.View> page = externalIds.listPage(after, ROWS_AT_A_TIME);
            page.forEach(view -> writeLine(csv, List.of(view.kind().name(), view.resourceId(), view.source(),
                    view.externalId())));
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = page.getLast().rowId();
        }
    }

    // A qualification has dates of its own, so the file has all of them, unless a date is given.
    private void writeQualifications(Consumer<String> csv, String asOf, boolean japanese) {
        List<String> attributes = definitions.apply(AttributeDefinition.Target.QUALIFICATION).stream()
                .map(AttributeDefinition::name)
                .toList();
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "personId", "kind", "number", "validFrom",
                "validTo")) {
            header.add(headerOf(field, japanese));
        }
        attributes.forEach(attribute -> header.add(CsvImportService.ATTRIBUTE_COLUMN + attribute));
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<QualificationView> page = qualifications.listQualifications(null, asOf,
                    Page.ofRequest(0, ROWS_AT_A_TIME), after);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.QUALIFICATION,
                    page.stream().map(view -> view.qualification().id()).toList());
            for (QualificationView view : page) {
                Qualification q = view.qualification();
                List<String> cells = new ArrayList<>(List.of(q.id(), textOf(ids.externalIdOf(q.id(), q.source())),
                        textOf(q.source()),
                        q.personId(), textOf(view.kind()), textOf(q.number()), q.period().from().toString(),
                        textOf(q.period().to())));
                attributes.forEach(attribute -> cells.add(textOf(Optional.ofNullable(q.attributes())
                        .map(values -> values.get(attribute)).orElse(null))));
                writeLine(csv, cells);
            }
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = Cursor.encodeValues(Cursor.QUALIFICATIONS, page.getLast().qualification().id());
        }
    }

    private void writeUnitRoles(Consumer<String> csv, String asOf, boolean japanese) {
        LocalDate date = asOf == null ? today.ofRealm() : Checks.requiredDate("asOf", asOf);
        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "periodOfServiceId", "orgUnitId", "role",
                "includesDescendants", "validFrom", "validTo")) {
            header.add(headerOf(field, japanese));
        }
        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<UnitRoleService.View> page = unitRoles.listOn(date, after, ROWS_AT_A_TIME);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.UNIT_ROLE,
                    page.stream().map(view -> view.role().id()).toList());
            for (UnitRoleService.View view : page) {
                UnitRole role = view.role();
                writeLine(csv, withIds(ids, role.id(), role.periodOfServiceId(), role.orgUnitId(), textOf(view.code()),
                        Boolean.toString(role.includesDescendants()), role.period().from().toString(),
                        textOf(role.period().to())));
            }
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = page.getLast().role().id();
        }
    }

    private void eachPage(Consumer<List<Person>> each) {
        String after = null;
        while (true) {
            List<Person> page = people.listAfter(after, ROWS_AT_A_TIME);
            each.accept(page);
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = page.getLast().id();
        }
    }

    private void writeOrgUnits(Consumer<String> csv, String asOf, boolean japanese) {
        // The header comes before the first row, so the languages of all units are read first.
        SortedSet<String> languages = new TreeSet<>(orgUnits.otherLanguages(asOf));
        List<String> nameFields = List.of("name", "shortName", "phoneticName");
        List<String> attributes = definitions.apply(AttributeDefinition.Target.ORG_UNIT).stream()
                .map(AttributeDefinition::name)
                .toList();

        List<String> header = new ArrayList<>();
        for (String field : List.of("id", "externalId", "source", "code", "primaryLanguage", "name", "shortName",
                "phoneticName")) {
            header.add(headerOf(field, japanese));
        }
        languages.forEach(language -> nameFields.forEach(field -> header.add(headerOf(field, japanese) + ":"
                + language)));
        for (String field : List.of("unitType", "workLocation", "costCenter", "parentId",
                "displayOrder", "validTo", "successorIds", "organizationAlias", "timeZone", "dayStart")) {
            header.add(headerOf(field, japanese));
        }
        attributes.forEach(attribute -> header.add(CsvImportService.ATTRIBUTE_COLUMN + attribute));

        csv.accept(BYTE_ORDER_MARK);
        writeLine(csv, header);
        String after = null;
        while (true) {
            List<OrgUnitState> page = orgUnits.listOrgUnits(OrgUnitService.OrgUnitQuery.allOn(asOf),
                    Page.ofRequest(0, ROWS_AT_A_TIME), after);
            ExternalIdLists ids = externalIds.readLists(ExternalId.ResourceKind.ORG_UNIT,
                    page.stream().map(unit -> unit.unit().id()).toList());
            for (OrgUnitState unit : page) {
                OrgUnitVersion version = unit.version();
                requireInHeader(unit.unit().id(), version.names(), languages);
                List<String> cells = new ArrayList<>(List.of(unit.unit().id(),
                        textOf(ids.externalIdOf(unit.unit().id(), unit.unit().source())), textOf(unit.unit().source()),
                        textOf(version.code()), version.names().primaryLanguage()));
                cells.addAll(nameCells(version.names().primaryValue()));
                languages.forEach(language -> cells.addAll(nameCells(otherLanguage(version.names(), language))));
                cells.add(textOf(unit.unitType()));
                cells.add(textOf(unit.places().workLocation()));
                cells.add(textOf(unit.places().costCenter()));
                cells.add(textOf(unit.parentId()));
                cells.add(Integer.toString(version.displayOrder()));
                // Only a unit whose details of the date end can end. The others need no more reads.
                Optional<LocalDate> end = version.period().to() == null ? Optional.empty()
                        : orgUnits.endOf(unit.unit().id());
                cells.add(textOf(end.orElse(null)));
                cells.add(end.isEmpty() ? "" : ListCell.writeItems(orgUnits.successionsOf(unit.unit().id()).successors()
                        .stream().map(OrgUnitSuccession::successorId).toList()));
                cells.add(textOf(Optional.ofNullable(unit.unit().keycloakOrganizationId())
                        .flatMap(organizations::aliasOf).orElse(null)));
                cells.add(textOf(unit.unit().timeZone()));
                cells.add(textOf(unit.unit().dayStart()));
                attributes.forEach(attribute -> cells.add(textOf(Optional.ofNullable(version.attributes())
                        .map(values -> values.get(attribute)).orElse(null))));
                writeLine(csv, cells);
            }
            pages.pageDone();
            if (page.size() < ROWS_AT_A_TIME) {
                return;
            }
            after = Cursor.encodeValues(Cursor.ORG_UNITS, page.getLast().unit().id());
        }
    }

    /**
     * Requires that the header has every other language of the names of a unit.
     *
     * @param unitId the ID of the unit
     * @param names the names of the unit on the date of the file
     * @param languages the other languages that the header has
     * @throws FuhitoException when another write gave the unit a name in a new language after the header was written,
     *         as the row would leave that name out
     */
    static void requireInHeader(String unitId, Localized<?> names, Set<String> languages) {
        names.byLanguage().keySet().stream()
                .filter(language -> !language.equals(names.primaryLanguage()) && !languages.contains(language))
                .findFirst()
                .ifPresent(language -> {
                    throw FuhitoException.dataConflict("csv.export_changed",
                            Map.of("id", unitId, "language", language));
                });
    }

    // These kinds keep no system that made them, so a row has the first of their IDs by system. Any ID of the
    // thing loads again, as the file has its own ID too.
    private static List<String> withIds(ExternalIdLists ids, String id, String... cells) {
        List<String> row = new ArrayList<>(List.of(id));
        row.addAll(firstExternalId(ids, id));
        row.addAll(List.of(cells));
        return row;
    }

    private static List<String> firstExternalId(ExternalIdLists ids, String id) {
        return ids.ofResource(id, null).stream()
                .findFirst()
                .map(row -> List.of(row.externalId(), row.source()))
                .orElse(List.of("", ""));
    }

    // The columns with no language have the primary names. The other languages have columns of their own.
    private static void addOtherLanguages(Localized<?> names, Set<String> languages) {
        names.byLanguage().keySet().stream()
                .filter(language -> !language.equals(names.primaryLanguage()))
                .forEach(languages::add);
    }

    // A file leaves the columns of a language empty for a resource whose primary language it is.
    private static <T> T otherLanguage(Localized<T> names, String language) {
        return language.equals(names.primaryLanguage()) ? null : names.byLanguage().get(language);
    }

    private static List<String> nameCells(OrgUnitName names) {
        return names == null ? List.of("", "", "")
                : List.of(names.name(), textOf(names.shortName()), textOf(names.phoneticName()));
    }

    private static List<String> nameCells(PersonName names) {
        return names == null ? List.of("", "") : List.of(names.name(), textOf(names.phoneticName()));
    }

    private static String nameCell(RefItemName name) {
        return name == null ? "" : name.name();
    }

    private static String nameCell(RefKindName name) {
        return name == null ? "" : name.name();
    }

    private static String headerOf(String field, boolean japanese) {
        return japanese ? CsvImportService.HEADERS.getOrDefault(field, field) : field;
    }

    // The database keeps two decimals, so 80.5 reads as 80.50.
    private static String plainNumber(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private static String textOf(Object value) {
        if (value instanceof List<?> list) {
            return ListCell.writeItems(list);
        }
        return Objects.toString(value, "");
    }

    // A cell with a comma, a quote, or a line break is in quotes, with each quote doubled.
    private static void writeLine(Consumer<String> csv, List<String> cells) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                line.append(',');
            }
            String cell = CsvCell.toCellText(cells.get(i));
            if (cell.contains(",") || cell.contains("\"") || cell.contains("\n") || cell.contains("\r")) {
                line.append('"').append(cell.replace("\"", "\"\"")).append('"');
            } else {
                line.append(cell);
            }
        }
        csv.accept(line.append("\r\n").toString());
    }
}

package net.exoego.keycloak.fuhito.rest;

import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.rest.RequestContext.Change;
import net.exoego.keycloak.fuhito.rest.RequestContext.ChangeRecord;
import net.exoego.keycloak.fuhito.service.AssignmentWrite;
import net.exoego.keycloak.fuhito.service.AttributeDefinitionWrite;
import net.exoego.keycloak.fuhito.service.AttributeValueWrite;
import net.exoego.keycloak.fuhito.service.ChangeOrderWrite;
import net.exoego.keycloak.fuhito.service.EmptyValues;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.ExternalIdService;
import net.exoego.keycloak.fuhito.service.ExternalIdsWrite;
import net.exoego.keycloak.fuhito.service.HierarchyWrite;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.service.OrgUnitWrite;
import net.exoego.keycloak.fuhito.service.OrganizationLinkWrite;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceWrite;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.PersonWrite;
import net.exoego.keycloak.fuhito.service.QualificationWrite;
import net.exoego.keycloak.fuhito.service.RefItemWrite;
import net.exoego.keycloak.fuhito.service.RefKindWrite;
import net.exoego.keycloak.fuhito.service.RemovalWrite;
import net.exoego.keycloak.fuhito.service.ReportingLineWrite;
import net.exoego.keycloak.fuhito.service.SuccessionWrite;
import net.exoego.keycloak.fuhito.service.TimeSettingsWrite;
import net.exoego.keycloak.fuhito.service.UnitRoleWrite;

/**
 * Records the writes of a bulk operation in the event log and the change log, finds the person of a write, and
 * checks the source and the fields that only a response fills of a write of a stored resource.
 */
final class Writes {

    private Writes() {
    }

    // A write may name a person by the ID of a Keycloak user. The person is created when the user has none. A read
    // has both IDs, so a write can give both. A person that does not exist fails later, in the write that names it.
    static PersonId personId(RequestContext context, PersonService people, String field, PersonId personId,
            String userField, String userText) {
        UserId userId = KeycloakId.ofText(userText, UserId::new);
        if (personId != null) {
            if (userId != null) {
                people.findPerson(personId)
                        .ifPresent(person -> Checks.bothAgree(field, person.userId(), userField, userId));
            }
            return personId;
        }
        if (userId == null) {
            throw FuhitoException.invalidValue("invalid.required", Map.of("field", field));
        }
        PersonService.Resolved resolved = people.forUser(userId);
        if (resolved.created() != null) {
            // A person made for a user has no IDs of other systems yet.
            context.recordChanges(List.of(toChangeRecord(kind -> ExternalIdLists.NONE,
                    new PersonWrite(resolved.created()), context.nameLanguage())));
        }
        return resolved.person().id();
    }

    // A create has no row of its own. So it locks the row that its rule is about, and a second create of the same
    // parent reads what the first one stored.
    static void lockParent(RequestContext context, String collection, String id) {
        if (id != null) {
            context.lockRows(Map.of(collection, List.of(id)));
        }
    }

    // With externalId, source names the system of that ID. Without it, source is the system that made the resource.
    static void requireSource(SourceSystem stored, String source, String externalId) {
        if (externalId == null) {
            Checks.fixedValue("source", SourceSystem.textOf(stored), source);
        }
    }

    // A resource of a kind that keeps no source takes source only as the system of externalId.
    static void requireNoSource(String source, String externalId) {
        requireSource(null, source, externalId);
    }

    /**
     * Requires that a body gives the fields that only a response fills with the values of a read of the stored
     * resource, or leaves them out. A read is the body of a write. The read is made only when the body gives one of
     * the fields.
     *
     * @param <R> the type of the body and of the read
     * @param body the body
     * @param read reads the stored resource, or gives null when the write fails on its own, as on a date that no
     *         period holds
     * @param fields the names of the fields that only a response fills
     * @throws FuhitoException when the body gives another value of one of the fields
     */
    static <R extends Record> void requireRead(R body, Supplier<R> read, List<String> fields) {
        R stored = null;
        for (String field : fields) {
            RecordComponent component = Arrays.stream(body.getClass().getRecordComponents())
                    .filter(each -> each.getName().equals(field))
                    .findFirst()
                    .orElseThrow();
            Object given = EmptyValues.valueOf(component, body);
            if (given == null) {
                continue;
            }
            if (stored == null) {
                stored = read.get();
                if (stored == null) {
                    return;
                }
            }
            Object value = EmptyValues.valueOf(component, stored);
            // A read leaves out a flag that is false.
            Checks.fixedValue(field, value == null && given instanceof Boolean ? false : value, given);
        }
    }

    /**
     * Finds the period of a read that holds on a date, such as the details of an assignment of one period.
     *
     * @param <P> the type of a period
     * @param periods the periods of the read
     * @param from gives the first date of a period
     * @param to gives the first date after a period, or null for no end
     * @param date the date
     * @return the period, or null when none holds on the date
     */
    static <P> P periodOn(List<P> periods, Function<P, LocalDate> from, Function<P, LocalDate> to, LocalDate date) {
        return periods.stream()
                .filter(period -> new ValidPeriod(from.apply(period), to.apply(period)).containsDate(date))
                .findFirst()
                .orElse(null);
    }

    static void recordOne(RequestContext context, ExternalIdService externalIds, Write write) {
        recordAll(context, externalIds, List.of(write));
    }

    // The change log counts up its sequence once for all of them.
    static void recordAll(RequestContext context, ExternalIdService externalIds, List<Write> writes) {
        if (writes.isEmpty()) {
            return;
        }
        context.recordChanges(toChangeRecords(context, externalIds, writes));
    }

    // A write of a resource comes first, and the writes of the other records that it changed come after it.
    static void recordAll(RequestContext context, ExternalIdService externalIds, List<ChangeRecord> changes,
            List<Write> others) {
        List<ChangeRecord> all = new ArrayList<>(changes);
        all.addAll(toChangeRecords(context, externalIds, others));
        context.recordChanges(all);
    }

    // The IDs of the records of all writes are read with one query for each kind of record.
    static List<ChangeRecord> toChangeRecords(RequestContext context, ExternalIdService externalIds,
            List<Write> writes) {
        if (writes.isEmpty()) {
            return List.of();
        }
        Map<ExternalIdRow.ResourceKind, ExternalIdLists> ids = new EnumMap<>(ExternalIdRow.ResourceKind.class);
        for (ExternalIdRow.ResourceKind kind : ExternalIdRow.ResourceKind.values()) {
            ids.put(kind, externalIds.readLists(kind, writes.stream()
                    .map(write -> recordOf(write, kind))
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList()));
        }
        String language = context.nameLanguage();
        return writes.stream().map(write -> toChangeRecord(ids::get, write, language)).toList();
    }

    private static ExtensionId recordOf(Write write, ExternalIdRow.ResourceKind kind) {
        return switch (write) {
            case PersonWrite person when kind == ExternalIdRow.ResourceKind.PERSON -> person.state().person().id();
            case OrgUnitWrite unit when kind == ExternalIdRow.ResourceKind.ORG_UNIT -> unit.state().unit().id();
            case PeriodOfServiceWrite periodOfService when kind == ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE ->
                    periodOfService.state().periodOfService().id();
            case AssignmentWrite assignment when kind == ExternalIdRow.ResourceKind.ASSIGNMENT ->
                    assignment.state().assignmentId();
            case QualificationWrite qualification when kind == ExternalIdRow.ResourceKind.QUALIFICATION ->
                    qualification.state().qualification().id();
            case ReportingLineWrite line when kind == ExternalIdRow.ResourceKind.REPORTING_LINE ->
                    line.state().id();
            case UnitRoleWrite role when kind == ExternalIdRow.ResourceKind.UNIT_ROLE -> role.state().role().id();
            case ChangeOrderWrite order when kind == ExternalIdRow.ResourceKind.CHANGE_ORDER -> order.state().id();
            case RefItemWrite item when kind == ExternalIdRow.ResourceKind.REF_ITEM -> item.state().id();
            case RefKindWrite refKind when kind == ExternalIdRow.ResourceKind.REF_KIND -> refKind.state().id();
            case HierarchyWrite hierarchy when kind == ExternalIdRow.ResourceKind.HIERARCHY ->
                    hierarchy.state().id();
            case AttributeDefinitionWrite definition when kind == ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION ->
                    definition.state().id();
            default -> null;
        };
    }

    private static ChangeRecord toChangeRecord(Function<ExternalIdRow.ResourceKind, ExternalIdLists> ids, Write write,
            String language) {
        Object representation = switch (write) {
            case RefItemWrite item -> RefItemRepresentation.ofItem(item.state(),
                    ids.apply(ExternalIdRow.ResourceKind.REF_ITEM), language);
            case RefKindWrite kind -> RefKindRepresentation.ofView(kind.state(),
                    ids.apply(ExternalIdRow.ResourceKind.REF_KIND), language);
            case AttributeDefinitionWrite definition -> AttributeDefinitionRepresentation.ofDefinition(
                    definition.state(), ids.apply(ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION));
            // A fill or a clear changes a value in many rows at once, and reads none of them back.
            case AttributeValueWrite value -> null;
            case HierarchyWrite hierarchy -> HierarchyRepresentation.ofHierarchy(hierarchy.state(),
                    ids.apply(ExternalIdRow.ResourceKind.HIERARCHY));
            case PersonWrite person -> PersonRepresentation.ofView(person.state(),
                    ids.apply(ExternalIdRow.ResourceKind.PERSON), language);
            case OrgUnitWrite unit -> OrgUnitRepresentation.ofState(unit.state(),
                    ids.apply(ExternalIdRow.ResourceKind.ORG_UNIT), language);
            case SuccessionWrite succession -> OrgUnitSuccessionsRepresentation.ofSuccessions(succession.state());
            case TimeSettingsWrite time -> new TimeSettingsRepresentation(time.orgUnitId(),
                    time.version(), time.timeZone(), time.dayStart());
            case OrganizationLinkWrite link -> new OrganizationLinkRepresentation(link.orgUnitId(),
                    link.version(), KeycloakId.textOf(link.organizationId()));
            case PeriodOfServiceWrite periodOfService -> PeriodOfServiceRepresentation.ofView(
                    periodOfService.state(), ids.apply(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE));
            case AssignmentWrite assignment -> AssignmentRepresentation.ofView(assignment.state(),
                    ids.apply(ExternalIdRow.ResourceKind.ASSIGNMENT));
            case ReportingLineWrite line -> ReportingLineRepresentation.ofLine(line.state(),
                    ids.apply(ExternalIdRow.ResourceKind.REPORTING_LINE));
            case UnitRoleWrite role -> UnitRoleRepresentation.ofView(role.state(),
                    ids.apply(ExternalIdRow.ResourceKind.UNIT_ROLE));
            case QualificationWrite qualification -> QualificationRepresentation.ofView(qualification.state(),
                    ids.apply(ExternalIdRow.ResourceKind.QUALIFICATION));
            // The IDs as GET /external-ids lists them for the resource.
            case ExternalIdsWrite externalIds -> externalIds.state().stream().map(ExternalIdRepresentation::ofView)
                    .toList();
            case ChangeOrderWrite order -> ChangeOrderRepresentation.ofOrder(order.state(),
                    ids.apply(ExternalIdRow.ResourceKind.CHANGE_ORDER));
            case RemovalWrite removed -> null;
        };
        Change change = write.isRemoval() ? Change.DELETE : write.isCreation() ? Change.CREATE : Change.UPDATE;
        return new ChangeRecord(change, write.resourceType(), write.resourceId(), write.resourcePath(), representation,
                write.propagatedChanges());
    }
}

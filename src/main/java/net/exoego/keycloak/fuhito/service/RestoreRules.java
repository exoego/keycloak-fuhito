package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;

/**
 * Checks that the rows of an export keep the rules between rows, and between the fields of one row, that the writes
 * keep. For example, an assignment lies inside its period of service, and an announced change order has the time of its
 * announcement. A restore checks them before it writes, so that a row that breaks one fails with an error that names
 * it. Each rule is the one that the writes use, so the two cannot differ. The export is the whole data of the realm,
 * because a restore writes into a realm with no data.
 */
final class RestoreRules {

    private final RestoreUnits units;
    private final Map<PeriodOfServiceId, RealmExport.PeriodOfServiceRow> periodsOfService = new HashMap<>();
    private final Map<PersonId, List<RealmExport.PeriodOfServiceRow>> ofPerson = new HashMap<>();
    private final Map<AssignmentId, List<RealmExport.Period>> rows = new HashMap<>();

    private record StaffNumber(OrgUnitId employerId, RefItemId externalEmployerId, String number) {
    }

    private RestoreRules(RealmExport document, RestoreUnits units) {
        this.units = units;
        for (RealmExport.PeriodOfServiceRow e : orEmpty(document.periodsOfService())) {
            periodsOfService.put(e.id(), e);
            ofPerson.computeIfAbsent(e.personId(), any -> new ArrayList<>()).add(e);
        }
        for (RealmExport.AssignmentRows assignment : orEmpty(document.assignments())) {
            List<RealmExport.Period> sorted = new ArrayList<>(orEmpty(assignment.periods()));
            sorted.sort(Comparator.comparing(RealmExport.Period::validFrom));
            rows.put(assignment.assignmentId(), sorted);
        }
    }

    /**
     * Requires that the rows of an export keep the rules between rows of the writes.
     *
     * @param document the export, whose values are checked, whose references name rows of the export and items of
     *        the right kind, whose IDs and keys are unique, and whose rows that must not share a date do not
     * @throws FuhitoException when a row breaks a rule. The error is {@code restore.bad_value} and names the list, the
     *         ID of the row, the field, and the error of the write for the rule in {@code rule} when the write has one.
     */
    static void checkDocument(RealmExport document) {
        orEmpty(document.refItems()).forEach(RestoreRules::requireNames);
        orEmpty(document.people()).forEach(RestoreRules::requireNamesWithNoGap);
        RestoreUnits units = new RestoreUnits(document);
        units.checkUnits();
        RestoreRules rules = new RestoreRules(document, units);
        requireEmployments(document);
        orEmpty(document.periodsOfService()).forEach(rules::requirePeriodOfService);
        orEmpty(document.assignments()).forEach(rules::requireRows);
        orEmpty(document.assignments()).forEach(rules::requireAssignment);
        orEmpty(document.reportingLines()).forEach(rules::requireLine);
        requireOneSolid(document);
        orEmpty(document.unitRoles()).forEach(rules::requireRole);
        orEmpty(document.changeOrders()).forEach(RestoreRules::requireAnnouncement);
    }

    // Only the announcement sets the user who announced an order, and it sets the time too. An export gives no
    // username for a user of another realm, so a time may come alone.
    private static void requireAnnouncement(RealmExport.Order order) {
        if (order.announcedBy() != null && order.announcedAt() == null) {
            throw brokenRule("change-orders", order.id(), "announcedAt", null);
        }
    }

    // An item has names on every date from its first names on. Names with no start hold from the start.
    private static void requireNames(RealmExport.Item item) {
        List<RealmExport.ItemNames> sorted = new ArrayList<>(orEmpty(item.versions()));
        if (sorted.isEmpty()) {
            throw brokenRule("ref-items", item.id(), "versions", null);
        }
        sorted.sort(Comparator.comparing(n -> Objects.requireNonNullElse(n.validFrom(), LocalDate.MIN)));
        requireNoGaps("ref-item-names", sorted, RealmExport.ItemNames::id,
                n -> new ValidPeriod(Objects.requireNonNullElse(n.validFrom(), LocalDate.MIN), n.validTo()));
        if (sorted.getLast().validTo() != null) {
            throw brokenRule("ref-item-names", sorted.getLast().id(), "validTo", null);
        }
    }

    // A person may have no names. Names with no start hold from the start.
    private static void requireNamesWithNoGap(RealmExport.PersonRow person) {
        List<RealmExport.PersonRowNames> sorted = new ArrayList<>(orEmpty(person.versions()));
        if (sorted.isEmpty()) {
            return;
        }
        sorted.sort(Comparator.comparing(n -> Objects.requireNonNullElse(n.validFrom(), LocalDate.MIN)));
        requireNoGaps("person-names", sorted, RealmExport.PersonRowNames::id,
                n -> new ValidPeriod(Objects.requireNonNullElse(n.validFrom(), LocalDate.MIN), n.validTo()));
        if (sorted.getLast().validTo() != null) {
            throw brokenRule("person-names", sorted.getLast().id(), "validTo", null);
        }
    }

    // The rows of one employment have its person, its employer, and its staff number, and one employment has a
    // number at an employer. The row is the later one in the export.
    private static void requireEmployments(RealmExport document) {
        Map<EmploymentId, RealmExport.PeriodOfServiceRow> employments = new HashMap<>();
        Map<StaffNumber, EmploymentId> holders = new HashMap<>();
        for (RealmExport.PeriodOfServiceRow e : orEmpty(document.periodsOfService())) {
            RealmExport.PeriodOfServiceRow first = employments.putIfAbsent(e.employmentId(), e);
            if (first != null && !(first.personId().equals(e.personId())
                    && Objects.equals(first.employerId(), e.employerId())
                    && Objects.equals(first.externalEmployerId(), e.externalEmployerId())
                    && Objects.equals(first.staffNumber(), e.staffNumber()))) {
                throw brokenRule("periods-of-service", e.id(), "employmentId", "period_of_service.employment_other");
            }
            if (e.staffNumber() != null) {
                EmploymentId holder = holders.putIfAbsent(new StaffNumber(e.employerId(), e.externalEmployerId(),
                        e.staffNumber()), e.employmentId());
                if (holder != null && !holder.equals(e.employmentId())) {
                    throw brokenRule("periods-of-service", e.id(), "staffNumber", "employment.staff_number_taken");
                }
            }
        }
    }

    private void requirePeriodOfService(RealmExport.PeriodOfServiceRow e) {
        ValidPeriod period = new ValidPeriod(e.validFrom(), e.validTo());
        checkRule("periods-of-service", e.id(), "endReasonId",
                () -> EmploymentRules.requireEnd(e.validTo(), e.endReasonId()));
        if (e.employerId() != null) {
            Optional<RealmExport.Version> version = units.versionOn(e.employerId(), period.from());
            // The error names the row, so the name of the unit is not needed.
            checkRule("periods-of-service", e.id(), version.isPresent() ? "employerId" : "validFrom",
                    () -> LegalEntityEmployers.requireLegalEntity(e.employerId(), period.from(),
                            version.isPresent(), version.map(v -> units.legalEntity(v.unitTypeId())).orElse(false),
                            e.employerId()::value));
            checkRule("periods-of-service", e.id(), "validTo", () -> LegalEntityEmployers.requireEndsBy(
                    e.employerId(), units.lifeOf(e.employerId()).to(), period));
        }
        if (e.continuesPeriodOfServiceId() != null) {
            RealmExport.PeriodOfServiceRow previous = periodsOfService.get(e.continuesPeriodOfServiceId());
            checkRule("periods-of-service", e.id(), "continuesPeriodOfServiceId",
                    () -> EmploymentRules.requireSamePerson(previous.id(), previous.personId(), e.personId()));
            EmploymentRules.stillHolds(previous.id(), new ValidPeriod(previous.validFrom(),
                    previous.validTo()), period.from()).ifPresent(error -> {
                        throw brokenRule("periods-of-service", previous.id(), "validTo", error.errorCode())
                                .causedBy(error);
                    });
        }
        // A person has at most one period of service at one employer on a date. A period of service that continues
        // another one has the rule above instead.
        for (RealmExport.PeriodOfServiceRow other : ofPerson.get(e.personId())) {
            if (!other.id().equals(e.id()) && !other.id().equals(e.continuesPeriodOfServiceId())
                    && !e.id().equals(other.continuesPeriodOfServiceId())
                    && Objects.equals(other.employerId(), e.employerId())
                    && Objects.equals(other.externalEmployerId(), e.externalEmployerId())
                    && new ValidPeriod(other.validFrom(), other.validTo()).overlapsPeriod(period)) {
                throw brokenRule("periods-of-service", e.id(), "validFrom", "period_of_service.overlap");
            }
        }
        List<RealmExport.Terms> terms = new ArrayList<>(orEmpty(e.terms()));
        if (terms.isEmpty()) {
            throw brokenRule("periods-of-service", e.id(), "terms", null);
        }
        terms.sort(Comparator.comparing(RealmExport.Terms::validFrom));
        // The terms cover the period of service with no gaps.
        if (!period.from().equals(terms.getFirst().validFrom())) {
            throw brokenRule("period-of-service-terms", terms.getFirst().id(), "validFrom", null);
        }
        requireNoGaps("period-of-service-terms", terms, RealmExport.Terms::id,
                t -> new ValidPeriod(t.validFrom(), t.validTo()));
        if (!Objects.equals(period.to(), terms.getLast().validTo())) {
            throw brokenRule("period-of-service-terms", terms.getLast().id(), "validTo", null);
        }
        for (RealmExport.Terms t : terms) {
            checkRule("period-of-service-terms", t.id(), "leaveReasonId",
                    () -> EmploymentRules.requireLeave(EmploymentStatus.valueOf(t.status()), t.leaveReasonId()));
            checkRule("period-of-service-terms", t.id(), "contractEndDate", () -> EmploymentRules.requireContractEnd(
                    t.contractEndDate(), t.validFrom()));
        }
    }

    private void requireRows(RealmExport.AssignmentRows assignment) {
        List<RealmExport.Period> sorted = rows.get(assignment.assignmentId());
        if (sorted.isEmpty()) {
            throw brokenRule("assignments", assignment.assignmentId(), "periods", null);
        }
        requireNoGaps("assignments", sorted, RealmExport.Period::rowId,
                r -> new ValidPeriod(r.validFrom(), r.validTo()));
        // A write never changes the period of service or the org unit of an assignment.
        RealmExport.Period first = sorted.getFirst();
        for (RealmExport.Period row : sorted) {
            if (!row.periodOfServiceId().equals(first.periodOfServiceId())) {
                throw brokenRule("assignments", row.rowId(), "periodOfServiceId", null);
            }
            if (!row.orgUnitId().equals(first.orgUnitId())) {
                throw brokenRule("assignments", row.rowId(), "orgUnitId", null);
            }
        }
    }

    private void requireAssignment(RealmExport.AssignmentRows assignment) {
        for (RealmExport.Period row : rows.get(assignment.assignmentId())) {
            ValidPeriod period = new ValidPeriod(row.validFrom(), row.validTo());
            RealmExport.PeriodOfServiceRow e = periodsOfService.get(row.periodOfServiceId());
            ValidPeriod periodOfService = new ValidPeriod(e.validFrom(), e.validTo());
            checkRule("assignments", row.rowId(), dateOutside(period, periodOfService),
                    () -> AssignmentRules.requireInsidePeriodOfService(e.id(), periodOfService, period));
            ValidPeriod life = units.lifeOf(row.orgUnitId());
            checkRule("assignments", row.rowId(), dateOutside(period, life),
                    () -> AssignmentRules.requireOrgUnitCovers(row.orgUnitId(), period, Optional.of(life)));
        }
    }

    private void requireLine(RealmExport.Line line) {
        ValidPeriod period = new ValidPeriod(line.validFrom(), line.validTo());
        List<RealmExport.Period> sorted = rows.get(line.assignmentId());
        ValidPeriod life = new ValidPeriod(sorted.getFirst().validFrom(), sorted.getLast().validTo());
        checkRule("reporting-lines", line.id(), dateOutside(period, life),
                () -> ReportingLineService.requireInsideAssignment(line.assignmentId(), life, period));
        PersonId personId = periodsOfService.get(sorted.getFirst().periodOfServiceId()).personId();
        checkRule("reporting-lines", line.id(), "managerPersonId",
                () -> ReportingLineRules.requireNotSelf(line.managerPersonId(), personId));
    }

    // Of two solid lines that share a date, the one that starts later breaks the rule.
    private static void requireOneSolid(RealmExport document) {
        List<RealmExport.Line> sorted = new ArrayList<>(orEmpty(document.reportingLines()));
        sorted.sort(Comparator.comparing(RealmExport.Line::validFrom));
        Map<AssignmentId, List<ReportingLine>> earlier = new HashMap<>();
        for (RealmExport.Line line : sorted) {
            ReportingLine.LineKind kind = ReportingLine.LineKind.valueOf(line.kind());
            ValidPeriod period = new ValidPeriod(line.validFrom(), line.validTo());
            List<ReportingLine> others = earlier.computeIfAbsent(line.assignmentId(), id -> new ArrayList<>());
            if (kind == ReportingLine.LineKind.SOLID) {
                checkRule("reporting-lines", line.id(), "kind",
                        () -> ReportingLineRules.requireNoOtherSolid(line.assignmentId(), period, others));
            }
            others.add(new ReportingLine(line.id(), line.assignmentId(), line.managerPersonId(), null,
                    kind, period, 1));
        }
    }

    private void requireRole(RealmExport.Role role) {
        ValidPeriod period = new ValidPeriod(role.validFrom(), role.validTo());
        RealmExport.PeriodOfServiceRow e = periodsOfService.get(role.periodOfServiceId());
        ValidPeriod periodOfService = new ValidPeriod(e.validFrom(), e.validTo());
        checkRule("unit-roles", role.id(), dateOutside(period, periodOfService),
                () -> UnitRoleService.requireInsidePeriodOfService(e.id(), periodOfService, period));
        ValidPeriod life = units.lifeOf(role.orgUnitId());
        checkRule("unit-roles", role.id(), dateOutside(period, life),
                () -> UnitRoleService.requireInsideOrgUnit(role.orgUnitId(), life, period));
    }

    /**
     * Runs the rule of a write on a row, and gives its error the row.
     *
     * @param list the list of the row
     * @param id the ID of the row
     * @param field the field that breaks the rule when it fails
     * @param rule the rule
     * @throws FuhitoException when the rule fails, as {@link #brokenRule}
     */
    static void checkRule(String list, ExtensionId id, String field, Runnable rule) {
        try {
            rule.run();
        } catch (FuhitoException e) {
            throw brokenRule(list, id, field, e.errorCode()).causedBy(e);
        }
    }

    /**
     * Returns the error of a row that breaks a rule.
     *
     * @param list the list of the row
     * @param id the ID of the row
     * @param field the field that breaks the rule
     * @param rule the error of the write for the rule, or null when the write has none
     * @return the error
     */
    static FuhitoException brokenRule(String list, ExtensionId id, String field, String rule) {
        Map<String, Object> params = new HashMap<>(Map.of("list", list, "id", id, "field", field));
        if (rule != null) {
            params.put("rule", rule);
        }
        return FuhitoException.invalidValue("restore.bad_value", params);
    }

    /**
     * Requires that each row of a sorted list starts where the row before it ends.
     *
     * @param <T> the type of the rows
     * @param list the list of the rows
     * @param sorted the rows, which do not overlap, by their starts
     * @param id gives the ID of a row
     * @param period gives the period of a row
     * @throws FuhitoException when a row starts after the end of the row before it
     */
    static <T> void requireNoGaps(String list, List<T> sorted, Function<T, ? extends ExtensionId> id,
            Function<T, ValidPeriod> period) {
        for (int i = 1; i < sorted.size(); i++) {
            if (!period.apply(sorted.get(i - 1)).to().equals(period.apply(sorted.get(i)).from())) {
                throw brokenRule(list, id.apply(sorted.get(i)), "validFrom", null);
            }
        }
    }

    /**
     * Names the date of a row that lies outside another period: its start when it starts before the period, or else
     * its end.
     *
     * @param row the period of the row
     * @param around the period that the row must lie inside
     * @return {@code validFrom} or {@code validTo}
     */
    static String dateOutside(ValidPeriod row, ValidPeriod around) {
        return row.from().isBefore(around.from()) ? "validFrom" : "validTo";
    }

    static <T> List<T> orEmpty(List<T> rows) {
        return rows == null ? List.of() : rows;
    }
}

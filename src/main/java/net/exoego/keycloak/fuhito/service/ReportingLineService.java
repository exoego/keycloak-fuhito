package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.ReportingLine.LineKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.OrgUnitStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Operations on the reporting lines of one realm, and the reads that answer who manages whom.
 */
public class ReportingLineService {

    /**
     * The stores that the service reads besides its own.
     *
     * @param assignments the storage of assignments of the realm
     * @param periodsOfService the storage of periods of service of the realm
     * @param orgUnits the storage of org units of the realm
     * @param refItems the storage of reference items of the realm
     * @param users the users of the realm
     */
    public record Sources(AssignmentStore assignments, PeriodOfServiceStore periodsOfService, OrgUnitStore orgUnits,
            RefItemStore refItems, UserDirectory users, PersonStore people) {
    }

    private final ReportingLineStore store;
    private final Sources sources;
    private final OrgUnitAccess access;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param store the storage of reporting lines of the realm
     * @param sources the other stores of the realm
     * @param clock the clock that decides what "today" is
     * @param access tells whether the caller may write for an org unit
     */
    public ReportingLineService(ReportingLineStore store, Sources sources, Clock clock,
            OrgUnitAccess access) {
        this.store = store;
        this.sources = sources;
        this.access = access;
        this.clock = clock;
    }

    /**
     * Adds a reporting line from an assignment to a manager.
     * With no end date, the line lasts as long as the assignment.
     *
     * @param assignmentId the ID of the assignment of the person who reports
     * @param managerPersonId the ID of the person who is the manager
     * @param kind the kind
     * @param validFrom the first date of the line
     * @param validTo the first date after the line, or null
     * @return the new line
     * @throws FuhitoException when a value is bad, the line is not inside the assignment, the manager is the
     *         person, or the assignment has a solid line on the same dates already
     */
    public ReportingLine addReportingLine(AssignmentId assignmentId, PersonId managerPersonId, LineKind kind,
            LocalDate validFrom, LocalDate validTo) {
        Checks.requiredValue("assignmentId", assignmentId);
        Checks.requiredValue("managerPersonId", managerPersonId);
        Checks.requiredValue("kind", kind);
        LocalDate from = Checks.requiredValue("validFrom", validFrom);
        LocalDate to = validTo;
        List<Assignment> rows = sources.assignments().rowsOf(assignmentId);
        if (rows.isEmpty()) {
            throw FuhitoException.invalidValue("reporting_line.assignment_unknown",
                    Map.of("assignmentId", assignmentId));
        }
        ValidPeriod life = lifeOf(assignmentId);
        ValidPeriod period = Checks.validPeriod(from, to == null ? life.to() : to);
        requireInsideAssignment(assignmentId, life, period);
        access.requireResource(rows.getFirst().periodOfServiceId());
        Person manager = sources.people().findById(managerPersonId).orElseThrow(() -> FuhitoException.invalidValue(
                "reporting_line.manager_unknown", Map.of("managerPersonId", managerPersonId)));
        ReportingLineRules.requireNotSelf(managerPersonId,
                periodOfServiceOf(rows.getFirst()).map(PeriodOfService::personId).orElse(null));
        if (kind == LineKind.SOLID) {
            ReportingLineRules.requireNoOtherSolid(assignmentId, period, store.findByAssignment(assignmentId));
        }
        ReportingLine line = new ReportingLine(ExtensionId.randomId(ReportingLineId::new), assignmentId,
                managerPersonId, manager.userId(), kind, period, 1);
        store.insertNew(line);
        return line;
    }

    /**
     * Requires that a reporting line lies inside its assignment.
     *
     * @param assignmentId the ID of the assignment
     * @param life the life of the assignment, from its first row to the end of its last
     * @param period the period of the line
     * @throws FuhitoException when the line is not inside the assignment
     */
    static void requireInsideAssignment(AssignmentId assignmentId, ValidPeriod life, ValidPeriod period) {
        if (!life.enclosesPeriod(period)) {
            throw FuhitoException.dataConflict("reporting_line.outside_assignment",
                    Map.of("assignmentId", assignmentId, "validFrom", period.from().toString()));
        }
    }

    /**
     * Returns a reporting line.
     *
     * @param id the ID
     * @return the line
     * @throws FuhitoException when the realm has no such line
     */
    public ReportingLine getReportingLine(ReportingLineId id) {
        return store.findById(id)
                .orElseThrow(() -> FuhitoException.notFound("reporting_line.not_found", Map.of("id", id)));
    }

    /**
     * Finds a reporting line.
     *
     * @param id the ID
     * @return the line, or empty when the realm has no such line
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the store, whose writes skip the checks here
    public Optional<ReportingLine> findReportingLine(ReportingLineId id) {
        return store.findById(id);
    }

    /**
     * Lists a page of the lines that hold on a date, ordered by ID.
     *
     * @param date the date
     * @param afterId the ID after which the page starts, or null for the start
     * @param max the largest number of lines
     * @return the lines
     */
    // sloplint-allow(slop/passthrough-wrapper): the callers would get the store, whose writes skip the checks here
    public List<ReportingLine> listOn(LocalDate date, String afterId, int max) {
        return store.listOn(date, afterId, max);
    }

    /**
     * Sets the end of a reporting line. The end can move earlier or later.
     *
     * @param id the ID
     * @param validTo the first date on which the line no longer holds
     * @return the changed line
     * @throws FuhitoException when the date is not after the start of the line, or a later end takes the line out of
     *         its assignment or onto a date of another solid line of the assignment
     */
    public ReportingLine endReportingLine(ReportingLineId id, LocalDate validTo) {
        LocalDate to = Checks.requiredValue("validTo", validTo);
        ReportingLine line = getReportingLine(id);
        return setEnd(line, Checks.validPeriod(line.period().from(), to).to());
    }

    /**
     * Removes the end of a reporting line. The line then lasts as long as its assignment.
     *
     * @param id the ID
     * @return the changed line
     * @throws FuhitoException when the line does not exist, or the longer line shares a date with another solid line
     *         of the assignment
     */
    public ReportingLine removeEnd(ReportingLineId id) {
        ReportingLine line = getReportingLine(id);
        return setEnd(line, lifeOf(line.assignmentId()).to());
    }

    private ReportingLine setEnd(ReportingLine line, LocalDate to) {
        ValidPeriod period = line.period().endingAt(to);
        access.requireResource(line.id());
        boolean longer = line.period().to() != null && (to == null || to.isAfter(line.period().to()));
        if (longer) {
            requireInsideAssignment(line.assignmentId(), lifeOf(line.assignmentId()), period);
            if (line.kind() == LineKind.SOLID) {
                ReportingLineRules.requireNoOtherSolid(line.assignmentId(), period,
                        store.findByAssignment(line.assignmentId()).stream()
                                .filter(other -> !other.id().equals(line.id()))
                                .toList());
            }
        }
        store.updateExisting(line.withPeriod(period));
        return getReportingLine(line.id());
    }

    private ValidPeriod lifeOf(AssignmentId assignmentId) {
        List<Assignment> rows = sources.assignments().rowsOf(assignmentId);
        return new ValidPeriod(rows.getFirst().period().from(), rows.getLast().period().to());
    }

    /**
     * Deletes a reporting line, as if it had never been stored.
     *
     * @param id the ID
     * @throws FuhitoException when the line does not exist
     */
    public void deleteReportingLine(ReportingLineId id) {
        getReportingLine(id);
        access.requireResource(id);
        store.deleteById(id);
    }

    /**
     * Lists the managers of a user on a date, for each assignment of the user.
     * A stored line gives the manager. An assignment with no solid line takes the head of its org unit.
     * A head, and a member of a unit with no head, take the head of the nearest unit above that has one.
     * An assignment in a lateral unit gets no derived manager, and the head of a lateral unit is nobody's derived
     * manager.
     * A head is absent while the status of the period of service is not {@code ACTIVE}. A present acting head leads the
     * unit while its assignment holds, and the other heads look above the unit. With no present acting head, the
     * present heads lead.
     *
     * @param userId the ID of the user
     * @param asOf the date, or null for today
     * @return the managers
     * @throws FuhitoException when the user does not exist
     */
    public List<Reporting> managersOf(UserId userId, LocalDate asOf) {
        LocalDate date = dateOrToday(asOf);
        requireUser(userId);
        return personOf(userId).map(personId -> managersOn(personId, date)).orElse(List.of());
    }

    /**
     * Lists the managers of a person on a date, for each assignment of the person.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today
     * @return the managers
     */
    public List<Reporting> managersOfPerson(PersonId personId, LocalDate asOf) {
        return managersOn(personId, dateOrToday(asOf));
    }

    private List<Reporting> managersOn(PersonId personId, LocalDate date) {
        Snapshot snapshot = new Snapshot(date);
        List<Reporting> result = new ArrayList<>();
        for (Assignment row : snapshot.rowsOfPerson(personId)) {
            List<ReportingLine> lines = snapshot.linesOf(row.assignmentId());
            lines.forEach(line -> result.add(new Reporting(line.managerPersonId(), line.managerUserId(),
                    line.kind(), false, line.id(), row.assignmentId(), row.orgUnitId())));
            if (lines.stream().noneMatch(line -> line.kind() == LineKind.SOLID)) {
                result.addAll(store.readHiddenToo(() -> snapshot.headsAbove(row.orgUnitId(), personId).stream()
                        .map(head -> new Reporting(snapshot.personOf(head), snapshot.userOf(head), LineKind.SOLID,
                                true, null, row.assignmentId(), row.orgUnitId()))
                        .toList()));
            }
        }
        return result;
    }

    /**
     * Lists a page of the direct reports of a user on a date, by the same rules as {@link #managersOf}.
     * The stored lines come first. Then the order is the distance from the org unit of the manager, the org
     * unit, and the assignment.
     *
     * @param userId the ID of the user
     * @param asOf the date, or null for today
     * @param page the part of the list to return
     * @return the direct reports of the page
     * @throws FuhitoException when the user does not exist
     */
    public List<Reporting> reportsOf(UserId userId, LocalDate asOf, Page page) {
        LocalDate date = dateOrToday(asOf);
        requireUser(userId);
        return personOf(userId).map(personId -> reportsOn(personId, date, page)).orElse(List.of());
    }

    /**
     * Lists a page of the direct reports of a person on a date.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today
     * @param page the part of the list to return
     * @return the direct reports of the page
     */
    public List<Reporting> reportsOfPerson(PersonId personId, LocalDate asOf, Page page) {
        return reportsOn(personId, dateOrToday(asOf), page);
    }

    /**
     * Counts the direct reports that {@link #reportsOf} lists on all pages together.
     *
     * @param userId the ID of the user
     * @param asOf the date, or null for today
     * @return the number of direct reports
     * @throws FuhitoException when the user does not exist
     */
    public long countReportsOf(UserId userId, LocalDate asOf) {
        LocalDate date = dateOrToday(asOf);
        requireUser(userId);
        return personOf(userId).map(personId -> countReports(personId, date)).orElse(0L);
    }

    /**
     * Counts the direct reports that {@link #reportsOfPerson} lists on all pages together.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today
     * @return the number of direct reports
     */
    public long countReportsOfPerson(PersonId personId, LocalDate asOf) {
        return countReports(personId, dateOrToday(asOf));
    }

    private long countReports(PersonId personId, LocalDate date) {
        return store.countReportsOn(sources.orgUnits().defaultHierarchyId(), personId, date);
    }

    private List<Reporting> reportsOn(PersonId personId, LocalDate date, Page page) {
        return store.reportsOn(sources.orgUnits().defaultHierarchyId(), personId, date, page.first(), page.max())
                .stream()
                .map(report -> new Reporting(report.personId(), report.userId(), report.kind(), report.derived(),
                        report.lineId(), report.assignmentId(), report.orgUnitId()))
                .toList();
    }

    private Optional<PeriodOfService> periodOfServiceOf(Assignment row) {
        return sources.periodsOfService().findById(row.periodOfServiceId());
    }

    // A user with no person has no period of service, so nobody reports to them and they report to nobody.
    private Optional<PersonId> personOf(UserId userId) {
        return sources.people().findByUser(userId).map(Person::id);
    }

    private void requireUser(UserId userId) {
        if (!sources.users().isKnown(userId)) {
            throw FuhitoException.notFound("user.not_found", Map.of("userId", userId));
        }
    }

    private LocalDate dateOrToday(LocalDate asOf) {
        return asOf == null ? LocalDate.now(clock) : asOf;
    }

    /**
     * The tree, the assignments, and the lines as they are on one date.
     */
    private final class Snapshot {

        private final LocalDate date;
        private final Map<PeriodOfServiceId, Optional<PeriodOfService>> periodsOfService = new HashMap<>();

        Snapshot(LocalDate date) {
            this.date = date;
        }

        private Optional<PeriodOfService> periodOfService(Assignment row) {
            return periodsOfService.computeIfAbsent(row.periodOfServiceId(), id -> periodOfServiceOf(row));
        }

        PersonId personOf(Assignment row) {
            return periodOfService(row).map(PeriodOfService::personId).orElse(null);
        }

        UserId userOf(Assignment row) {
            return periodOfService(row).map(PeriodOfService::userId).orElse(null);
        }

        List<Assignment> rowsOfPerson(PersonId personId) {
            return sources.periodsOfService().findByPerson(personId).stream()
                    .flatMap(periodOfService -> sources.assignments().rowsOfPeriodOfService(periodOfService.id())
                    .stream())
                    .filter(row -> row.period().containsDate(date))
                    .toList();
        }

        List<ReportingLine> linesOf(AssignmentId assignmentId) {
            return store.findByAssignment(assignmentId).stream()
                    .filter(line -> line.period().containsDate(date))
                    .toList();
        }

        private boolean isPresent(Assignment row) {
            return sources.periodsOfService().termsOf(row.periodOfServiceId()).stream()
                    .anyMatch(terms -> terms.period().containsDate(date) && terms.status() == EmploymentStatus.ACTIVE);
        }

        private boolean isActing(Assignment row) {
            return row.kindId() != null && sources.refItems().findById(row.kindId()).map(RefItem::actingHead)
                    .orElse(false);
        }

        private List<Assignment> headsOf(OrgUnitId orgUnitId) {
            List<Assignment> present = sources.assignments().rowsOn(List.of(orgUnitId), date).stream()
                    .filter(row -> row.head() && isPresent(row))
                    .toList();
            List<Assignment> acting = present.stream().filter(this::isActing).toList();
            return acting.isEmpty() ? present : acting;
        }

        // A head looks above the unit, also when an acting head leads it in the head's place.
        private boolean looksAbove(OrgUnitId orgUnitId, PersonId personId) {
            return sources.assignments().rowsOn(List.of(orgUnitId), date).stream()
                    .anyMatch(row -> row.head() && personId.equals(personOf(row)));
        }

        // The heads of the unit, or of the nearest unit above that has a head. A head looks above its own unit.
        List<Assignment> headsAbove(OrgUnitId orgUnitId, PersonId personId) {
            List<OrgUnitState> path = OrgUnitPaths.pathOn(sources.orgUnits(), sources.refItems(),
                    sources.orgUnits().defaultHierarchyId(), orgUnitId, date);
            // A lateral unit is outside the line organization. No line unit is below a lateral unit, so the rest of
            // the path is made of line units.
            if (path.getLast().unitCategory() == UnitCategory.LATERAL_UNIT) {
                return List.of();
            }
            for (int i = path.size() - 1; i >= 0; i--) {
                OrgUnitId unitId = path.get(i).unit().id();
                // The person is no head of this unit from here on, so none of its heads is the person.
                if (looksAbove(unitId, personId)) {
                    continue;
                }
                List<Assignment> heads = headsOf(unitId);
                if (!heads.isEmpty()) {
                    return heads;
                }
            }
            return List.of();
        }
    }
}

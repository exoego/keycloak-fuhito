package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

/**
 * What happens to the data about a user when the user is removed from Keycloak.
 * The history stays. Only what would still hold after today ends today.
 */
public class UserRetirement {

    private final PeriodOfServiceStore periodsOfService;
    private final EmploymentService employmentService;
    private final AssignmentStore assignments;
    private final AssignmentService assignmentService;
    private final ReportingLineStore lines;
    private final PersonStore people;
    private final UnitRoleStore unitRoles;
    private final ExternalIdStore externalIds;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param periodsOfService the storage of periods of service of the realm
     * @param employmentService the operations on periods of service of the realm
     * @param assignments the storage of assignments of the realm
     * @param assignmentService the operations on assignments of the realm
     * @param lines the storage of reporting lines of the realm
     * @param people the storage of people of the realm
     * @param unitRoles the storage of roles over org units of the realm
     * @param externalIds the storage of the IDs of other systems of the realm
     * @param clock the clock that decides what "today" is
     */
    public UserRetirement(PeriodOfServiceStore periodsOfService, EmploymentService employmentService,
            AssignmentStore assignments, AssignmentService assignmentService, ReportingLineStore lines,
            PersonStore people, UnitRoleStore unitRoles, ExternalIdStore externalIds, Clock clock) {
        this.people = people;
        this.unitRoles = unitRoles;
        this.externalIds = externalIds;
        this.periodsOfService = periodsOfService;
        this.employmentService = employmentService;
        this.assignments = assignments;
        this.assignmentService = assignmentService;
        this.lines = lines;
        this.clock = clock;
    }

    /**
     * Ends today what would still hold for a removed user, and keeps everything else.
     * A period of service that is open today ends today, with its terms, its assignments, its roles over org units, and
     * the reporting lines of its assignments. Those that would start today or later are removed.
     * A period of service that would start today or later is removed, because it never held.
     * A reporting line where the user is the manager ends today.
     *
     * @param userId the ID of the removed user
     * @return every write, for the change log
     */
    public List<Write> retireUser(UserId userId) {
        LocalDate today = LocalDate.now(clock);
        List<Write> written = new ArrayList<>();
        List<PeriodOfService> all = periodsOfService.findByUser(userId);
        // A later period of service can continue an earlier one, so the later one goes first.
        all.reversed().stream()
                .filter(periodOfService -> !periodOfService.period().from().isBefore(today))
                .forEach(periodOfService -> removeNeverHeld(periodOfService, written));
        // One write ends them all, as the end of one may remove an assignment that one of another continues. A
        // reason that was stored with a later end stays.
        List<PeriodOfServiceId> open = all.stream()
                .filter(periodOfService -> periodOfService.period().from().isBefore(today)
                        && periodOfService.period().endsAfter(today))
                .map(PeriodOfService::id)
                .toList();
        // Every assignment of the person that starts today or later goes, so no endedOnStart that stays changes.
        List<EmploymentService.Ended> ended = employmentService.endAll(open, today);
        List<List<Write>> cuts = CutRecords.toWritesOfEach(ended.stream().map(EmploymentService.Ended::cut).toList(),
                assignmentService);
        for (int i = 0; i < ended.size(); i++) {
            written.add(new PeriodOfServiceWrite(false, "/end", ended.get(i).view()));
            written.addAll(cuts.get(i));
        }
        List<ReportingLine> managed = people.findByUser(userId).map(person -> lines.findByManager(person.id()))
                .orElse(List.of());
        for (ReportingLine line : managed) {
            if (!line.period().from().isBefore(today)) {
                lines.deleteById(line.id());
                written.add(RemovalWrite.ofLine(line.id()));
            } else if (line.period().endsAfter(today)) {
                lines.updateExisting(line.withPeriod(line.period().endingAt(today)));
                written.add(new ReportingLineWrite(false, "/end", lines.findById(line.id()).orElseThrow()));
            }
        }
        return written;
    }

    private void removeNeverHeld(PeriodOfService periodOfService, List<Write> written) {
        unitRoles.findByPeriodOfService(periodOfService.id()).forEach(role -> {
            unitRoles.deleteById(role.id());
            written.add(RemovalWrite.ofUnitRole(role.id()));
        });
        Set<AssignmentId> assignmentIds = new LinkedHashSet<>();
        for (Assignment row : assignments.rowsOfPeriodOfService(periodOfService.id())) {
            lines.findByAssignment(row.assignmentId()).forEach(line -> {
                lines.deleteById(line.id());
                written.add(RemovalWrite.ofLine(line.id()));
            });
            assignments.deleteById(row.rowId());
            assignmentIds.add(row.assignmentId());
        }
        assignmentIds.forEach(id -> {
            removeExternalIds(ExternalIdRow.ResourceKind.ASSIGNMENT, id);
            written.add(RemovalWrite.ofAssignment(id));
        });
        removeExternalIds(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, periodOfService.id());
        periodsOfService.termsOf(periodOfService.id()).forEach(terms -> periodsOfService.deleteTerms(terms.id()));
        periodsOfService.deleteById(periodOfService.id());
        written.add(RemovalWrite.ofPeriodOfService(periodOfService.id().value()));
    }

    // The entry of the removed resource stands for its IDs.
    private void removeExternalIds(ExternalIdRow.ResourceKind kind, ExtensionId resourceId) {
        externalIds.ofResource(kind, resourceId).forEach(row -> externalIds.deleteById(row.id()));
    }
}

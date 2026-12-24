package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentTerms;
import net.exoego.keycloak.fuhito.domain.EmploymentTermsId;
import net.exoego.keycloak.fuhito.domain.EndReasonCode;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UnitRole;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.AssignmentStore;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.ReportingLineStore;
import net.exoego.keycloak.fuhito.store.UnitRoleStore;

import static net.exoego.keycloak.fuhito.service.EmploymentRules.findOverlap;
import static net.exoego.keycloak.fuhito.service.EmploymentRules.requireContractEnd;
import static net.exoego.keycloak.fuhito.service.EmploymentRules.requireUsable;
import static net.exoego.keycloak.fuhito.service.PeriodOfServiceEnds.periodOfServiceOf;
import static net.exoego.keycloak.fuhito.service.PeriodOfServiceEnds.withPropagated;

/**
 * A transfer between employers as one operation. It ends a period of service and starts the one that continues it at
 * the other employer on the same date.
 */
public class TransferService {

    private final EmploymentService periodsOfService;
    private final EmploymentRules rules;
    private final PeriodOfServiceEnds ends;
    private final PeriodOfServiceStore store;
    private final ExternalIdStore externalIds;
    private final AssignmentStore assignments;
    private final RefItemStore refItems;
    private final Employers employers;
    private final ReportingLineStore reportingLines;
    private final UnitRoleStore unitRoles;
    private final Guards guards;

    TransferService(EmploymentService periodsOfService, EmploymentRules rules, PeriodOfServiceEnds ends,
            PeriodOfServiceStore store, ExternalIdStore externalIds, AssignmentStore assignments,
            RefItemStore refItems, Employers employers, ReportingLineStore reportingLines, UnitRoleStore unitRoles,
            Guards guards) {
        this.periodsOfService = periodsOfService;
        this.rules = rules;
        this.ends = ends;
        this.store = store;
        this.externalIds = externalIds;
        this.assignments = assignments;
        this.refItems = refItems;
        this.employers = employers;
        this.reportingLines = reportingLines;
        this.unitRoles = unitRoles;
        this.guards = guards;
    }

    /**
     * What a transfer wrote.
     *
     * @param ended the period of service at the old employer, with its end
     * @param started the period of service at the new employer
     * @param assignmentIds the IDs of the assignments that the new period of service got
     * @param reportingLines the reporting lines that the new assignments got
     * @param unitRoles the roles over org units that the new period of service got
     * @param cut the records of the old period of service that the end ended on the date or removed
     */
    public record Transfer(PeriodOfServiceView ended, PeriodOfServiceView started, List<AssignmentId> assignmentIds,
            List<ReportingLine> reportingLines, List<UnitRoleService.View> unitRoles, CutRecords cut) {
    }

    /**
     * Moves a person to another employer on a date, in one write.
     * The period of service ends on the date, and a new period of service at the new employer starts on the same date.
     * The new period of service gets the terms, the assignments, the reporting lines, and the roles over org units of
     * the old one from the date on. These are the ones that hold on the date and the ones that were stored for a later
     * date.
     * It names the old period of service as the one that it continues. It keeps the end of the old one, and the new
     * employer must exist until that end. The new terms keep their contract end, which must not be before their
     * start.
     *
     * @param id the ID of the period of service to end
     * @param request the new employer, the date, and the new staff number
     * @return the two periods of service and what the new one got
     * @throws FuhitoException when the period of service has an external employer or does not hold on the day before
     *         and on the date, its terms of the date have a contract that ends before the date, the new employer is not
     *         a legal entity, is the old one, or ends before the new period of service, or a value is bad
     */
    public Transfer transferPeriodOfService(PeriodOfServiceId id, TransferRequest request) {
        Checks.requiredValue("body", request);
        LocalDate date = Checks.requiredValue("validFrom", request.validFrom());
        PeriodOfService old = periodsOfService.getPeriodOfService(id).periodOfService();
        // A move from an agency to direct employment is the end of one period of service and the start of another.
        if (old.employer().isExternal()) {
            throw FuhitoException.invalidValue("period_of_service.transfer_external", Map.of("id", id));
        }
        if (!old.period().containsDate(date) || date.equals(old.period().from())) {
            throw FuhitoException.notFound("period_of_service.not_valid_on", Map.of("id", id, "date", date.toString()));
        }
        Employer employer = employers.employerOf(Checks.requiredValue("employerId", request.employerId()), null, date);
        return transferMoves(List.of(new Move(old, request.staffNumber())), employer, date, request.endReason())
                .getFirst();
    }

    /**
     * Moves every person of one employer to another employer on a date, in one write.
     * It is a transfer of each period of service that holds on the day before and on the date.
     * A period of service that starts on the date or later is not moved. Both employers are legal entities, so an
     * period of service with an external employer is never moved. A request that moves nobody gets the same checks.
     *
     * @param request the two employers, the date, and the staff numbers
     * @return what each transfer wrote, in the order of the first dates of the old periods of service
     * @throws FuhitoException when a value is bad, an employer is not a legal entity on the date, both employers are
     *         the same, the realm has no active end reason with the code, a staff number names a period of service that
     *         is not moved, or one transfer cannot happen
     */
    public List<Transfer> transferAll(TransferAllRequest request) {
        Checks.requiredValue("body", request);
        OrgUnitId fromEmployerId = Checks.requiredValue("fromEmployerId", request.fromEmployerId());
        OrgUnitId toEmployerId = Checks.requiredValue("toEmployerId", request.toEmployerId());
        LocalDate date = Checks.requiredValue("validFrom", request.validFrom());
        Employer from = employers.employerOf(fromEmployerId, null, date);
        Employer to = employers.employerOf(toEmployerId, null, date);
        if (from.equals(to)) {
            throw FuhitoException.invalidValue("period_of_service.same_employer", Map.of("employerId", toEmployerId));
        }
        List<PeriodOfService> moving = store.findByEmployer(fromEmployerId).stream()
                .filter(e -> e.period().containsDate(date) && e.period().from().isBefore(date))
                .toList();
        Map<String, StaffNumber> staffNumbers = request.staffNumbers() == null ? Map.of() : request.staffNumbers();
        Set<String> movingIds = moving.stream().map(e -> e.id().value()).collect(Collectors.toSet());
        for (String id : staffNumbers.keySet()) {
            if (!movingIds.contains(id)) {
                throw FuhitoException.invalidValue("period_of_service.not_transferred",
                        Map.of("id", id, "date", date.toString()));
            }
        }
        if (moving.isEmpty()) {
            // Each move checks the reason itself, as a period of service may keep an inactive reason that it has.
            rules.usableItem(request.endReason(), null);
            return List.of();
        }
        List<Move> moves = moving.stream()
                .map(periodOfService -> new Move(periodOfService, staffNumbers.containsKey(periodOfService.id().value())
                        ? staffNumbers.get(periodOfService.id().value())
                        : request.keepStaffNumbers() ? periodOfService.staffNumber() : null))
                .toList();
        return transferMoves(moves, to, date, request.endReason());
    }

    private record Move(PeriodOfService periodOfService, StaffNumber staffNumber) {
    }

    // What the periods of service have from the date on, read before the end cuts it and removes what would start
    // later. The rows of an assignment are all there, also the ones that end before the date.
    private record Holding(Map<PeriodOfServiceId, List<EmploymentTerms>> terms,
            Map<PeriodOfServiceId, List<Assignment>> rows, Map<PeriodOfServiceId, List<UnitRole>> roles,
            Map<AssignmentId, List<ReportingLine>> lines) {
    }

    // What the new period of service of a transfer gets. Gone has each old resource that the end removes, with its
    // copy, by kind.
    private record Copy(PeriodOfService started, List<EmploymentTerms> terms, List<Assignment> rows,
            List<AssignmentId> assignmentIds, List<ReportingLine> lines, List<UnitRole> roles,
            Map<ExternalIdRow.ResourceKind, Map<ExtensionId, ExtensionId>> gone) {
    }

    // Every check comes before the first write.
    private List<Transfer> transferMoves(List<Move> moves, Employer employer, LocalDate date, EndReasonCode endReason) {
        Optional<RefItem> reason = Optional.ofNullable(endReason).flatMap(refItems::findByCode);
        List<PeriodOfServiceId> ids = moves.stream().map(move -> move.periodOfService().id()).toList();
        Holding holding = readHolding(ids, date);
        EmploymentsByStaffNumber employments = new EmploymentsByStaffNumber(store);
        List<Employment> joined = checkMoves(moves, employer, date, holding, new GivenReason(endReason, reason),
                employments);
        RefItemId reasonId = reason.map(RefItem::id).orElse(null);
        moves.forEach(move -> {
            guards.units().requireResource(move.periodOfService().personId());
            guards.masked().requireNone(move.periodOfService().personId(), "staffNumber", move.staffNumber());
            guards.masked().requireNone(move.periodOfService().personId(), "endReason", reasonId);
        });
        // Each old assignment becomes one new assignment, with every period from the date on.
        Map<AssignmentId, AssignmentId> newAssignmentIds = new HashMap<>();
        holding.rows().values().stream()
                .flatMap(List::stream)
                .filter(row -> row.period().endsAfter(date))
                .forEach(row -> newAssignmentIds.computeIfAbsent(row.assignmentId(),
                        oldId -> ExtensionId.randomId(AssignmentId::new)));
        List<Copy> copies = new ArrayList<>();
        for (int i = 0; i < moves.size(); i++) {
            PeriodOfService old = moves.get(i).periodOfService();
            copies.add(copyHolding(old, new PeriodOfService(ExtensionId.randomId(PeriodOfServiceId::new),
                    joined.get(i).id(), old.personId(), old.userId(),
                    employer, periodFrom(date, old.period()), joined.get(i).staffNumber(), null, null, old.id(), 1),
                    date, holding, newAssignmentIds));
        }

        List<PeriodOfService> olds = moves.stream().map(Move::periodOfService).toList();
        List<Assignment> rows = holding.rows().values().stream().flatMap(List::stream).toList();
        ends.checkEnd(olds, date);

        // The end removes these old resources, so their copies take their external IDs and an import still finds them.
        Map<ExternalIdRow.ResourceKind, Map<ExtensionId, ExtensionId>> gone =
                new EnumMap<>(ExternalIdRow.ResourceKind.class);
        copies.forEach(copy -> copy.gone().forEach((kind, copyIds) ->
                gone.computeIfAbsent(kind, any -> new HashMap<>()).putAll(copyIds)));
        externalIds.moveAll(gone);
        EndedOnStartChanges endings = new EndedOnStartChanges(assignments);
        Map<PeriodOfServiceId, CutRecords> ended = ends.writeEnd(olds, date, any -> reasonId, rows, endings);
        employments.insertNew();
        store.insertAll(copies.stream().map(Copy::started).toList());
        copies.forEach(copy -> copy.terms().forEach(store::insertTerms));
        List<Assignment> copiedRows = copies.stream().flatMap(copy -> copy.rows().stream()).toList();
        assignments.insertAll(copiedRows);
        endings.noteNew(copiedRows);
        copies.forEach(copy -> copy.lines().forEach(reportingLines::insertNew));
        unitRoles.insertAll(copies.stream().flatMap(copy -> copy.roles().stream()).toList());
        // A copy belongs to the transfer of the period of service that it copies.
        Map<AssignmentId, PeriodOfServiceId> periodOfServiceOf = periodOfServiceOf(rows);
        copies.forEach(copy -> copy.rows().forEach(row -> periodOfServiceOf.put(row.assignmentId(),
                copy.started().continuesPeriodOfServiceId())));
        Map<PeriodOfServiceId, CutRecords> cuts = withPropagated(ended, endings.changedBy(), periodOfServiceOf);

        List<PeriodOfServiceId> both = new ArrayList<>(ids);
        copies.forEach(copy -> both.add(copy.started().id()));
        Map<PeriodOfServiceId, PeriodOfServiceView> views = periodsOfService.getAll(both);
        CodeLookup codes = RefItemLookup.codeLookup(refItems, copies.stream()
                .flatMap(copy -> copy.roles().stream()).map(UnitRole::roleId));
        List<Transfer> transfers = new ArrayList<>();
        for (int i = 0; i < copies.size(); i++) {
            Copy copy = copies.get(i);
            transfers.add(new Transfer(views.get(ids.get(i)), views.get(copy.started().id()), copy.assignmentIds(),
                    copy.lines(), copy.roles().stream()
                            .map(role -> new UnitRoleService.View(role,
                            codes.codeOf(CodeKind.UNIT_ROLE, role.roleId())))
                            .toList(), cuts.get(ids.get(i))));
        }
        return transfers;
    }

    // The end reason that the request gives, and its item when the realm has one with the code.
    private record GivenReason(EndReasonCode code, Optional<RefItem> item) {
    }

    // The checks of each move come in the order of the moves, as if they were made one by one.
    private List<Employment> checkMoves(List<Move> moves, Employer employer, LocalDate date, Holding holding,
            GivenReason reason, EmploymentsByStaffNumber employments) {
        employments.readAhead(moves.stream().map(Move::staffNumber).filter(Objects::nonNull).toList());
        Consumer<ValidPeriod> covers = employers.coverageCheck(employer);
        List<Employment> joined = new ArrayList<>();
        // The new periods of service join the others of their people, so two moves of one person count too.
        List<PeriodOfService> held = new ArrayList<>(store.findByPeople(moves.stream()
                .map(move -> move.periodOfService().personId()).toList()));
        for (Move move : moves) {
            PeriodOfService old = move.periodOfService();
            if (employer.equals(old.employer())) {
                throw FuhitoException.invalidValue("period_of_service.same_employer",
                        Map.of("employerId", employer.legalEntityId()));
            }
            holding.terms().getOrDefault(old.id(), List.of())
                    .forEach(terms -> requireContractEnd(terms.contractEndDate(),
                            periodFrom(date, terms.period()).from()));
            covers.accept(periodFrom(date, old.period()));
            PeriodOfService moved = new PeriodOfService(ExtensionId.randomId(PeriodOfServiceId::new), null,
                    old.personId(), null, employer,
                    periodFrom(date, old.period()), null, null, null, null, 1);
            findOverlap(held, moved).ifPresent(e -> {
                throw e;
            });
            held.add(moved);
            Employment employment = employments.employmentOf(old.personId(), employer, move.staffNumber());
            employments.keepNew(employment);
            joined.add(employment);
            if (reason.code() != null) {
                requireUsable(reason.code(), reason.item(), old.endReasonId());
            }
        }
        return joined;
    }

    private Holding readHolding(List<PeriodOfServiceId> periodOfServiceIds, LocalDate date) {
        Map<PeriodOfServiceId, List<Assignment>> rows = assignments.rowsOfPeriodsOfService(periodOfServiceIds).stream()
                .collect(Collectors.groupingBy(Assignment::periodOfServiceId));
        Set<AssignmentId> assignmentIds = rows.values().stream()
                .flatMap(List::stream)
                .filter(row -> row.period().endsAfter(date))
                .map(Assignment::assignmentId)
                .collect(Collectors.toSet());
        return new Holding(
                store.termsOf(periodOfServiceIds).stream()
                        .filter(t -> t.period().endsAfter(date))
                        .collect(Collectors.groupingBy(EmploymentTerms::periodOfServiceId)),
                rows,
                unitRoles.findByPeriodsOfService(periodOfServiceIds).stream()
                        .filter(role -> role.period().endsAfter(date))
                        .collect(Collectors.groupingBy(UnitRole::periodOfServiceId)),
                reportingLines.findByAssignments(assignmentIds).stream()
                        .filter(line -> line.period().endsAfter(date))
                        .collect(Collectors.groupingBy(ReportingLine::assignmentId)));
    }

    private Copy copyHolding(PeriodOfService old, PeriodOfService started, LocalDate date, Holding holding,
            Map<AssignmentId, AssignmentId> newAssignmentIds) {
        List<EmploymentTerms> terms = holding.terms().getOrDefault(old.id(), List.of()).stream()
                .map(t -> t.copyForPeriod(ExtensionId.randomId(EmploymentTermsId::new), started.id(),
                        periodFrom(date, t.period())))
                .toList();
        List<Assignment> all = holding.rows().getOrDefault(old.id(), List.of());
        List<Assignment> moved = all.stream().filter(row -> row.period().endsAfter(date)).toList();
        // An assignment that started before the date stays with its history. The end removes any other one.
        Set<AssignmentId> kept = all.stream()
                .filter(row -> row.period().from().isBefore(date))
                .map(Assignment::assignmentId)
                .collect(Collectors.toSet());
        Map<AssignmentId, AssignmentId> ofPeriodOfService = new LinkedHashMap<>();
        moved.forEach(row -> ofPeriodOfService.put(row.assignmentId(), newAssignmentIds.get(row.assignmentId())));
        Map<ExtensionId, ExtensionId> goneAssignments = new HashMap<>();
        ofPeriodOfService.forEach((oldId, copyId) -> {
            if (!kept.contains(oldId)) {
                goneAssignments.put(oldId, copyId);
            }
        });
        // A copy of an assignment that the end removed takes the system that made it.
        List<Assignment> rows = moved.stream().map(row -> new Assignment(ExtensionId.randomId(AssignmentRowId::new),
                newAssignmentIds.get(row.assignmentId()), started.id(), row.orgUnitId(), periodFrom(date, row.period()),
                row.jobTitleId(), row.occupationId(), row.kindId(), row.workLocationId(), row.costCenterId(),
                row.head(), row.primary(), row.allocationPercent(), row.displayOrder(), row.attributes(),
                kept.contains(row.assignmentId()) ? null : row.source(), 1)).toList();
        List<ReportingLine> oldLines = ofPeriodOfService.keySet().stream()
                .flatMap(oldId -> holding.lines().getOrDefault(oldId, List.of()).stream())
                .toList();
        List<ReportingLine> lines = oldLines.stream()
                .map(line -> new ReportingLine(ExtensionId.randomId(ReportingLineId::new),
                        newAssignmentIds.get(line.assignmentId()),
                        line.managerPersonId(), line.managerUserId(), line.kind(), periodFrom(date, line.period()), 1))
                .toList();
        List<UnitRole> oldRoles = holding.roles().getOrDefault(old.id(), List.of());
        List<UnitRole> roles = oldRoles.stream()
                .map(role -> new UnitRole(ExtensionId.randomId(UnitRoleId::new), started.id(), started.personId(),
                        started.userId(),
                        role.orgUnitId(), role.roleId(), role.includesDescendants(), periodFrom(date, role.period()),
                        1))
                .toList();
        return new Copy(started, terms, rows, List.copyOf(ofPeriodOfService.values()), lines, roles, Map.of(
                ExternalIdRow.ResourceKind.ASSIGNMENT, goneAssignments,
                ExternalIdRow.ResourceKind.REPORTING_LINE,
                goneIds(oldLines, lines, ReportingLine::id, ReportingLine::period, date),
                ExternalIdRow.ResourceKind.UNIT_ROLE,
                goneIds(oldRoles, roles, UnitRole::id, UnitRole::period, date)));
    }

    // The end removes what starts on the date or later. A line and a role that hold before it stay, with their
    // external IDs.
    private static <T> Map<ExtensionId, ExtensionId> goneIds(List<T> old, List<T> copies,
            Function<T, ExtensionId> idOf, Function<T, ValidPeriod> periodOf, LocalDate date) {
        Map<ExtensionId, ExtensionId> gone = new HashMap<>();
        for (int i = 0; i < old.size(); i++) {
            if (!periodOf.apply(old.get(i)).from().isBefore(date)) {
                gone.put(idOf.apply(old.get(i)), idOf.apply(copies.get(i)));
            }
        }
        return gone;
    }

    // What holds on the date starts on the date. What was stored for later keeps its own start.
    private static ValidPeriod periodFrom(LocalDate date, ValidPeriod period) {
        return new ValidPeriod(period.from().isAfter(date) ? period.from() : date, period.to());
    }
}

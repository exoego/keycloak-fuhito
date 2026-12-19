package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.assignmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.assignmentRowId;
import static net.exoego.keycloak.fuhito.service.TestIds.employmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Alice has the periods of service e1 and e2. Bob has e3.
class EndedOnStartChangesTest {

    private final MemoryAssignmentStore store = new MemoryAssignmentStore();
    private final MemoryPeriodOfServiceStore periodsOfService = new MemoryPeriodOfServiceStore();

    @BeforeEach
    void employTwoPeople() {
        store.periodsOfService = periodsOfService;
        employPerson("e1", personId("alice"));
        employPerson("e2", personId("alice"));
        employPerson("e3", personId("bob"));
    }

    private void employPerson(String name, PersonId personId) {
        PeriodOfServiceId id = periodOfServiceId(name);
        periodsOfService.periodsOfService.put(id,
                new PeriodOfService(id, employmentId(name), personId, null, Employer.legalEntity(unitId("x")),
                ValidPeriod.startingAt(LocalDate.of(2020, 4, 1)), null, null, null, null, 1));
    }

    private static Assignment newRow(AssignmentRowId rowId, AssignmentId assignmentId,
            PeriodOfServiceId periodOfServiceId, String from, String to, boolean primary) {
        return new Assignment(rowId, assignmentId, periodOfServiceId, unitId("ward"),
                new ValidPeriod(LocalDate.parse(from), to == null ? null : LocalDate.parse(to)), null, null, null,
                null, null, false, primary, null, 0, Map.of(), null, 1);
    }

    private Assignment storedRow(AssignmentId assignmentId, PeriodOfServiceId periodOfServiceId, String from, String to,
            boolean primary) {
        Assignment row = newRow(assignmentRowId(assignmentId + "-1"), assignmentId, periodOfServiceId, from, to,
                primary);
        store.insertNew(row);
        return row;
    }

    private void replaceRow(Assignment row) {
        store.deleteAll(List.of(row.rowId()));
        store.insertNew(row);
    }

    private static List<PropagatedChange> propagatedChanges(String... names) {
        return List.of(names).stream()
                .map(name -> assignmentId(name).value())
                .sorted()
                .map(id -> new PropagatedChange(DerivedValue.ASSIGNMENT_ENDED_ON_START, id))
                .toList();
    }

    @Test
    void anEndThatMovesEarlierChangesTheAssignmentsThatStartOnTheOldAndOnTheNewEnd() {
        Assignment a = storedRow(assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-10-01", true);
        storedRow(assignmentId("onOld"), periodOfServiceId("e1"), "2026-10-01", null, true);
        storedRow(assignmentId("onNew"), periodOfServiceId("e2"), "2026-07-01", null, true);
        storedRow(assignmentId("otherFlag"), periodOfServiceId("e2"), "2026-07-01", null, false);
        storedRow(assignmentId("ofBob"), periodOfServiceId("e3"), "2026-07-01", null, true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf(assignmentId("a")));

        replaceRow(newRow(a.rowId(), assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-07-01", true));

        assertEquals(Map.of(assignmentId("a"), propagatedChanges("onNew", "onOld")), changes.changedBy());
        assertEquals(List.of(List.of(assignmentId("onNew"), assignmentId("onOld"))), store.countedUp);
        assertEquals(List.of(2L, 2L, 1L, 1L), List.of(store.rowsOf(assignmentId("onOld")).getFirst().version(),
                store.rowsOf(assignmentId("onNew")).getFirst().version(),
                        store.rowsOf(assignmentId("otherFlag")).getFirst().version(),
                store.rowsOf(assignmentId("ofBob")).getFirst().version()));
    }

    @Test
    void aChangeOfTheFlagOfTheLastRowChangesTheAssignmentsThatStartOnTheEnd() {
        storedRow(assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-04-01", true);
        storedRow(assignmentId("primary"), periodOfServiceId("e2"), "2026-04-01", null, true);
        storedRow(assignmentId("post"), periodOfServiceId("e2"), "2026-04-01", null, false);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf(assignmentId("a")));

        replaceRow(newRow(assignmentRowId("a-1"), assignmentId("a"), periodOfServiceId("e1"), "2024-04-01",
                "2025-04-01", true));
        store.insertNew(newRow(assignmentRowId("a-2"), assignmentId("a"), periodOfServiceId("e1"), "2025-04-01",
                "2026-04-01", false));

        assertEquals(propagatedChanges("post", "primary"), changes.changedOthers());
    }

    @Test
    void aChangeOfAnEarlierRowOrOfTheFirstRowChangesNoOtherAssignment() {
        storedRow(assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-04-01", true);
        storedRow(assignmentId("next"), periodOfServiceId("e1"), "2026-04-01", null, true);
        storedRow(assignmentId("before"), periodOfServiceId("e1"), "2023-04-01", "2024-04-01", true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf(assignmentId("a")));

        // The start and the flag of the first row count only for the list of the assignment itself.
        replaceRow(newRow(assignmentRowId("a-1"), assignmentId("a"), periodOfServiceId("e1"), "2024-05-01",
                "2025-04-01", false));
        store.insertNew(newRow(assignmentRowId("a-2"), assignmentId("a"), periodOfServiceId("e1"), "2025-04-01",
                "2026-04-01", true));

        assertEquals(List.of(), changes.changedOthers());
        assertEquals(List.of(), store.countedUp);
    }

    @Test
    void aNewAndARemovedAssignmentChangeTheAssignmentsThatStartOnTheirEnd() {
        Assignment removed = storedRow(assignmentId("removed"), periodOfServiceId("e1"), "2024-04-01", "2026-04-01",
                false);
        storedRow(assignmentId("next"), periodOfServiceId("e2"), "2026-04-01", null, false);
        storedRow(assignmentId("later"), periodOfServiceId("e2"), "2027-04-01", null, true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf(assignmentId("removed")));
        Assignment added = newRow(assignmentRowId("added-1"), assignmentId("added"), periodOfServiceId("e1"),
                "2026-04-01", "2027-04-01", true);
        Assignment open = newRow(assignmentRowId("open-1"), assignmentId("open"), periodOfServiceId("e1"), "2027-04-01",
                null, true);

        store.deleteAll(List.of(removed.rowId()));
        store.insertAll(List.of(added, open));
        changes.noteNew(List.of(added, open));

        assertEquals(Map.of(assignmentId("removed"), propagatedChanges("next"), assignmentId("added"),
                propagatedChanges("later")), changes.changedBy());
    }

    @Test
    void aNewAssignmentGetsNoPropagatedChangeAndAnAssignmentIsNamedOnceUnderItsFirstCause() {
        Assignment a = storedRow(assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-10-01", true);
        storedRow(assignmentId("c"), periodOfServiceId("e2"), "2026-10-01", null, true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf(assignmentId("a")));

        // A move of A in July. The new assignment B starts on the new end of A and ends on the start of C.
        replaceRow(newRow(a.rowId(), assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-07-01", true));
        Assignment b = newRow(assignmentRowId("b-1"), assignmentId("b"), periodOfServiceId("e1"), "2026-07-01",
                "2026-10-01", true);
        store.insertNew(b);
        changes.noteNew(List.of(b));

        assertEquals(Map.of(assignmentId("a"), propagatedChanges("c")), changes.changedBy());
        assertEquals(List.of(List.of(assignmentId("c"))), store.countedUp);
    }

    @Test
    void aWriteThatKeepsTheEndReadsNothingMore() {
        storedRow(assignmentId("a"), periodOfServiceId("e1"), "2024-04-01", "2026-04-01", true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf(assignmentId("a")));
        changes.noteNew(List.of(newRow(assignmentRowId("open-1"), assignmentId("open"), periodOfServiceId("e1"),
                "2026-04-01", null, true)));

        assertEquals(List.of(), changes.changedOthers());
        assertEquals(List.of(), new EndedOnStartChanges(store).changedOthers());
        assertEquals(List.of(), store.countedUp);
    }
}

package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.Assignment;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
                new PeriodOfService(id, name, personId, null, Employer.legalEntity(unitId("x")),
                ValidPeriod.startingAt(LocalDate.of(2020, 4, 1)), null, null, null, null, 1));
    }

    private static Assignment newRow(String rowId, String assignmentId, PeriodOfServiceId periodOfServiceId,
            String from, String to, boolean primary) {
        return new Assignment(rowId, assignmentId, periodOfServiceId, unitId("ward"),
                new ValidPeriod(LocalDate.parse(from), to == null ? null : LocalDate.parse(to)), null, null, null,
                null, null, false, primary, null, 0, Map.of(), null, 1);
    }

    private Assignment storedRow(String assignmentId, PeriodOfServiceId periodOfServiceId, String from, String to,
            boolean primary) {
        Assignment row = newRow(assignmentId + "-1", assignmentId, periodOfServiceId, from, to, primary);
        store.insertNew(row);
        return row;
    }

    private void replaceRow(Assignment row) {
        store.deleteAll(List.of(row.rowId()));
        store.insertNew(row);
    }

    private static List<PropagatedChange> propagatedChanges(String... assignmentIds) {
        return List.of(assignmentIds).stream()
                .map(id -> new PropagatedChange(DerivedValue.ASSIGNMENT_ENDED_ON_START, id))
                .toList();
    }

    @Test
    void anEndThatMovesEarlierChangesTheAssignmentsThatStartOnTheOldAndOnTheNewEnd() {
        Assignment a = storedRow("a", periodOfServiceId("e1"), "2024-04-01", "2026-10-01", true);
        storedRow("onOld", periodOfServiceId("e1"), "2026-10-01", null, true);
        storedRow("onNew", periodOfServiceId("e2"), "2026-07-01", null, true);
        storedRow("otherFlag", periodOfServiceId("e2"), "2026-07-01", null, false);
        storedRow("ofBob", periodOfServiceId("e3"), "2026-07-01", null, true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf("a"));

        replaceRow(newRow(a.rowId(), "a", periodOfServiceId("e1"), "2024-04-01", "2026-07-01", true));

        assertEquals(Map.of("a", propagatedChanges("onNew", "onOld")), changes.changedBy());
        assertEquals(List.of(List.of("onNew", "onOld")), store.countedUp);
        assertEquals(List.of(2L, 2L, 1L, 1L), List.of(store.rowsOf("onOld").getFirst().version(),
                store.rowsOf("onNew").getFirst().version(), store.rowsOf("otherFlag").getFirst().version(),
                store.rowsOf("ofBob").getFirst().version()));
    }

    @Test
    void aChangeOfTheFlagOfTheLastRowChangesTheAssignmentsThatStartOnTheEnd() {
        storedRow("a", periodOfServiceId("e1"), "2024-04-01", "2026-04-01", true);
        storedRow("primary", periodOfServiceId("e2"), "2026-04-01", null, true);
        storedRow("post", periodOfServiceId("e2"), "2026-04-01", null, false);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf("a"));

        replaceRow(newRow("a-1", "a", periodOfServiceId("e1"), "2024-04-01", "2025-04-01", true));
        store.insertNew(newRow("a-2", "a", periodOfServiceId("e1"), "2025-04-01", "2026-04-01", false));

        assertEquals(propagatedChanges("post", "primary"), changes.changedOthers());
    }

    @Test
    void aChangeOfAnEarlierRowOrOfTheFirstRowChangesNoOtherAssignment() {
        storedRow("a", periodOfServiceId("e1"), "2024-04-01", "2026-04-01", true);
        storedRow("next", periodOfServiceId("e1"), "2026-04-01", null, true);
        storedRow("before", periodOfServiceId("e1"), "2023-04-01", "2024-04-01", true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf("a"));

        // The start and the flag of the first row count only for the list of the assignment itself.
        replaceRow(newRow("a-1", "a", periodOfServiceId("e1"), "2024-05-01", "2025-04-01", false));
        store.insertNew(newRow("a-2", "a", periodOfServiceId("e1"), "2025-04-01", "2026-04-01", true));

        assertEquals(List.of(), changes.changedOthers());
        assertEquals(List.of(), store.countedUp);
    }

    @Test
    void aNewAndARemovedAssignmentChangeTheAssignmentsThatStartOnTheirEnd() {
        Assignment removed = storedRow("removed", periodOfServiceId("e1"), "2024-04-01", "2026-04-01", false);
        storedRow("next", periodOfServiceId("e2"), "2026-04-01", null, false);
        storedRow("later", periodOfServiceId("e2"), "2027-04-01", null, true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf("removed"));
        Assignment added = newRow("added-1", "added", periodOfServiceId("e1"), "2026-04-01", "2027-04-01", true);
        Assignment open = newRow("open-1", "open", periodOfServiceId("e1"), "2027-04-01", null, true);

        store.deleteAll(List.of(removed.rowId()));
        store.insertAll(List.of(added, open));
        changes.noteNew(List.of(added, open));

        assertEquals(Map.of("removed", propagatedChanges("next"), "added", propagatedChanges("later")),
                changes.changedBy());
    }

    @Test
    void aNewAssignmentGetsNoPropagatedChangeAndAnAssignmentIsNamedOnceUnderItsFirstCause() {
        Assignment a = storedRow("a", periodOfServiceId("e1"), "2024-04-01", "2026-10-01", true);
        storedRow("c", periodOfServiceId("e2"), "2026-10-01", null, true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf("a"));

        // A move of A in July. The new assignment B starts on the new end of A and ends on the start of C.
        replaceRow(newRow(a.rowId(), "a", periodOfServiceId("e1"), "2024-04-01", "2026-07-01", true));
        Assignment b = newRow("b-1", "b", periodOfServiceId("e1"), "2026-07-01", "2026-10-01", true);
        store.insertNew(b);
        changes.noteNew(List.of(b));

        assertEquals(Map.of("a", propagatedChanges("c")), changes.changedBy());
        assertEquals(List.of(List.of("c")), store.countedUp);
    }

    @Test
    void aWriteThatKeepsTheEndReadsNothingMore() {
        storedRow("a", periodOfServiceId("e1"), "2024-04-01", "2026-04-01", true);
        EndedOnStartChanges changes = new EndedOnStartChanges(store);
        changes.noteRows(store.rowsOf("a"));
        changes.noteNew(List.of(newRow("open-1", "open", periodOfServiceId("e1"), "2026-04-01", null, true)));

        assertEquals(List.of(), changes.changedOthers());
        assertEquals(List.of(), new EndedOnStartChanges(store).changedOthers());
        assertEquals(List.of(), store.countedUp);
    }
}

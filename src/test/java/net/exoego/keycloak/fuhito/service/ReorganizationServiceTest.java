package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccession;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.UnitNames.jaNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReorganizationServiceTest {

    private static OrgUnitId unitIdOf(String id) {
        return ExtensionId.ofText(id, OrgUnitId::new);
    }

    private static List<OrgUnitId> idsOf(List<String> ids) {
        return ids == null ? null : ids.stream().map(OrgUnitId::new).toList();
    }

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final OrgUnitService orgUnits = new OrgUnitService(store, externalIds, new MemoryAssignmentStore(), refItems,
            Clock.systemUTC());
    private final OrgUnitReadService orgUnitReads = orgUnits.readService();
    private final ReorganizationService service = new ReorganizationService(orgUnits);
    private final List<Collection<String>> locked = new ArrayList<>();

    private String createUnit(String name, String parentId) {
        return orgUnits.createOrgUnit(new NewOrgUnit(null, "ja", jaNames(name), null, parentId,
                LocalDate.parse("2026-04-01"), null,
                null, null, null)).unit().id();
    }

    // A step of a stored unit names the version that the unit has now, as a caller that just read it does.
    private Long versionOf(String id) {
        return id == null ? null : orgUnitReads.versionOf(id);
    }

    private static ReorganizationStep createStep(String ref, String name, String parentId, String parentRef) {
        return new ReorganizationStep("create", ref, null, null, null, unitIdOf(parentId), parentRef, null, "ja",
                jaNames(name), null, null, null, null, null, null, null);
    }

    private ReorganizationStep changeStep(String id, String name) {
        return new ReorganizationStep("change", null, unitIdOf(id), null, versionOf(id), null, null, null, "ja",
                jaNames(name), null, null, null, null, null, null, null);
    }

    private ReorganizationStep moveStep(String id, String unitRef, String parentId, String parentRef) {
        return new ReorganizationStep("move", null, unitIdOf(id), unitRef, versionOf(id), unitIdOf(parentId), parentRef,
                null, null, null, null, null, null, null, null, null, null);
    }

    private ReorganizationStep endStep(String id) {
        return new ReorganizationStep("end", null, unitIdOf(id), null, versionOf(id), null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    private ReorganizationStep succeedStep(String id, List<String> successorIds, List<String> successorRefs) {
        return new ReorganizationStep("succeed", null, unitIdOf(id), null, versionOf(id), null, null, null, null, null,
                null, null, null, null, null, idsOf(successorIds), successorRefs);
    }

    private List<ReorganizationService.Result> applySteps(LocalDate date, List<ReorganizationStep> steps) {
        return service.applySteps(date, steps, locked::add);
    }

    private List<String> predecessorsOf(String id) {
        return orgUnitReads.successionsOf(id).predecessors().stream().map(OrgUnitSuccession::predecessorId).toList();
    }

    private List<String> successorsOf(String id) {
        return orgUnitReads.successionsOf(id).successors().stream().map(OrgUnitSuccession::successorId).toList();
    }

    private List<String> treeOn(LocalDate asOf) {
        return Trees.allUnits(orgUnits, asOf, null).stream()
                .map(s -> s.version().names().primaryValue().name() + (s.parentId() == null ? "" : " < "
                        + orgUnitReads.getOrgUnit(s.parentId(), asOf).version().names().primaryValue().name()))
                .toList();
    }

    private FuhitoException failureOf(LocalDate date, List<ReorganizationStep> steps) {
        return assertThrows(FuhitoException.class, () -> applySteps(date, steps));
    }

    @Test
    void appliesEveryKindOfStepOnOneDate() {
        String hospital = createUnit("Hospital", null);
        String medicine = createUnit("Medicine", hospital);
        String surgery = createUnit("Surgery", hospital);
        String oldOffice = createUnit("Old Office", hospital);

        List<ReorganizationService.Result> results = applySteps(LocalDate.parse("2027-04-01"), List.of(
                changeStep(hospital, "General Hospital"),
                createStep("clinical", "Clinical Division", hospital, null),
                moveStep(medicine, null, null, "clinical"),
                moveStep(surgery, null, null, "clinical"),
                createStep(null, "Outpatient", null, "clinical"),
                endStep(oldOffice)));

        assertEquals(List.of("change", "create", "move", "move", "create", "end"),
                results.stream().map(ReorganizationService.Result::op).toList());
        // Every stored unit of the steps is locked at once. A unit that a step creates needs no lock.
        assertEquals(List.of(List.of(hospital, medicine, surgery, oldOffice)), locked);
        assertEquals("General Hospital", results.getFirst().unit().version().names().primaryValue().name());
        assertEquals(results.get(1).unit().unit().id(), results.get(2).unit().parentId());
        assertEquals("Old Office", results.get(5).unit().version().names().primaryValue().name());
        assertEquals(List.of("Hospital", "Medicine < Hospital", "Old Office < Hospital", "Surgery < Hospital"),
                treeOn(LocalDate.parse("2027-03-31")));
        assertEquals(List.of("General Hospital", "Clinical Division < General Hospital",
                "Medicine < Clinical Division", "Outpatient < Clinical Division", "Surgery < Clinical Division"),
                treeOn(LocalDate.parse("2027-04-01")));
    }

    @Test
    void aStepGivesAUnitItsWorkLocationAndItsCostCenter() {
        refItems.insertItem(new RefItem(itemId("tokyo"), RefKind.WORK_LOCATION, "tokyo",
                ItemNames.localizedEnglish("Tokyo"), 0, Map.of(), true));
        refItems.insertItem(new RefItem(itemId("cc"), RefKind.COST_CENTER, "cc", ItemNames.localizedEnglish("CC"), 0,
                Map.of(), true));
        String hospital = createUnit("Hospital", null);

        List<ReorganizationService.Result> results = applySteps(LocalDate.parse("2027-04-01"), List.of(
                new ReorganizationStep("change", null, unitIdOf(hospital), null, versionOf(hospital), null, null, null,
                        "ja", jaNames("Hospital"), null, "tokyo", null, null, null, null, null),
                new ReorganizationStep("create", null, null, null, null, unitIdOf(hospital), null, null, "ja",
                        jaNames("Ward"), null, null, "cc", null, null, null, null)));

        LocationAndCost ward = results.get(1).unit().places();
        assertEquals("tokyo", results.getFirst().unit().places().workLocation());
        assertNull(ward.workLocation());
        assertEquals("cc", ward.costCenter());
        assertEquals("tokyo", ward.effectiveWorkLocation());
        assertNull(orgUnitReads.getOrgUnit(hospital, LocalDate.parse("2027-03-31")).places().effectiveWorkLocation());
    }

    @Test
    void aMergerAndASplitLinkTheOldUnitsToTheNewOnes() {
        String hospital = createUnit("Hospital", null);
        String a = createUnit("Ward A", hospital);
        String b = createUnit("Ward B", hospital);
        String c = createUnit("Ward C", hospital);
        String office = createUnit("Old Office", hospital);

        List<ReorganizationService.Result> results = applySteps(LocalDate.parse("2027-04-01"), List.of(
                createStep("ab", "Ward AB", hospital, null),
                succeedStep(a, null, List.of("ab")),
                succeedStep(b, null, List.of("ab")),
                createStep("c1", "Ward C1", hospital, null),
                createStep("c2", "Ward C2", hospital, null),
                succeedStep(c, null, List.of("c1", "c2")),
                // A unit can also follow one that exists already.
                succeedStep(office, List.of(hospital), null)));

        String ab = results.getFirst().unit().unit().id();
        String c1 = results.get(3).unit().unit().id();
        String c2 = results.get(4).unit().unit().id();
        assertEquals("Ward A", results.get(1).unit().version().names().primaryValue().name());
        assertEquals(List.of(ab), results.get(1).successions().successors().stream()
                .map(OrgUnitSuccession::successorId).toList());
        assertNull(results.getFirst().successions());
        assertEquals(List.of("Hospital", "Ward AB < Hospital", "Ward C1 < Hospital", "Ward C2 < Hospital"),
                treeOn(LocalDate.parse("2027-04-01")));
        assertEquals(List.of(a, b).stream().sorted().toList(), predecessorsOf(ab));
        assertEquals(List.of(), successorsOf(ab));
        assertEquals(List.of(c1, c2).stream().sorted().toList(), successorsOf(c));
        assertEquals(List.of(c), predecessorsOf(c2));
        assertEquals(List.of(office), predecessorsOf(hospital));
        assertEquals(LocalDate.of(2027, 4, 1), orgUnitReads.successionsOf(c).successors().getFirst().effectiveDate());
    }

    @Test
    void aSuccessionNeedsUnitsThatExistOnTheDate() {
        String a = createUnit("A", null);
        String child = createUnit("Child", a);
        String b = createUnit("B", null);
        String later = orgUnits.createOrgUnit(new NewOrgUnit(null, "ja", jaNames("Later"), null, null,
                LocalDate.parse("2028-04-01"),
                null, null, null, null)).unit().id();

        FuhitoException none = failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b, null, null)));
        assertEquals("invalid.required", none.errorCode());
        assertEquals(Map.of("field", "successorIds", "step", "0"), none.messageParams());
        FuhitoException empty = failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b, List.of(), null)));
        assertEquals("invalid.blank", empty.errorCode());
        assertEquals(Map.of("field", "successorIds", "step", "0"), empty.messageParams());
        assertEquals(Map.of("field", "successorRefs", "step", "0"),
                failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b, List.of(b),
                List.of()))).messageParams());
        assertEquals("org_unit.successor_self",
                failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b, List.of(b), null))).errorCode());
        assertEquals("org_unit.not_found",
                failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b,
                        List.of("9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e"), null))).errorCode());
        assertEquals("org_unit.not_valid_on",
                failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b, List.of(later), null))).errorCode());
        assertEquals(Map.of("field", "successorRef", "ref", "x", "step", "0"),
                failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(b, null, List.of("x")))).messageParams());
        // The unit ends as an end does, so the units below must move first.
        assertEquals("org_unit.has_children",
                failureOf(LocalDate.parse("2027-04-01"), List.of(succeedStep(a, List.of(b), null))).errorCode());
        assertEquals(List.of(), store.successions);
        assertEquals(List.of(child), List.of(orgUnitReads.getOrgUnit(child,
                LocalDate.parse("2027-04-01")).unit().id()));
    }

    @Test
    void aStepCanMoveAUnitThatAnEarlierStepCreated() {
        String a = createUnit("A", null);

        applySteps(LocalDate.parse("2027-04-01"), List.of(createStep("b", "B", null, null), moveStep(null, "b", a,
                null),
                new ReorganizationStep("change", null, null, "b", null, null, null, null, "ja", jaNames("B2"), null,
                        null, null, null, null, null, null)));

        assertEquals(List.of("A", "B2 < A"), treeOn(LocalDate.parse("2027-04-01")));
    }

    @Test
    void aStepOfAStoredUnitNamesTheVersionThatTheCallerRead() {
        String a = createUnit("A", null);
        String b = createUnit("B", null);
        long current = orgUnitReads.versionOf(a);

        // Every step of one unit names the version of before the request.
        applySteps(LocalDate.parse("2027-04-01"), List.of(changeStep(a, "A2"), moveStep(a, null, b, null)));

        // The units are locked at once before the first check, and the new parent does not change.
        assertEquals(List.of(List.of(a)), locked);
        assertEquals(List.of("B", "A2 < B"), treeOn(LocalDate.parse("2027-04-01")));
        FuhitoException none = failureOf(LocalDate.parse("2028-04-01"), List.of(changeStep(b, "B2"),
                new ReorganizationStep("end", null, unitIdOf(a), null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null)));
        assertEquals(FuhitoException.Reason.INVALID, none.failureReason());
        assertEquals("version.required", none.errorCode());
        assertEquals(Map.of("step", "1"), none.messageParams());
        FuhitoException old = failureOf(LocalDate.parse("2028-04-01"), List.of(new ReorganizationStep("end", null,
                unitIdOf(a), null, current - 1, null, null, null, null, null, null, null, null, null, null, null,
                null)));
        assertEquals(FuhitoException.Reason.CONFLICT, old.failureReason());
        assertEquals(Map.of("version", Long.toString(current), "step", "0"), old.messageParams());
        // The check comes before every step, so the change of the first step was not written.
        assertEquals(List.of("B", "A2 < B"), treeOn(LocalDate.parse("2028-04-01")));
    }

    @Test
    void aFailureNamesTheStep() {
        String a = createUnit("A", null);
        String child = createUnit("Child", a);

        FuhitoException e = failureOf(LocalDate.parse("2027-04-01"), List.of(changeStep(child, "Child 2"), endStep(a)));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("org_unit.has_children", e.errorCode());
        assertEquals("1", e.messageParams().get("step"));
        assertEquals(a, e.messageParams().get("id"));
    }

    @Test
    void anEmptyTextInAStepFailsBeforeAnyStepRuns() {
        String a = createUnit("A", null);
        String b = createUnit("B", null);

        FuhitoException e = failureOf(LocalDate.parse("2027-04-01"), List.of(changeStep(a, "A2"), changeStep(b, " ")));

        assertEquals("invalid.blank", e.errorCode());
        assertEquals(Map.of("field", "names.ja.name", "step", "1"), e.messageParams());
        assertEquals("A", orgUnitReads.getOrgUnit(a,
                LocalDate.parse("2027-04-01")).version().names().primaryValue().name());
    }

    @Test
    void aFieldThatTheOperationDoesNotReadFailsBeforeAnyStepRuns() {
        String a = createUnit("A", null);
        String b = createUnit("B", null);
        Long v = versionOf(b);
        List<String> successors = List.of(a);
        List<String> before = treeOn(LocalDate.parse("2027-04-01"));
        Map<String, ReorganizationStep> steps = Map.of(
                "create id", new ReorganizationStep("create", null, unitIdOf(b), null, null, null, null, null, "ja",
                        jaNames("C"), null, null, null, null, null, null, null),
                "create version", new ReorganizationStep("create", null, null, null, 1L, null, null, null, "ja",
                        jaNames("C"), null, null, null, null, null, null, null),
                "change ref", new ReorganizationStep("change", "x", unitIdOf(b), null, v, null, null, null, "ja",
                        jaNames("B2"), null, null, null, null, null, null, null),
                "change parentId", new ReorganizationStep("change", null, unitIdOf(b), null, v, unitIdOf(a), null, null,
                        "ja", jaNames("B2"), null, null, null, null, null, null, null),
                "move names", new ReorganizationStep("move", null, unitIdOf(b), null, v, unitIdOf(a), null, null, null,
                        jaNames("B2"), null, null, null, null, null, null, null),
                "move displayOrder", new ReorganizationStep("move", null, unitIdOf(b), null, v, unitIdOf(a), null, null,
                        null, null, null, null, null, 1, null, null, null),
                "move version", new ReorganizationStep("move", null, null, "new", 1L, unitIdOf(a), null, null, null,
                        null, null, null, null, null, null, null, null),
                "end successorIds", new ReorganizationStep("end", null, unitIdOf(b), null, v, null, null, null, null,
                        null, null, null, null, null, null, idsOf(successors), null),
                "succeed parentId", new ReorganizationStep("succeed", null, unitIdOf(b), null, v, unitIdOf(a), null,
                        null, null, null, null, null, null, null, null, idsOf(successors), null),
                "succeed attributes", new ReorganizationStep("succeed", null, unitIdOf(b), null, v, null, null, null,
                        null, null, null, null, null, null, Map.of("k", "v"), idsOf(successors), null));

        steps.forEach((name, step) -> {
            FuhitoException e = failureOf(LocalDate.parse("2027-04-01"), List.of(createStep("new", "New", null, null),
                    changeStep(a, "A2"), step));
            assertEquals(FuhitoException.Reason.INVALID, e.failureReason(), name);
            assertEquals("reorganization.field_unused", e.errorCode(), name);
            String field = name.substring(name.indexOf(' ') + 1);
            assertEquals(Map.of("field", field, "op", step.op(), "step", "2"), e.messageParams(), name);
        });

        // The check comes before the lock, so no step ran.
        assertEquals(List.of(), locked);
        assertEquals(before, treeOn(LocalDate.parse("2027-04-01")));
    }

    @Test
    void aStepThatNamesAUnitInTwoWaysFailsBeforeAnyStepRuns() {
        String a = createUnit("A", null);
        String b = createUnit("B", null);
        List<String> before = treeOn(LocalDate.parse("2027-04-01"));
        Map<String, ReorganizationStep> steps = Map.of(
                "id unitRef", moveStep(b, "new", a, null),
                "parentId parentRef", createStep(null, "C", a, "new"),
                "parentId parentRef of a move", moveStep(b, null, a, "new"));

        steps.forEach((name, step) -> {
            FuhitoException e = failureOf(LocalDate.parse("2027-04-01"), List.of(createStep("new", "New", null, null),
                    changeStep(a, "A2"), step));
            assertEquals(FuhitoException.Reason.INVALID, e.failureReason(), name);
            assertEquals("invalid.twice", e.errorCode(), name);
            String[] fields = name.split(" ", -1);
            assertEquals(Map.of("field", fields[0], "otherField", fields[1], "step", "2"), e.messageParams(), name);
        });

        assertEquals(List.of(), locked);
        assertEquals(before, treeOn(LocalDate.parse("2027-04-01")));
    }

    @Test
    void rejectsBadRequests() {
        String a = createUnit("A", null);

        assertEquals("invalid.required", failureOf(null, List.of(endStep(a))).errorCode());
        assertEquals("invalid.required", failureOf(LocalDate.parse("2027-04-01"), null).errorCode());
        FuhitoException empty = failureOf(LocalDate.parse("2027-04-01"), List.of());
        assertEquals("invalid.blank", empty.errorCode());
        assertEquals(Map.of("field", "steps"), empty.messageParams());
        assertNull(empty.messageParams().get("step"));

        FuhitoException noOp = failureOf(LocalDate.parse("2027-04-01"), List.of(new ReorganizationStep(null, null,
                unitIdOf(a), null, null, null, null, null, "ja", jaNames(null), null, null, null, null, null, null,
                null)));
        assertEquals("invalid.required", noOp.errorCode());
        assertEquals(Map.of("field", "op", "step", "0"), noOp.messageParams());
        FuhitoException badOp = failureOf(LocalDate.parse("2027-04-01"), List.of(new ReorganizationStep("merge", null,
                unitIdOf(a), null, null, null, null, null, "ja", jaNames(null), null, null, null, null, null, null,
                null)));
        assertEquals("invalid.choice", badOp.errorCode());
        assertEquals(Map.of("field", "op", "value", "merge", "step", "0"), badOp.messageParams());
        List<ReorganizationStep> withNull = new ArrayList<>();
        withNull.add(null);
        assertEquals("invalid.required", failureOf(LocalDate.parse("2027-04-01"), withNull).errorCode());

        assertEquals(Map.of("field", "id", "step", "0"),
                failureOf(LocalDate.parse("2027-04-01"), List.of(endStep(null))).messageParams());
        assertEquals(Map.of("field", "id", "step", "0"),
                failureOf(LocalDate.parse("2027-04-01"), List.of(changeStep(null, "x"))).messageParams());
        assertEquals(Map.of("field", "id", "step", "0"),
                failureOf(LocalDate.parse("2027-04-01"), List.of(moveStep(null, null, a, null))).messageParams());
    }

    @Test
    void rejectsAnUnknownOrRepeatedRef() {
        String a = createUnit("A", null);

        FuhitoException unknownParent = failureOf(LocalDate.parse("2027-04-01"), List.of(createStep(null, "B", null,
                "nope")));
        assertEquals("reorganization.ref_unknown", unknownParent.errorCode());
        assertEquals(Map.of("field", "parentRef", "ref", "nope", "step", "0"), unknownParent.messageParams());
        FuhitoException unknownUnit = failureOf(LocalDate.parse("2027-04-01"), List.of(moveStep(null, "later", a, null),
                createStep("later", "L", null, null)));
        assertEquals(Map.of("field", "unitRef", "ref", "later", "step", "0"), unknownUnit.messageParams());

        FuhitoException repeated = failureOf(LocalDate.parse("2027-04-01"), List.of(createStep("x", "X1", null, null),
                createStep("x", "X2", null, null)));
        assertEquals("reorganization.ref_taken", repeated.errorCode());
        assertEquals(Map.of("ref", "x", "step", "1"), repeated.messageParams());
    }
}

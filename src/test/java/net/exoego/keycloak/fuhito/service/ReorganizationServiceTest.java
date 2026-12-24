package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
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

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    private final MemoryOrgUnitStore store = new MemoryOrgUnitStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final OrgUnitService orgUnits = new OrgUnitService(
            new OrgUnitStores(store, externalIds, new MemoryAssignmentStore(), refItems), Clock.systemUTC());
    private final OrgUnitReadService orgUnitReads = orgUnits.readService();
    private final ReorganizationService service = new ReorganizationService(orgUnits);
    private final List<Collection<String>> locked = new ArrayList<>();

    private OrgUnitId createUnit(String name, OrgUnitId parentId) {
        return orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames(name), null, parentId,
                LocalDate.parse("2026-04-01"), null,
                null, null, null)).unit().id();
    }

    // A step of a stored unit names the version that the unit has now, as a caller that just read it does.
    private Long versionOf(OrgUnitId id) {
        return id == null ? null : orgUnitReads.versionOf(id);
    }

    private static ReorganizationStep createStep(String ref, String name, OrgUnitId parentId, String parentRef) {
        return new ReorganizationStep("create", ref, null, null, null, parentId, parentRef, null, "ja",
                LanguageTags.keysAsText(jaNames(name)), null, null, null, null, null, null, null);
    }

    private ReorganizationStep changeStep(OrgUnitId id, String name) {
        return new ReorganizationStep("change", null, id, null, versionOf(id), null, null, null, "ja",
                LanguageTags.keysAsText(jaNames(name)), null, null, null, null, null, null, null);
    }

    private ReorganizationStep moveStep(OrgUnitId id, String unitRef, OrgUnitId parentId, String parentRef) {
        return new ReorganizationStep("move", null, id, unitRef, versionOf(id), parentId, parentRef,
                null, null, null, null, null, null, null, null, null, null);
    }

    private ReorganizationStep endStep(OrgUnitId id) {
        return new ReorganizationStep("end", null, id, null, versionOf(id), null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    private ReorganizationStep succeedStep(OrgUnitId id, List<OrgUnitId> successorIds, List<String> successorRefs) {
        return new ReorganizationStep("succeed", null, id, null, versionOf(id), null, null, null, null, null,
                null, null, null, null, null, successorIds, successorRefs);
    }

    private List<ReorganizationService.Result> applySteps(LocalDate date, List<ReorganizationStep> steps) {
        return service.applySteps(date, steps, locked::add);
    }

    private List<OrgUnitId> predecessorsOf(OrgUnitId id) {
        return orgUnitReads.successionsOf(id).predecessors().stream().map(OrgUnitSuccession::predecessorId).toList();
    }

    private List<OrgUnitId> successorsOf(OrgUnitId id) {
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
        OrgUnitId hospital = createUnit("Hospital", null);
        OrgUnitId medicine = createUnit("Medicine", hospital);
        OrgUnitId surgery = createUnit("Surgery", hospital);
        OrgUnitId oldOffice = createUnit("Old Office", hospital);

        List<ReorganizationService.Result> results = applySteps(LocalDate.parse("2027-04-01"), List.of(
                changeStep(hospital, "General Hospital"),
                createStep("clinical", "Clinical Division", hospital, null),
                moveStep(medicine, null, null, "clinical"),
                moveStep(surgery, null, null, "clinical"),
                createStep(null, "Outpatient", null, "clinical"),
                endStep(oldOffice)));

        assertEquals(List.of("change", "create", "move", "move", "create", "end"),
                results.stream().map(result -> result.op().apiName()).toList());
        // Every stored unit of the steps is locked at once. A unit that a step creates needs no lock.
        assertEquals(List.of(List.of(hospital.value(), medicine.value(), surgery.value(), oldOffice.value())), locked);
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
        refItems.insertItem(new RefItem(itemId("tokyo"), RefKind.WORK_LOCATION, TestIds.anyRefItemCode("tokyo"),
                ItemNames.localizedEnglish("Tokyo"), 0, Map.of(), true));
        refItems.insertItem(new RefItem(itemId("cc"), RefKind.COST_CENTER, TestIds.anyRefItemCode("cc"),
                ItemNames.localizedEnglish("CC"), 0, Map.of(), true));
        OrgUnitId hospital = createUnit("Hospital", null);

        List<ReorganizationService.Result> results = applySteps(LocalDate.parse("2027-04-01"), List.of(
                new ReorganizationStep("change", null, hospital, null, versionOf(hospital), null, null, null,
                        "ja", LanguageTags.keysAsText(jaNames("Hospital")), null, "tokyo", null, null, null, null,
                        null),
                new ReorganizationStep("create", null, null, null, null, hospital, null, null, "ja",
                        LanguageTags.keysAsText(jaNames("Ward")), null, null, "cc", null, null, null, null)));

        LocationAndCost ward = results.get(1).unit().places();
        assertEquals(TestCodes.workLocationCode("tokyo"), results.getFirst().unit().places().workLocation());
        assertNull(ward.workLocation());
        assertEquals(TestCodes.costCenterCode("cc"), ward.costCenter());
        assertEquals(TestCodes.workLocationCode("tokyo"), ward.effectiveWorkLocation());
        assertNull(orgUnitReads.getOrgUnit(hospital, LocalDate.parse("2027-03-31")).places().effectiveWorkLocation());
    }

    @Test
    void aMergerAndASplitLinkTheOldUnitsToTheNewOnes() {
        OrgUnitId hospital = createUnit("Hospital", null);
        OrgUnitId a = createUnit("Ward A", hospital);
        OrgUnitId b = createUnit("Ward B", hospital);
        OrgUnitId c = createUnit("Ward C", hospital);
        OrgUnitId office = createUnit("Old Office", hospital);

        List<ReorganizationService.Result> results = applySteps(LocalDate.parse("2027-04-01"), List.of(
                createStep("ab", "Ward AB", hospital, null),
                succeedStep(a, null, List.of("ab")),
                succeedStep(b, null, List.of("ab")),
                createStep("c1", "Ward C1", hospital, null),
                createStep("c2", "Ward C2", hospital, null),
                succeedStep(c, null, List.of("c1", "c2")),
                // A unit can also follow one that exists already.
                succeedStep(office, List.of(hospital), null)));

        OrgUnitId ab = results.getFirst().unit().unit().id();
        OrgUnitId c1 = results.get(3).unit().unit().id();
        OrgUnitId c2 = results.get(4).unit().unit().id();
        assertEquals("Ward A", results.get(1).unit().version().names().primaryValue().name());
        assertEquals(List.of(ab), results.get(1).successions().successors().stream()
                .map(OrgUnitSuccession::successorId).toList());
        assertNull(results.getFirst().successions());
        assertEquals(List.of("Hospital", "Ward AB < Hospital", "Ward C1 < Hospital", "Ward C2 < Hospital"),
                treeOn(LocalDate.parse("2027-04-01")));
        assertEquals(Set.of(a, b), Set.copyOf(predecessorsOf(ab)));
        assertEquals(List.of(), successorsOf(ab));
        assertEquals(Set.of(c1, c2), Set.copyOf(successorsOf(c)));
        assertEquals(List.of(c), predecessorsOf(c2));
        assertEquals(List.of(office), predecessorsOf(hospital));
        assertEquals(LocalDate.of(2027, 4, 1), orgUnitReads.successionsOf(c).successors().getFirst().effectiveDate());
    }

    @Test
    void aSuccessionNeedsUnitsThatExistOnTheDate() {
        OrgUnitId a = createUnit("A", null);
        OrgUnitId child = createUnit("Child", a);
        OrgUnitId b = createUnit("B", null);
        OrgUnitId later = orgUnits.createOrgUnit(new NewOrgUnit(null, TestIds.languageOf("ja"), jaNames("Later"), null,
                null, LocalDate.parse("2028-04-01"), null, null, null, null)).unit().id();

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
                        List.of(new OrgUnitId("9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e")), null))).errorCode());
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
        OrgUnitId a = createUnit("A", null);

        applySteps(LocalDate.parse("2027-04-01"), List.of(createStep("b", "B", null, null), moveStep(null, "b", a,
                null),
                new ReorganizationStep("change", null, null, "b", null, null, null, null, "ja",
                LanguageTags.keysAsText(jaNames("B2")), null, null, null, null, null, null, null)));

        assertEquals(List.of("A", "B2 < A"), treeOn(LocalDate.parse("2027-04-01")));
    }

    @Test
    void aStepOfAStoredUnitNamesTheVersionThatTheCallerRead() {
        OrgUnitId a = createUnit("A", null);
        OrgUnitId b = createUnit("B", null);
        long current = orgUnitReads.versionOf(a);

        // Every step of one unit names the version of before the request.
        applySteps(LocalDate.parse("2027-04-01"), List.of(changeStep(a, "A2"), moveStep(a, null, b, null)));

        // The units are locked at once before the first check, and the new parent does not change.
        assertEquals(List.of(List.of(a.value())), locked);
        assertEquals(List.of("B", "A2 < B"), treeOn(LocalDate.parse("2027-04-01")));
        FuhitoException none = failureOf(LocalDate.parse("2028-04-01"), List.of(changeStep(b, "B2"),
                new ReorganizationStep("end", null, a, null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null)));
        assertEquals(FuhitoException.Reason.INVALID, none.failureReason());
        assertEquals("version.required", none.errorCode());
        assertEquals(Map.of("step", "1"), none.messageParams());
        FuhitoException old = failureOf(LocalDate.parse("2028-04-01"), List.of(new ReorganizationStep("end", null,
                a, null, current - 1, null, null, null, null, null, null, null, null, null, null, null,
                null)));
        assertEquals(FuhitoException.Reason.CONFLICT, old.failureReason());
        assertEquals(Map.of("version", Long.toString(current), "step", "0"), old.messageParams());
        // The check comes before every step, so the change of the first step was not written.
        assertEquals(List.of("B", "A2 < B"), treeOn(LocalDate.parse("2028-04-01")));
    }

    @Test
    void aFailureNamesTheStep() {
        OrgUnitId a = createUnit("A", null);
        OrgUnitId child = createUnit("Child", a);

        FuhitoException e = failureOf(LocalDate.parse("2027-04-01"), List.of(changeStep(child, "Child 2"), endStep(a)));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("org_unit.has_children", e.errorCode());
        assertEquals("1", e.messageParams().get("step"));
        assertEquals(a.value(), e.messageParams().get("id"));
    }

    @Test
    void anEmptyTextInAStepFailsBeforeAnyStepRuns() {
        OrgUnitId a = createUnit("A", null);
        OrgUnitId b = createUnit("B", null);

        FuhitoException e = failureOf(LocalDate.parse("2027-04-01"), List.of(changeStep(a, "A2"), changeStep(b, " ")));

        assertEquals("invalid.blank", e.errorCode());
        assertEquals(Map.of("field", "names.ja.name", "step", "1"), e.messageParams());
        assertEquals("A", orgUnitReads.getOrgUnit(a,
                LocalDate.parse("2027-04-01")).version().names().primaryValue().name());
    }

    @Test
    void aFieldThatTheOperationDoesNotReadFailsBeforeAnyStepRuns() {
        OrgUnitId a = createUnit("A", null);
        OrgUnitId b = createUnit("B", null);
        Long v = versionOf(b);
        List<OrgUnitId> successors = List.of(a);
        List<String> before = treeOn(LocalDate.parse("2027-04-01"));
        Map<String, ReorganizationStep> steps = Map.of(
                "create id", new ReorganizationStep("create", null, b, null, null, null, null, null, "ja",
                        LanguageTags.keysAsText(jaNames("C")), null, null, null, null, null, null, null),
                "create version", new ReorganizationStep("create", null, null, null, 1L, null, null, null, "ja",
                        LanguageTags.keysAsText(jaNames("C")), null, null, null, null, null, null, null),
                "change ref", new ReorganizationStep("change", "x", b, null, v, null, null, null, "ja",
                        LanguageTags.keysAsText(jaNames("B2")), null, null, null, null, null, null, null),
                "change parentId", new ReorganizationStep("change", null, b, null, v, a, null, null,
                        "ja", LanguageTags.keysAsText(jaNames("B2")), null, null, null, null, null, null, null),
                "move names", new ReorganizationStep("move", null, b, null, v, a, null, null, null,
                        LanguageTags.keysAsText(jaNames("B2")), null, null, null, null, null, null, null),
                "move displayOrder", new ReorganizationStep("move", null, b, null, v, a, null, null,
                        null, null, null, null, null, 1, null, null, null),
                "move version", new ReorganizationStep("move", null, null, "new", 1L, a, null, null, null,
                        null, null, null, null, null, null, null, null),
                "end successorIds", new ReorganizationStep("end", null, b, null, v, null, null, null, null,
                        null, null, null, null, null, null, successors, null),
                "succeed parentId", new ReorganizationStep("succeed", null, b, null, v, a, null,
                        null, null, null, null, null, null, null, null, successors, null),
                "succeed attributes", new ReorganizationStep("succeed", null, b, null, v, null, null, null,
                        null, null, null, null, null, null, Map.of("k", "v"), successors, null));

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
        OrgUnitId a = createUnit("A", null);
        OrgUnitId b = createUnit("B", null);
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
        OrgUnitId a = createUnit("A", null);

        assertEquals("invalid.required", failureOf(null, List.of(endStep(a))).errorCode());
        assertEquals("invalid.required", failureOf(LocalDate.parse("2027-04-01"), null).errorCode());
        FuhitoException empty = failureOf(LocalDate.parse("2027-04-01"), List.of());
        assertEquals("invalid.blank", empty.errorCode());
        assertEquals(Map.of("field", "steps"), empty.messageParams());
        assertNull(empty.messageParams().get("step"));

        FuhitoException noOp = failureOf(LocalDate.parse("2027-04-01"), List.of(new ReorganizationStep(null, null,
                a, null, null, null, null, null, "ja", LanguageTags.keysAsText(jaNames(null)), null, null, null, null,
                null, null,
                null)));
        assertEquals("invalid.required", noOp.errorCode());
        assertEquals(Map.of("field", "op", "step", "0"), noOp.messageParams());
        FuhitoException badOp = failureOf(LocalDate.parse("2027-04-01"), List.of(new ReorganizationStep("merge", null,
                a, null, null, null, null, null, "ja", LanguageTags.keysAsText(jaNames(null)), null, null, null, null,
                null, null,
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
        OrgUnitId a = createUnit("A", null);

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

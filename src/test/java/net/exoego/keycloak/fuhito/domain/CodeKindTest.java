package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CodeKindTest {

    private static final Map<CodeKind<?>, Class<?>> TYPES = Map.ofEntries(
            Map.entry(CodeKind.UNIT_TYPE, UnitTypeCode.class),
            Map.entry(CodeKind.JOB_TITLE, JobTitleCode.class),
            Map.entry(CodeKind.OCCUPATION, OccupationCode.class),
            Map.entry(CodeKind.EMPLOYMENT_TYPE, EmploymentTypeCode.class),
            Map.entry(CodeKind.GRADE, GradeCode.class),
            Map.entry(CodeKind.END_REASON, EndReasonCode.class),
            Map.entry(CodeKind.ASSIGNMENT_KIND, AssignmentKindCode.class),
            Map.entry(CodeKind.QUALIFICATION, QualificationKindCode.class),
            Map.entry(CodeKind.LEAVE_REASON, LeaveReasonCode.class),
            Map.entry(CodeKind.UNIT_ROLE, UnitRoleCode.class),
            Map.entry(CodeKind.WORK_LOCATION, WorkLocationCode.class),
            Map.entry(CodeKind.COST_CENTER, CostCenterCode.class),
            Map.entry(CodeKind.EXTERNAL_EMPLOYER, ExternalEmployerCode.class));

    private static final String ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @Test
    void eachKindMakesACodeOfItsOwnTypeThatKnowsTheKind() throws Exception {
        Set<RefKind> kinds = new HashSet<>();
        Set<Class<?>> types = new HashSet<>();
        for (Map.Entry<CodeKind<?>, Class<?>> entry : TYPES.entrySet()) {
            CodeKind<?> kind = entry.getKey();
            RefItemCode<?> code = kind.ofField("code", "c-1");
            kinds.add(kind.refKind());
            types.add(code.getClass());
            assertEquals(entry.getValue(), code.getClass(), kind.refKind().name());
            assertSame(kind, code.codeKind());
            assertSame(kind.refKind(), code.refKind());
            assertEquals("c-1", code.value());
            assertEquals("c-1", code.toString());
            assertEquals("\"c-1\"", new ObjectMapper().writeValueAsString(code));
            assertEquals(code, new ObjectMapper().readValue("\"c-1\"", code.getClass()));
            assertEquals(code, kind.codeOf(new RefItem(new RefItemId(ID), kind.refKind(), "c-1", null, 1, Map.of(),
                    true)));
            assertThrows(IllegalArgumentException.class, () -> kind.codeOf(kind.refKind().kindCode(), "a b"));
        }
        assertEquals(Set.of(RefKind.values()), kinds);
        assertEquals(new HashSet<>(Arrays.asList(RefItemCode.class.getPermittedSubclasses())), types);
    }

    @Test
    void aStoredItemOfAnotherKindGivesNoCode() {
        RefItem grade = new RefItem(new RefItemId(ID), RefKind.GRADE, "g1", null, 1, Map.of(), true);
        assertEquals(new GradeCode("g1"), CodeKind.GRADE.codeOf(grade));
        assertThrows(IllegalArgumentException.class, () -> CodeKind.LEAVE_REASON.codeOf(grade));
        assertNull(CodeKind.GRADE.codeOf(null));
    }

    @Test
    void aFieldGivesACodeOnlyInTheFormOfACode() {
        assertEquals("invalid.required",
                assertThrows(FuhitoException.class, () -> CodeKind.GRADE.ofField("grade", null)).errorCode());
        for (String text : new String[] {"a b", " g1", "x".repeat(65), "-g1"}) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> CodeKind.GRADE.ofOptionalField("grade", text));
            assertEquals("invalid.code", refused.errorCode(), text);
            assertEquals("grade", refused.messageParams().get("field"));
        }
        assertNull(CodeKind.GRADE.ofOptionalField("grade", null));
        assertThrows(IllegalArgumentException.class, () -> new GradeCode(null));
        assertEquals("g1", RefItemCode.textOf(new GradeCode("g1")));
        assertNull(RefItemCode.textOf(null));
    }
}

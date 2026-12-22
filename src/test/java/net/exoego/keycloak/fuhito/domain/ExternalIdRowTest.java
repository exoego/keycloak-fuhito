package net.exoego.keycloak.fuhito.domain;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ExternalIdRowTest {

    private static final PersonId PERSON = new PersonId("6f1d2c3b-4a5e-4f60-8172-839405a6b7c8");

    private static ExternalIdRow idFrom(String source) {
        ExternalIdRowId id = new ExternalIdRowId(
                UUID.nameUUIDFromBytes(("row-" + source).getBytes(StandardCharsets.UTF_8)).toString());
        return new ExternalIdRow(id, PERSON, new SourceSystem(source),
                new ExternalId("ID-" + source), 1);
    }

    private static List<String> sourcesOf(List<ExternalIdRow> ids) {
        return ids.stream().map(id -> id.source().value()).toList();
    }

    @Test
    void putsTheIdOfTheSystemThatMadeTheResourceFirstAndTheOthersBySystem() {
        List<ExternalIdRow> ids = List.of(idFrom("time"), idFrom("payroll"), idFrom("hr"), idFrom("budget"));

        assertEquals(List.of("payroll", "budget", "hr", "time"),
                sourcesOf(ExternalIdRow.originFirst(ids, new SourceSystem("payroll"))));
        // A resource that names no system, or a system with no ID left, has its IDs by system only.
        assertEquals(List.of("budget", "hr", "payroll", "time"), sourcesOf(ExternalIdRow.originFirst(ids, null)));
        assertEquals(List.of("budget", "hr", "payroll", "time"),
                sourcesOf(ExternalIdRow.originFirst(ids, new SourceSystem("ledger"))));
        assertEquals(List.of(), ExternalIdRow.originFirst(List.of(), new SourceSystem("hr")));
    }

    @Test
    void aRequestNamesAKindOfResourceByItsName() {
        assertEquals(ExternalIdRow.ResourceKind.ORG_UNIT,
                ExternalIdRow.ResourceKind.ofField("resourceType", "ORG_UNIT"));
        assertEquals("invalid.choice", assertThrows(FuhitoException.class,
                () -> ExternalIdRow.ResourceKind.ofField("resourceType", "ROOM")).errorCode());
        assertEquals("invalid.required", assertThrows(FuhitoException.class,
                () -> ExternalIdRow.ResourceKind.ofField("resourceType", null)).errorCode());
    }
}

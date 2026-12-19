package net.exoego.keycloak.fuhito.domain;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExternalIdTest {

    private static final PersonId PERSON = new PersonId("6f1d2c3b-4a5e-4f60-8172-839405a6b7c8");

    private static ExternalId idFrom(String source) {
        ExternalIdRowId id = new ExternalIdRowId(
                UUID.nameUUIDFromBytes(("row-" + source).getBytes(StandardCharsets.UTF_8)).toString());
        return new ExternalId(id, ExternalId.ResourceKind.PERSON, PERSON, source, "ID-" + source, 1);
    }

    private static List<String> sourcesOf(List<ExternalId> ids) {
        return ids.stream().map(ExternalId::source).toList();
    }

    @Test
    void putsTheIdOfTheSystemThatMadeTheResourceFirstAndTheOthersBySystem() {
        List<ExternalId> ids = List.of(idFrom("time"), idFrom("payroll"), idFrom("hr"), idFrom("budget"));

        assertEquals(List.of("payroll", "budget", "hr", "time"), sourcesOf(ExternalId.originFirst(ids, "payroll")));
        // A resource that names no system, or a system with no ID left, has its IDs by system only.
        assertEquals(List.of("budget", "hr", "payroll", "time"), sourcesOf(ExternalId.originFirst(ids, null)));
        assertEquals(List.of("budget", "hr", "payroll", "time"), sourcesOf(ExternalId.originFirst(ids, "ledger")));
        assertEquals(List.of(), ExternalId.originFirst(List.of(), "hr"));
    }
}

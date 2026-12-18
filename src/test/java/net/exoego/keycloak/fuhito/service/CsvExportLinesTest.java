package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CsvExportLinesTest {

    private static final OrgUnitName NAME = new OrgUnitName("病棟", null, null);

    @Test
    void aRowNeedsNoColumnsForThePrimaryLanguage() {
        assertDoesNotThrow(() -> CsvExportLines.requireInHeader(unitId("u-1"),
                new Localized<>("ja", Map.of("ja", NAME, "en", NAME)), Set.of("en")));
        assertDoesNotThrow(() -> CsvExportLines.requireInHeader(unitId("u-1"),
                new Localized<>("en", Map.of("en", NAME)), Set.of()));
    }

    @Test
    void aNameInALanguageThatTheHeaderLacksStopsTheExport() {
        FuhitoException error = assertThrows(FuhitoException.class, () -> CsvExportLines.requireInHeader(unitId("u-1"),
                new Localized<>("ja", Map.of("ja", NAME, "ko", NAME)), Set.of("en")));
        assertEquals(FuhitoException.Reason.CONFLICT, error.failureReason());
        assertEquals("csv.export_changed", error.errorCode());
        assertEquals(Map.of("id", unitId("u-1").value(), "language", "ko"), error.messageParams());
    }
}

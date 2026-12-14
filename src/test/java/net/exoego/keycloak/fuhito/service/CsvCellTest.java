package net.exoego.keycloak.fuhito.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CsvCellTest {

    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+1", "-A1", "@SUM(A1)", "\tx", "\rx", "'x", "''", "#CLEAR", "-", "-1e3", "-1."})
    void aTextThatASpreadsheetOrTheImportWouldChangeGetsTheMarkAndLoadsAgain(String text) {
        assertEquals("'" + text, CsvCell.toCellText(text));
        assertEquals(text, CsvCell.fromCellText(CsvCell.toCellText(text)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "x", "a=b", "x'", "-5", "-80.5", "#CLEARED", "2026-04-01", " =x"})
    void anyOtherTextIsWrittenAsItIs(String text) {
        assertEquals(text, CsvCell.toCellText(text));
        assertEquals(text, CsvCell.fromCellText(text));
    }

    @Test
    void onlyTheFirstMarkIsTakenAway() {
        assertEquals("'x", CsvCell.fromCellText("''x"));
        assertEquals("", CsvCell.fromCellText("'"));
    }
}

package net.exoego.keycloak.fuhito.domain;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CsvTest {

    private static List<List<String>> rowCells(String text) {
        return Csv.parseRows(text).stream().map(Csv.Row::cells).toList();
    }

    private static List<Integer> rowLines(String text) {
        return Csv.parseRows(text).stream().map(Csv.Row::line).toList();
    }

    @Test
    void readsPlainRows() {
        assertEquals(List.of(List.of("a", "b", "c"), List.of("1", "", "3")), rowCells("a,b,c\n1,,3\n"));
        assertEquals(List.of(List.of("a", "b"), List.of("1", "2")), rowCells("a,b\r\n1,2"));
        assertEquals(List.of(List.of("a"), List.of("1")), rowCells("a\r1\r"));
    }

    @Test
    void leavesOutTheByteOrderMarkAndRowsWithNoContent() {
        assertEquals(List.of(List.of("名称", "コード"), List.of("内科", "naika")),
                rowCells("﻿名称,コード\n\n,\n内科,naika\n\n"));
        assertEquals(List.of(1, 4), rowLines("﻿名称,コード\n\n,\n内科,naika\n\n"));
        assertEquals(List.of(), rowCells(""));
        assertEquals(List.of(), rowCells("﻿"));
    }

    @Test
    void aCellKeepsTheSpacesAroundIt() {
        assertEquals(List.of(List.of(" a ", "\tb"), List.of(" ", "　")), rowCells(" a ,\tb\n ,　\n"));
        assertEquals(List.of(2), rowLines("\n , \n"));
    }

    @Test
    void readsQuotedCells() {
        assertEquals(List.of(List.of("a,b", "say \"hi\"", "")), rowCells("\"a,b\",\"say \"\"hi\"\"\",\"\""));
        assertEquals(List.of(List.of("two\nlines", "x"), List.of("next", "y")), rowCells("\"two\nlines\",x\nnext,y"));
        assertEquals(List.of(1, 3), rowLines("\"two\nlines\",x\nnext,y"));
        assertEquals(List.of(List.of("a\r\nb")), rowCells("\"a\r\nb\""));
    }

    @Test
    void aQuoteInsideAPlainCellIsKept() {
        assertEquals(List.of(List.of("5\" disk", "x")), rowCells("5\" disk,x"));
        assertEquals(List.of(List.of("quoted then more", "x")), rowCells("\"quoted\" then more,x"));
    }

    @Test
    void rejectsAQuoteWithNoEnd() {
        FuhitoException e = assertThrows(FuhitoException.class, () -> Csv.parseRows("a,b\n\"open,1\n2,3"));

        assertEquals(FuhitoException.Reason.INVALID, e.failureReason());
        assertEquals("csv.open_quote", e.errorCode());
        assertEquals(Map.of("line", "2"), e.messageParams());
    }
}

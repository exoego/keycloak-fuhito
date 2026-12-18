package net.exoego.keycloak.fuhito.service;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.Csv;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

/**
 * Reads an uploaded CSV file of org units: the bytes as text, then the text as rows.
 */
@State(Scope.Benchmark)
public class CsvBenchmark {

    private static final int UNITS = 5_000;

    private byte[] utf8File;
    private byte[] shiftJisFile;
    private String text;

    @Setup
    public void setUp() {
        text = ImportFiles.orgUnitFile(UNITS, "2026");
        utf8File = text.getBytes(StandardCharsets.UTF_8);
        shiftJisFile = text.substring(1).getBytes(Charset.forName("Shift_JIS"));
    }

    @Benchmark
    public String decodeUtf8() {
        return CsvFile.decodeFile(utf8File, null);
    }

    @Benchmark
    public String decodeShiftJis() {
        return CsvFile.decodeFile(shiftJisFile, "Shift_JIS");
    }

    @Benchmark
    public List<Csv.Row> parseRows() {
        return Csv.parseRows(text);
    }
}

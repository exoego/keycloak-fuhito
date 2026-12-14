package net.exoego.keycloak.fuhito.rest;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import jakarta.ws.rs.core.StreamingOutput;
import net.exoego.keycloak.fuhito.service.CsvExportService;

/**
 * The body of a CSV export. It writes the rows while it reads them in pages, so a large list is never in memory as a
 * whole. A failure after the first bytes went out cannot change the status any more. It ends the response early, and
 * the client sees a response that is not complete.
 */
final class CsvBody implements StreamingOutput {

    private final RequestContext context;
    private final CsvExportService.Rows rows;

    CsvBody(RequestContext context, CsvExportService.Rows rows) {
        this.context = context;
        this.rows = rows;
    }

    @Override
    public void write(OutputStream output) throws IOException {
        Writer csv = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        Calls.runOperation(context, () -> {
            rows.writeTo(part -> {
                try {
                    csv.write(part);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            return null;
        });
        csv.flush();
    }
}

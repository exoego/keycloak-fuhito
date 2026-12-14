package net.exoego.keycloak.fuhito.rest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CsvBodyTest {

    // What the request context ends the request with.
    private static final class Failed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient Response response;

        Failed(Response response) {
            this.response = response;
        }
    }

    private static final RequestContext CONTEXT = (RequestContext) Proxy.newProxyInstance(
            CsvBodyTest.class.getClassLoader(), new Class<?>[] {RequestContext.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "pathParts" -> List.of();
                case "messageLocale" -> Locale.ENGLISH;
                case "flushChanges" -> null;
                case "failureWith" -> new Failed((Response) args[0]);
                default -> throw new UnsupportedOperationException(method.getName());
            });

    @Test
    void writesThePartsInUtf8InTheirOrder() throws IOException {
        ByteArrayOutputStream written = new ByteArrayOutputStream();

        new CsvBody(CONTEXT, csv -> {
            csv.accept("﻿");
            csv.accept("id,名前\r\n");
            csv.accept("1,😀\r\n");
        }).write(written);

        assertEquals("﻿id,名前\r\n1,😀\r\n", written.toString(StandardCharsets.UTF_8));
    }

    @Test
    void aReadThatFailsEndsTheBodyWithTheErrorOfTheRequest() {
        CsvBody body = new CsvBody(CONTEXT, csv -> {
            csv.accept("id\r\n");
            throw FuhitoException.dataConflict("structure.days_ahead_invalid", Map.of());
        });

        Failed failed = assertThrows(Failed.class, () -> body.write(new ByteArrayOutputStream()));

        assertEquals(409, failed.response.getStatus());
    }

    @Test
    void aClientThatWentAwayEndsTheRead() {
        IOException gone = new IOException("Broken pipe");
        OutputStream closed = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw gone;
            }
        };
        // More than the writer keeps, so the write to the client happens inside the read.
        String page = "x".repeat(100_000);

        UncheckedIOException stopped = assertThrows(UncheckedIOException.class,
                () -> new CsvBody(CONTEXT, csv -> csv.accept(page)).write(closed));

        assertSame(gone, stopped.getCause());
    }
}

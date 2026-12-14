package net.exoego.keycloak.fuhito.rest;

import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Messages;
import net.exoego.keycloak.fuhito.service.EmptyValues;

/**
 * Runs an operation and turns its failure into an error response.
 */
final class Calls {

    private record Missing(String code, String param) {
    }

    // The error of an ID that names no resource, by the first part of the path.
    private static final Map<String, Missing> MISSING = Map.ofEntries(
            Map.entry("assignments", new Missing("assignment.not_found", "id")),
            Map.entry("attribute-definitions", new Missing("attribute.not_found", "id")),
            Map.entry("change-orders", new Missing("change_order.not_found", "id")),
            Map.entry("employments", new Missing("employment.not_found", "id")),
            Map.entry("periods-of-service", new Missing("period_of_service.not_found", "id")),
            Map.entry("hierarchies", new Missing("hierarchy.not_found", "id")),
            Map.entry("org-units", new Missing("org_unit.not_found", "id")),
            Map.entry("people", new Missing("person.not_found", "id")),
            Map.entry("qualifications", new Missing("qualification.not_found", "id")),
            Map.entry("ref-items", new Missing("ref_item.not_found", "id")),
            Map.entry("ref-kinds", new Missing("ref_kind.not_found", "code")),
            Map.entry("reporting-lines", new Missing("reporting_line.not_found", "id")),
            Map.entry("unit-roles", new Missing("unit_role.not_found", "id")),
            Map.entry("users", new Missing("user.not_found", "userId")));

    // The names of the rules in changelog.xml.
    private static final Pattern RULE = Pattern.compile("\\b(?:PK|UK|EX|FK|CK)_FUHITO_\\w+",
            Pattern.CASE_INSENSITIVE);

    private static final String CODE_RULE = "EX_FUHITO_ORG_UNIT_VERSION_CODE";

    private static final Set<String> STAFF_NUMBER_RULES = Set.of("UK_FUHITO_EMPLOYMENT_STAFF_NUMBER",
            "UK_FUHITO_EMPLOYMENT_EXTERNAL_STAFF_NUMBER");

    private Calls() {
    }

    static <T> T runOperation(RequestContext context, Supplier<T> operation) {
        return runOperation(context, null, operation);
    }

    /**
     * Runs an operation and turns its failure into an error response. A statement that PostgreSQL stopped fails as
     * {@link StoppedStatement} says. With a code, a rule of the database that the operation breaks, such as a unique
     * key, fails with 409 and that code in place of {@code write.aborted}, with the name of the rule in
     * {@code constraint}.
     *
     * @param <T> the type of the result
     * @param context the request
     * @param ruleCode the code of the error of a broken rule of the database, or null for {@code write.aborted}
     * @param operation the operation
     * @return the result
     */
    static <T> T runOperation(RequestContext context, String ruleCode, Supplier<T> operation) {
        try {
            requireStorableId(context);
            T result = operation.get();
            context.flushChanges();
            return result;
        } catch (FuhitoException e) {
            throw failureOf(context, e);
        } catch (RuntimeException e) {
            if (anotherWriteCameFirst(e)) {
                throw failureOf(context, FuhitoException.dataConflict("version.conflict", Map.of()).causedBy(e));
            }
            Optional<String> rule = ruleCode == null ? Optional.empty() : brokenRule(e);
            if (rule.isPresent()) {
                throw failureOf(context, FuhitoException.dataConflict(ruleCode, Map.of("constraint", rule.get()))
                        .causedBy(e));
            }
            throw StoppedStatement.findInCauses(e).map(context::failureWith).orElse(e);
        }
    }

    /**
     * Runs a write of org units inside {@link #runOperation(RequestContext, Supplier)}. The write checks that a code is
     * free before it stores it. So only another write at the same moment can break the rule of the database, and that
     * fails as the check does.
     *
     * @param <T> the type of the result
     * @param context the request
     * @param code the code that the write stores, or null when the request does not name it. The write then fails
     *        as every other broken rule does.
     * @param write the write
     * @return the result
     * @throws FuhitoException with {@code org_unit.code_taken}
     */
    static <T> T codeFree(RequestContext context, String code, Supplier<T> write) {
        try {
            T result = write.get();
            context.flushChanges();
            return result;
        } catch (RuntimeException e) {
            if (code == null || brokenRule(e).filter(CODE_RULE::equals).isEmpty()) {
                throw e;
            }
            throw FuhitoException.dataConflict("org_unit.code_taken", Map.of("code", code)).causedBy(e);
        }
    }

    /**
     * Runs a write that may start an employment with a staff number, inside
     * {@link #runOperation(RequestContext, Supplier)}. The write checks that no other person has the number at the
     * employer before it stores it. So only another write at the same moment can break the unique index, and that
     * fails as the check does.
     *
     * @param <T> the type of the result
     * @param context the request
     * @param staffNumber the staff number that the request gives, or null. The write then fails as every other
     *        broken rule does.
     * @param write the write
     * @return the result
     * @throws FuhitoException with {@code employment.staff_number_taken}
     */
    static <T> T staffNumberFree(RequestContext context, String staffNumber, Supplier<T> write) {
        try {
            T result = write.get();
            context.flushChanges();
            return result;
        } catch (RuntimeException e) {
            if (staffNumber == null || brokenRule(e).filter(STAFF_NUMBER_RULES::contains).isEmpty()) {
                throw e;
            }
            throw FuhitoException.dataConflict("employment.staff_number_taken", Map.of("staffNumber", staffNumber))
                    .causedBy(e);
        }
    }

    // Every database gives a broken rule an SQL state of class 23, and names the rule in the message. A batch names
    // it in the next error, after the values of the batch.
    private static Optional<String> brokenRule(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().startsWith(StoppedStatement.BROKEN_RULE)) {
                Matcher name = RULE.matcher(String.valueOf(
                        Objects.requireNonNullElse(sql.getNextException(), sql).getMessage()));
                return Optional.of(name.find() ? name.group().toUpperCase(Locale.ROOT) : "");
            }
        }
        return Optional.empty();
    }

    /**
     * Tells whether a resource can have the ID that the path names. PostgreSQL cannot hold NUL in a text, and fails a
     * query that has it. So a read before {@link #runOperation(RequestContext, Supplier)} checks this first.
     *
     * @param context the request
     * @return false when the ID has NUL
     */
    static boolean storableId(RequestContext context) {
        List<String> parts = context.pathParts();
        return parts.size() < 2 || parts.get(1).indexOf('\0') < 0;
    }

    private static void requireStorableId(RequestContext context) {
        List<String> parts = context.pathParts();
        Missing missing = parts.size() > 1 ? MISSING.get(parts.getFirst()) : null;
        if (missing != null && !storableId(context)) {
            throw FuhitoException.notFound(missing.code(), Map.of(missing.param(), parts.get(1)));
        }
    }

    // Another write changed a row with a version after this one read it. Keycloak wraps the error of JPA.
    private static boolean anotherWriteCameFirst(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof OptimisticLockException) {
                return true;
            }
        }
        return false;
    }

    private static RuntimeException failureOf(RequestContext context, FuhitoException e) {
        var body = new ErrorRepresentation(e.errorCode(), e.messageParams(),
                Messages.errorMessage(e.errorCode(), e.messageParams(), context.messageLocale()));
        return context.failureWith(Response.status(statusOf(e.failureReason()))
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(body)
                .build());
    }

    /**
     * Requires the body of a write, with no empty text, no empty list, and no text that cannot be stored in any of
     * its values.
     *
     * @param <B> the type of the body
     * @param body the body
     * @return the body
     * @throws FuhitoException when the body is missing, a text in it is empty, only spaces, or cannot be stored, or
     *         a list in it is empty
     */
    static <B extends Record> B checkedBody(B body) {
        return EmptyValues.withoutEmptyValues(Checks.requiredValue("body", body));
    }

    /**
     * Runs a write of one stored resource. It goes on only when the resource still has the version that the body
     * names.
     *
     * @param <T> the type of the response
     * @param <B> the type of the body
     * @param context the request
     * @param body the body of the request, with the version that the caller read
     * @param current reads the version of the resource that the path names
     * @param operation the write
     * @return the response
     */
    static <T, B extends Record & Versioned> T runGuarded(RequestContext context, B body, LongSupplier current,
            Supplier<T> operation) {
        return runGuarded(context, body, current, Map::of, operation);
    }

    /**
     * Runs a write of one stored resource that also changes other stored resources. It locks them all together
     * with the resource of the path, before it reads any of them. It goes on only when the resource of the path
     * still has the version that the body names.
     *
     * @param <T> the type of the response
     * @param <B> the type of the body
     * @param context the request
     * @param body the body of the request, with the version that the caller read
     * @param current reads the version of the resource that the path names
     * @param others finds the other resources that the write changes, by the first part of their path
     * @param operation the write
     * @return the response
     */
    static <T, B extends Record & Versioned> T runGuarded(RequestContext context, B body, LongSupplier current,
            Supplier<? extends Map<String, ? extends Collection<String>>> others, Supplier<T> operation) {
        return runOperation(context, () -> {
            checkedBody(body);
            requireTarget(context, body.version(), current, others);
            return operation.get();
        });
    }

    /**
     * Runs a write of one stored resource that has no body, such as a {@code DELETE}. It goes on only when the
     * resource still has the version that the query names.
     *
     * @param <T> the type of the response
     * @param context the request
     * @param version the version that the caller read, or null when the query has none
     * @param current reads the version of the resource that the path names
     * @param operation the write
     * @return the response
     */
    static <T> T runGuarded(RequestContext context, Long version, LongSupplier current, Supplier<T> operation) {
        return runGuarded(context, version, current, Map::of, operation);
    }

    /**
     * Runs a write with no body of one stored resource that also changes other stored resources, as
     * {@link #runGuarded(RequestContext, Record, LongSupplier, Supplier, Supplier)} does for a write with a body.
     *
     * @param <T> the type of the response
     * @param context the request
     * @param version the version that the caller read, or null when the query has none
     * @param current reads the version of the resource that the path names
     * @param others finds the other resources that the write changes, by the first part of their path
     * @param operation the write
     * @return the response
     */
    static <T> T runGuarded(RequestContext context, Long version, LongSupplier current,
            Supplier<? extends Map<String, ? extends Collection<String>>> others, Supplier<T> operation) {
        return runOperation(context, () -> {
            requireTarget(context, version, current, others);
            return operation.get();
        });
    }

    private static void requireTarget(RequestContext context, Long version, LongSupplier current,
            Supplier<? extends Map<String, ? extends Collection<String>>> others) {
        // A second write with the same version waits here, and then reads the version that the first one wrote.
        context.lockTarget(others.get());
        Checks.currentVersion(version, current.getAsLong());
    }

    private static int statusOf(FuhitoException.Reason reason) {
        return switch (reason) {
            case INVALID -> Response.Status.BAD_REQUEST.getStatusCode();
            case NOT_FOUND -> Response.Status.NOT_FOUND.getStatusCode();
            case CONFLICT -> Response.Status.CONFLICT.getStatusCode();
            case FORBIDDEN -> Response.Status.FORBIDDEN.getStatusCode();
            case GONE -> Response.Status.GONE.getStatusCode();
        };
    }
}

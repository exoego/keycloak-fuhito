package net.exoego.keycloak.fuhito.domain;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A request that cannot be done, with a stable code that clients can rely on.
 */
public class FuhitoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * The broad reason, which decides the HTTP status.
     */
    public enum Reason {
        /** The request has a bad value. */
        INVALID,
        /** The target does not exist. */
        NOT_FOUND,
        /** The request conflicts with existing data. */
        CONFLICT,
        /** The caller may not read the target. */
        FORBIDDEN,
        /** The target is no longer kept. */
        GONE
    }

    /**
     * The broad reason.
     */
    private final Reason reason;

    /**
     * The stable error code.
     */
    private final String code;

    private final transient Map<String, String> params;

    /**
     * Creates the exception.
     *
     * @param reason the broad reason
     * @param code the stable error code, which is also the key of the message
     * @param params the values that the message refers to, each a text or an ID
     * @throws IllegalArgumentException when a value is neither
     */
    public FuhitoException(Reason reason, String code, Map<String, ?> params) {
        super(code + " " + params);
        this.reason = reason;
        this.code = code;
        this.params = textsOf(params);
    }

    private static Map<String, String> textsOf(Map<String, ?> params) {
        Map<String, String> texts = new HashMap<>();
        params.forEach((name, value) -> texts.put(name, switch (value) {
            case String text -> text;
            case ExtensionId id -> id.value();
            case KeycloakId id -> id.value();
            case SourceSystem system -> system.value();
            case ExternalId id -> id.value();
            case RefItemCode<?> code -> code.value();
            case StaffNumber number -> number.value();
            case OrgUnitCode code -> code.value();
            case HierarchyCode code -> code.value();
            case RefKindCode code -> code.value();
            case AnyRefItemCode code -> code.value();
            case Locale language -> language.toLanguageTag();
            default -> throw new IllegalArgumentException("Not a text or an ID: " + name);
        }));
        return Map.copyOf(texts);
    }

    /**
     * Records what led to this exception, so that a log can show it. A response never shows it.
     *
     * @param cause the exception that was caught
     * @return this exception
     */
    public FuhitoException causedBy(Throwable cause) {
        initCause(cause);
        return this;
    }

    /**
     * Creates an exception for a bad value.
     *
     * @param code the stable error code
     * @param params the values that the message refers to, each a text or an ID
     * @return the exception
     */
    public static FuhitoException invalidValue(String code, Map<String, ?> params) {
        return new FuhitoException(Reason.INVALID, code, params);
    }

    /**
     * Creates an exception for a missing target.
     *
     * @param code the stable error code
     * @param params the values that the message refers to, each a text or an ID
     * @return the exception
     */
    public static FuhitoException notFound(String code, Map<String, ?> params) {
        return new FuhitoException(Reason.NOT_FOUND, code, params);
    }

    /**
     * Creates an exception for a conflict with existing data.
     *
     * @param code the stable error code
     * @param params the values that the message refers to, each a text or an ID
     * @return the exception
     */
    public static FuhitoException dataConflict(String code, Map<String, ?> params) {
        return new FuhitoException(Reason.CONFLICT, code, params);
    }

    /**
     * Creates an exception for a target that the caller may not read.
     *
     * @param code the stable error code
     * @param params the values that the message refers to, each a text or an ID
     * @return the exception
     */
    public static FuhitoException forbiddenTarget(String code, Map<String, ?> params) {
        return new FuhitoException(Reason.FORBIDDEN, code, params);
    }

    /**
     * Creates an exception for a target that is no longer kept.
     *
     * @param code the stable error code
     * @param params the values that the message refers to, each a text or an ID
     * @return the exception
     */
    public static FuhitoException goneTarget(String code, Map<String, ?> params) {
        return new FuhitoException(Reason.GONE, code, params);
    }

    /**
     * Returns the broad reason.
     *
     * @return the reason
     */
    public Reason failureReason() {
        return reason;
    }

    /**
     * Returns the stable error code.
     *
     * @return the code
     */
    public String errorCode() {
        return code;
    }

    /**
     * Returns the values that the message refers to.
     *
     * @return the values by name
     */
    public Map<String, String> messageParams() {
        return params;
    }
}

package net.exoego.keycloak.fuhito.domain;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The definition of one free attribute of one kind of resource in a realm.
 *
 * @param id the ID
 * @param target the kind of resource that has the attribute
 * @param name the name of the attribute in {@code attributes}
 * @param type the type of the value
 * @param refKind the code of the kind of reference data for the type {@code REF_ITEM}, fixed or of the realm, or
 *        null
 * @param multiple true when the value is a list, each of whose elements has the type
 * @param required true when every write of the resource must give a value, and a list at least one element
 * @param version the number that each write of the resource counts up. A new resource has 1.
 */
public record AttributeDefinition(AttributeDefinitionId id, Target target, String name, Type type, RefKindCode refKind,
        boolean multiple, boolean required, long version) {

    /**
     * The kinds of resources that have free attributes.
     */
    @Schema(name = "AttributeTarget")
    public enum Target {
        /** The details of an org unit. */
        ORG_UNIT,
        /** A person. */
        PERSON,
        /** The terms of a period of service. */
        PERIOD_OF_SERVICE_TERMS,
        /** The details of an assignment. */
        ASSIGNMENT,
        /** A qualification. */
        QUALIFICATION,
        /** A reference item. */
        REF_ITEM
    }

    /**
     * The types of values.
     */
    public enum Type {
        /** A text. */
        STRING,
        /** A number. */
        NUMBER,
        /** True or false. */
        BOOLEAN,
        /** A date as {@code YYYY-MM-DD}. */
        DATE,
        /** The code of a reference item of one kind. */
        REF_ITEM
    }

    /**
     * Reads the kind of resource that a request names.
     *
     * @param text the name of the kind, or null
     * @return the kind, or null when there is no text
     * @throws FuhitoException when the text is no kind
     */
    public static Target targetOf(String text) {
        return Checks.optionalEnum("target", Target.class, text, null);
    }

    /**
     * Reads the type of value that a request names.
     *
     * @param text the name of the type, or null
     * @return the type, or null when there is no text
     * @throws FuhitoException when the text is no type
     */
    public static Type typeOf(String text) {
        return Checks.optionalEnum("type", Type.class, text, null);
    }
}

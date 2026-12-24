package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.RefKindCode;

/**
 * The values of a request to define an attribute. They are not checked yet.
 *
 * @param target the kind of resource
 * @param name the name of the attribute
 * @param type the type of the value
 * @param refKind the kind of reference data for the type {@code REF_ITEM}, or null
 * @param multiple true when the value is a list, or null for false
 * @param required true when every write must give a value, or null for false
 * @param fillValue the value for the rows with no value, or null
 */
public record NewAttributeDefinition(AttributeDefinition.Target target, String name, AttributeDefinition.Type type,
        RefKindCode refKind, Boolean multiple, Boolean required, Object fillValue) {

    /**
     * An optional attribute with one value.
     *
     * @param target the kind of resource
     * @param name the name of the attribute
     * @param type the type of the value
     * @return the request
     */
    public static NewAttributeDefinition ofTarget(AttributeDefinition.Target target, String name,
            AttributeDefinition.Type type) {
        return new NewAttributeDefinition(target, name, type, null, null, null, null);
    }

    public NewAttributeDefinition withRefKind(RefKindCode value) {
        return new NewAttributeDefinition(target, name, type, value, multiple, required, fillValue);
    }

    public NewAttributeDefinition withMultiple(Boolean value) {
        return new NewAttributeDefinition(target, name, type, refKind, value, required, fillValue);
    }

    public NewAttributeDefinition withRequired(Boolean value) {
        return new NewAttributeDefinition(target, name, type, refKind, multiple, value, fillValue);
    }

    public NewAttributeDefinition withFillValue(Object value) {
        return new NewAttributeDefinition(target, name, type, refKind, multiple, required, value);
    }
}

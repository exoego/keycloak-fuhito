package net.exoego.keycloak.fuhito.domain;

/**
 * What a write did to one resource.
 *
 * @param resourceType the type of the written resource
 * @param resourceId the ID of the written resource
 * @param operation what the write did to the resource
 * @param resourcePath the path of the request below the realm
 */
public record ResourceChange(ResourceType resourceType, String resourceId, ChangeLogEntry.Change operation,
        String resourcePath) {
}

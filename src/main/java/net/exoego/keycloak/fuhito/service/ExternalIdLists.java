package net.exoego.keycloak.fuhito.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * The IDs that systems have for many resources of one kind, read at once.
 */
public final class ExternalIdLists {

    /**
     * The lists of resources that have no IDs.
     */
    public static final ExternalIdLists NONE = new ExternalIdLists(List.of());

    private final Map<ResourceId<?>, List<ExternalIdRow>> byResource;

    ExternalIdLists(Collection<ExternalIdRow> rows) {
        this.byResource = rows.stream().collect(Collectors.groupingBy(ExternalIdRow::resourceId));
    }

    /**
     * Returns the IDs of one resource. The ID of the system that made it comes first, then the others by system.
     *
     * @param resourceId the ID of the resource
     * @param origin the name of the system that made the resource, or null
     * @return the IDs, which are empty for a resource that was not read
     */
    public List<ExternalIdRow> ofResource(ResourceId<?> resourceId, SourceSystem origin) {
        return ExternalIdRow.originFirst(byResource.getOrDefault(resourceId, List.of()), origin);
    }

    /**
     * Returns the ID that one system has for a resource.
     *
     * @param resourceId the ID of the resource
     * @param source the name of the system, or null
     * @return the ID, or null when the system has none for the resource
     */
    public ExternalId externalIdOf(ResourceId<?> resourceId, SourceSystem source) {
        return byResource.getOrDefault(resourceId, List.of()).stream()
                .filter(row -> row.source().equals(source))
                .map(ExternalIdRow::externalId)
                .findFirst()
                .orElse(null);
    }
}

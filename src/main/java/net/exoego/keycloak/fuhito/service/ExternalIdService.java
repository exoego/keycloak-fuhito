package net.exoego.keycloak.fuhito.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.TextChecks;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;

/**
 * Operations on the IDs that systems have for the resources of one realm.
 */
public class ExternalIdService {

    private static final int MAX_EXTERNAL_ID_LENGTH = 255;

    /**
     * One ID of one resource in one system.
     *
     * @param kind the kind of resource
     * @param resourceId the ID of the resource
     * @param source the name of the system
     * @param externalId the ID in that system
     * @param own true when the system made the resource
     * @param rowId the ID of the stored row
     * @param version the number that each write of the stored row counts up
     */
    public record View(ExternalIdRow.ResourceKind kind, ExtensionId resourceId, SourceSystem source, String externalId,
            boolean own, ExternalIdRowId rowId, long version) {
    }

    /**
     * An ID that a put stored.
     *
     * @param view the stored ID
     * @param created true when the resource had no ID of the system before
     */
    public record Put(View view, boolean created) {
    }

    private final ExternalIdStore store;
    private final Guards guards;

    /**
     * Creates the service.
     *
     * @param store the storage of the realm
     * @param sources tells whether the caller may write for a system
     */
    public ExternalIdService(ExternalIdStore store, SourceAccess sources) {
        this(store, Guards.NONE.withCaller(sources));
    }

    /**
     * Creates the service with the checks of a caller.
     *
     * @param store the storage of the IDs of the realm
     * @param guards the checks of a write
     */
    public ExternalIdService(ExternalIdStore store, Guards guards) {
        this.store = store;
        this.guards = guards;
    }

    /**
     * Stores the ID of one system for a resource, or replaces the one it has.
     *
     * @param kind the kind of resource as text
     * @param resourceId the ID of the resource
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the stored ID, and whether it is new
     * @throws FuhitoException when a value is bad, the resource does not exist, or the ID names another resource
     */
    public Put putExternalId(String kind, ResourceId resourceId, SourceSystem source, String externalId) {
        return putOfKind(IdKind.ofResourceKind(parseKind(kind)), resourceId, source, externalId);
    }

    private <T extends ExtensionId> Put putOfKind(IdKind<T> kind, ResourceId resourceId, SourceSystem source,
            String externalId) {
        T id = kind.idOf(Checks.requiredValue("resourceId", resourceId).value());
        ExternalIdRow.Origin origin = originOf(kind.resourceKind(), id);
        ExternalIdWrites<T> writes = new ExternalIdWrites<>(store, kind, guards);
        ExternalIdRow.Pair pair = writes.checkPair(id, Checks.requiredValue("source", source),
                Checks.requiredValue("externalId", externalId));
        ExternalIdWrites.Stored stored = writes.storePair(id, pair);
        return new Put(toView(stored.row(), origin), stored.created());
    }

    /**
     * Creates a resource of a kind that keeps no source, with the ID that the create gives for it. The ID is checked
     * before the create writes anything.
     *
     * @param <R> the type of the new resource
     * @param <T> the type of the ID of the new resource
     * @param kind the kind of resource
     * @param source the name of the system, or null
     * @param externalId the ID in that system, or null when the create gives none
     * @param create writes the resource
     * @param idOf gives the ID of the new resource
     * @return the new resource
     * @throws FuhitoException when a value is bad, the ID has no system, or the ID names another resource
     */
    public <R, T extends ExtensionId> R createWithId(IdKind<T> kind, SourceSystem source, String externalId,
            Supplier<R> create, Function<R, T> idOf) {
        ExternalIdWrites<T> writes = new ExternalIdWrites<>(store, kind, guards);
        ExternalIdRow.Pair pair = writes.checkPair(null, source, externalId);
        R created = create.get();
        T id = idOf.apply(created);
        guards.masked().requireNone(kind.resourceKind(), id.value(), "externalId", pair);
        writes.storePair(id, pair);
        return created;
    }

    /**
     * Writes a stored resource of a kind that keeps no source, with the ID that the write gives for it. The ID
     * replaces the one that the system had. The ID is checked before the write writes anything.
     *
     * @param <R> the type of the written resource
     * @param <T> the type of the ID of the resource
     * @param kind the kind of resource
     * @param resourceId the ID of the resource
     * @param source the name of the system, or null
     * @param externalId the ID in that system, or null to keep the IDs as they are
     * @param write writes the resource
     * @return the written resource
     * @throws FuhitoException when a value is bad, the ID has no system, or the ID names another resource
     */
    public <R, T extends ExtensionId> R writeWithId(IdKind<T> kind, T resourceId, SourceSystem source,
            String externalId, Supplier<R> write) {
        ExternalIdWrites<T> writes = new ExternalIdWrites<>(store, kind, guards);
        ExternalIdRow.Pair pair = writes.checkPair(resourceId, source, externalId);
        R written = write.get();
        writes.storePair(resourceId, pair);
        return written;
    }

    /**
     * Checks an ID of a system, as the column can hold it. A field that names a stored ID takes the same form as one
     * that gives it, since a value that no write takes names nothing.
     *
     * @param field the name of the field, for the error
     * @param externalId the ID, or null for none
     * @return the same ID
     * @throws FuhitoException when the ID is blank or too long, or has a form that
     *         {@link TextChecks#externalId(String, String)} refuses
     */
    static String checkedValue(String field, String externalId) {
        if (externalId != null && (externalId.isBlank() || !Checks.fitsColumn(externalId, MAX_EXTERNAL_ID_LENGTH))) {
            throw FuhitoException.invalidValue("external_id.bad_value",
                    Map.of("field", field, "externalId", externalId));
        }
        return TextChecks.externalId(field, externalId);
    }

    /**
     * Removes the ID of one system from a resource. The resource keeps the name of the system that made it.
     *
     * @param kind the kind of resource as text
     * @param resourceId the ID of the resource
     * @param source the name of the system
     * @return the removed ID
     * @throws FuhitoException when the resource has no ID of that system
     */
    public View removeExternalId(String kind, ResourceId resourceId, SourceSystem source) {
        ExternalIdRow.ResourceKind of = parseKind(kind);
        ExtensionId id = IdKind.ofResourceKind(of).idOf(Checks.requiredValue("resourceId", resourceId).value());
        SourceSystem system = Checks.requiredValue("source", source);
        ExternalIdRow row = store.ofResource(of, id).stream()
                .filter(each -> each.source().equals(system))
                .findFirst()
                .orElseThrow(() -> FuhitoException.notFound("external_id.not_found",
                        Map.of("source", system, "resourceId", resourceId)));
        guards.sources().requireAllowed(row.source());
        store.deleteById(row.id());
        return new View(of, id, row.source(), row.externalId(), false, row.id(), row.version());
    }

    /**
     * Lists every ID of a resource. The ID of the system that made it comes first, then the others by system.
     *
     * @param kind the kind of resource as text
     * @param resourceId the ID of the resource
     * @return the IDs
     * @throws FuhitoException when the resource does not exist
     */
    public List<View> listOfResource(String kind, ResourceId resourceId) {
        ExternalIdRow.ResourceKind of = parseKind(kind);
        return listOfResource(of,
                IdKind.ofResourceKind(of).idOf(Checks.requiredValue("resourceId", resourceId).value()));
    }

    /**
     * Lists every ID of a resource of a kind. The ID of the system that made it comes first, then the others by
     * system.
     *
     * @param kind the kind of resource
     * @param resourceId the ID of the resource
     * @return the IDs
     * @throws FuhitoException when the resource does not exist
     */
    public List<View> listOfResource(ExternalIdRow.ResourceKind kind, ExtensionId resourceId) {
        ExternalIdRow.Origin origin = originOf(kind, resourceId);
        return ExternalIdRow.originFirst(store.ofResource(kind, resourceId), origin.source()).stream()
                .map(row -> toView(row, origin))
                .toList();
    }

    /**
     * Finds the resource that an ID of a system names.
     *
     * @param kind the kind of resource as text
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the ID with its resource
     * @throws FuhitoException when no resource has the ID
     */
    public View lookUpExternalId(String kind, SourceSystem source, String externalId) {
        ExternalIdRow.ResourceKind of = parseKind(kind);
        SourceSystem system = Checks.requiredValue("source", source);
        String value = checkedValue("externalId", Checks.requiredValue("externalId", externalId));
        ExternalIdRow row = store.findByExternalId(of, system, value).orElseThrow(() -> FuhitoException.notFound(
                "external_id.unknown", Map.of("source", system, "externalId", value)));
        return toView(row, store.originOf(of, row.resourceId()).orElseThrow());
    }

    /**
     * Finds the resource that an ID of a system names.
     *
     * @param <T> the type of the ID of the resource
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the ID of the resource, or empty when none has the ID
     */
    public <T extends ExtensionId> Optional<T> resourceOf(IdKind<T> kind, SourceSystem source, String externalId) {
        return store.findByExternalId(kind.resourceKind(), source, externalId)
                .map(row -> kind.idOf(row.resourceId().value()));
    }

    /**
     * Finds the resource that a write names by an ID of a system, in place of the ID of the resource. The caller
     * must be allowed to write for the system.
     *
     * @param <T> the type of the ID of the resource
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the ID of the resource, or empty when none has the ID
     */
    <T extends ExtensionId> Optional<T> resourceForWrite(IdKind<T> kind, SourceSystem source, String externalId) {
        guards.sources().requireAllowed(source);
        return resourceOf(kind, source, externalId);
    }

    /**
     * Requires that the caller may write for a system.
     *
     * @param source the name of the system
     */
    void requireSource(SourceSystem source) {
        guards.sources().requireAllowed(source);
    }

    /**
     * Finds the resources that several IDs of one system name, with one read.
     *
     * @param <T> the type of the ID of the resources
     * @param kind the kind of resource
     * @param source the name of the system
     * @param externalIds the IDs in that system
     * @return the ID of the resource for each ID that names one
     */
    <T extends ExtensionId> Map<String, T> resourcesOf(IdKind<T> kind, SourceSystem source,
            Collection<String> externalIds) {
        Map<String, T> found = new HashMap<>();
        store.findAll(kind.resourceKind(), source, externalIds)
                .forEach(row -> found.put(row.externalId(), kind.idOf(row.resourceId().value())));
        return found;
    }

    /**
     * Returns the ID that one system has for a resource.
     *
     * @param kind the kind of resource
     * @param resourceId the ID of the resource
     * @param source the name of the system
     * @return the ID, or empty when the system has none for it
     */
    public Optional<String> externalIdOf(ExternalIdRow.ResourceKind kind, ExtensionId resourceId, SourceSystem source) {
        return store.ofResource(kind, resourceId).stream()
                .filter(row -> row.source().equals(source))
                .map(ExternalIdRow::externalId)
                .findFirst();
    }

    /**
     * Reads the IDs of many resources of one kind at once.
     *
     * @param kind the kind of resource
     * @param resourceIds the IDs of the resources
     * @return the IDs of each resource
     */
    public ExternalIdLists readLists(ExternalIdRow.ResourceKind kind, Collection<? extends ExtensionId> resourceIds) {
        return new ExternalIdLists(store.ofResources(kind, resourceIds));
    }

    /**
     * Lists a page of the IDs of every resource, ordered by the ID of the row.
     *
     * @param afterId the ID of the row after which the page starts, or null for the start
     * @param max the largest number of rows
     * @return the IDs
     */
    public List<View> listPage(String afterId, int max) {
        return store.listPage(afterId, max).stream()
                .map(row -> new View(row.kind(), row.resourceId(), row.source(), row.externalId(), false, row.id(),
                        row.version()))
                .toList();
    }

    /**
     * Tells whether the IDs of a kind name parts of the org structure, which a reader of the structure may read.
     *
     * @param kind the kind of resource as text
     * @return true for org units, reference items and their kinds, hierarchies, and attribute definitions
     * @throws FuhitoException when the kind is unknown
     */
    public static boolean isStructure(String kind) {
        return switch (parseKind(kind)) {
            case ORG_UNIT, REF_ITEM, REF_KIND, HIERARCHY, ATTRIBUTE_DEFINITION -> true;
            case PERSON, PERIOD_OF_SERVICE, ASSIGNMENT, QUALIFICATION, REPORTING_LINE, UNIT_ROLE, CHANGE_ORDER -> false;
        };
    }

    private ExternalIdRow.Origin originOf(ExternalIdRow.ResourceKind kind, ExtensionId resourceId) {
        return store.originOf(kind, resourceId).orElseThrow(() -> FuhitoException.notFound(
                "external_id.resource_unknown", Map.of("resourceType", kind.name(), "resourceId", resourceId)));
    }

    private static ExternalIdRow.ResourceKind parseKind(String kind) {
        return Checks.optionalEnum("resourceType", ExternalIdRow.ResourceKind.class,
                Checks.requiredValue("resourceType", kind), null);
    }

    private static View toView(ExternalIdRow row, ExternalIdRow.Origin origin) {
        return new View(row.kind(), row.resourceId(), row.source(), row.externalId(),
                Objects.equals(row.source(), origin.source()), row.id(), row.version());
    }
}

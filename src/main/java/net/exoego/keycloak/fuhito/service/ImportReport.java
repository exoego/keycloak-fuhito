package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * What an import did, or would do.
 */
public final class ImportReport {

    @Schema(
            name = "ImportCounts",
            description = "The number of rows of one list by outcome.",
            requiredProperties = {"created", "changed", "unchanged"})
    public record Counts(
            @Schema(description = "Rows that made a new thing.")
            int created,
            @Schema(description = "Rows that changed an existing thing.")
            int changed,
            @Schema(description = "Rows that matched what was stored.")
            int unchanged) {
    }

    /**
     * A row that could not be applied.
     *
     * @param list the name of the list in the document
     * @param row the position of the row in its list, counted from 0
     * @param error the cause
     */
    public record RowError(String list, int row, FuhitoException error) {
    }

    /**
     * The outcome of one row.
     */
    public enum Outcome {
        /** The row made a new thing. */
        CREATED,
        /** The row changed an existing thing. */
        CHANGED,
        /** The row matched what was stored. */
        UNCHANGED
    }

    /**
     * One write that the import did, for the event log and the change log.
     */
    public sealed interface Write permits RefItemWrite, RefKindWrite, AttributeDefinitionWrite, AttributeValueWrite,
            HierarchyWrite, PersonWrite, OrgUnitWrite, OrganizationLinkWrite, TimeSettingsWrite, SuccessionWrite,
            PeriodOfServiceWrite, AssignmentWrite, ReportingLineWrite, UnitRoleWrite, QualificationWrite,
            ExternalIdsWrite, ChangeOrderWrite, RemovalWrite {

        /**
         * Tells whether the write made a new resource.
         *
         * @return true for a new resource, false for a change
         */
        boolean isCreation();

        /**
         * Tells whether the write removed the resource.
         *
         * @return true for a removal
         */
        default boolean isRemoval() {
            return false;
        }

        /**
         * Returns the type of the written resource.
         *
         * @return the type, as the event log names it
         */
        ResourceType resourceType();

        /**
         * Returns the ID of the written resource.
         *
         * @return the ID
         */
        String resourceId();

        /**
         * Returns the path that the same write has in its own endpoint.
         *
         * @return the path below the realm
         */
        String resourcePath();

        /**
         * Returns the other resources whose read the write changed. Their versions are counted up already.
         *
         * @return the resources, or none
         */
        default List<PropagatedChange> propagatedChanges() {
            return List.of();
        }
    }

    private final Map<String, Map<Outcome, Integer>> counts = new LinkedHashMap<>();
    private final List<RowError> errors = new ArrayList<>();
    private final List<Write> writes = new ArrayList<>();

    ImportReport() {
    }

    void countRow(String list, Outcome outcome) {
        startList(list).merge(outcome, 1, Integer::sum);
    }

    Map<Outcome, Integer> startList(String list) {
        return counts.computeIfAbsent(list, name -> new EnumMap<>(Outcome.class));
    }

    void addError(String list, int row, FuhitoException error) {
        errors.add(new RowError(list, row, error));
    }

    // sloplint-allow(slop/passthrough-wrapper): the callers would get the whole list, not only this add
    void addWrite(Write write) {
        writes.add(write);
    }

    /**
     * Returns the number of rows by outcome for each list of the document.
     *
     * @return the counts by list name
     */
    public Map<String, Counts> countsByList() {
        Map<String, Counts> result = new LinkedHashMap<>();
        counts.forEach((list, c) -> result.put(list, new Counts(c.getOrDefault(Outcome.CREATED, 0),
                c.getOrDefault(Outcome.CHANGED, 0), c.getOrDefault(Outcome.UNCHANGED, 0))));
        return result;
    }

    /**
     * Returns the rows that could not be applied, in the order they were found.
     *
     * @return the errors
     */
    public List<RowError> rowErrors() {
        return List.copyOf(errors);
    }

    /**
     * Returns the writes that the import did, in order.
     *
     * @return the writes
     */
    public List<Write> allWrites() {
        return List.copyOf(writes);
    }
}

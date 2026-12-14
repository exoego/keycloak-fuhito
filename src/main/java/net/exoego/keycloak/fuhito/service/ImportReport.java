package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Hierarchy;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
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
    public sealed interface Write {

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

        /**
         * A write of a reference item.
         *
         * @param isCreation true for a new item, false for a change
         * @param state the item after the write
         */
        record OfRefItem(boolean isCreation, RefItem state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_REF_ITEM;
            }

            @Override
            public String resourceId() {
                return state.id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/ref-items/" + resourceId();
            }
        }

        /**
         * A write of a kind of reference data.
         *
         * @param isCreation true for a new kind, false for a change
         * @param state the kind after the write
         */
        record OfRefKind(boolean isCreation, RealmKindService.View state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_REF_KIND;
            }

            @Override
            public String resourceId() {
                return state.code();
            }

            @Override
            public String resourcePath() {
                return "fuhito/ref-kinds/" + resourceId();
            }
        }

        /**
         * A write of the definition of a free attribute.
         *
         * @param isCreation true for a new definition, false for a change
         * @param state the definition after the write
         */
        record OfAttributeDefinition(boolean isCreation, AttributeDefinition state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_ATTRIBUTE_DEFINITION;
            }

            @Override
            public String resourceId() {
                return state.id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/attribute-definitions/" + resourceId();
            }
        }

        /**
         * A write of a definition that filled or cleared the value of the attribute in the rows of a resource.
         *
         * @param target the kind of the resource
         * @param resourceId the ID of the resource
         */
        record OfAttributeValue(AttributeDefinition.Target target, String resourceId) implements Write {

            @Override
            public boolean isCreation() {
                return false;
            }

            @Override
            public ResourceType resourceType() {
                return switch (target) {
                    case ORG_UNIT -> ResourceType.FUHITO_ORG_UNIT;
                    case PERSON -> ResourceType.FUHITO_PERSON;
                    case EMPLOYMENT_TERMS -> ResourceType.FUHITO_PERIOD_OF_SERVICE;
                    case ASSIGNMENT -> ResourceType.FUHITO_ASSIGNMENT;
                    case QUALIFICATION -> ResourceType.FUHITO_QUALIFICATION;
                    case REF_ITEM -> ResourceType.FUHITO_REF_ITEM;
                };
            }

            @Override
            public String resourcePath() {
                return switch (target) {
                    case ORG_UNIT -> "fuhito/org-units/";
                    case PERSON -> "fuhito/people/";
                    case EMPLOYMENT_TERMS -> "fuhito/periods-of-service/";
                    case ASSIGNMENT -> "fuhito/assignments/";
                    case QUALIFICATION -> "fuhito/qualifications/";
                    case REF_ITEM -> "fuhito/ref-items/";
                } + resourceId;
            }
        }

        /**
         * A write of a hierarchy.
         *
         * @param isCreation true for a new hierarchy, false for a change
         * @param state the hierarchy after the write
         */
        record OfHierarchy(boolean isCreation, Hierarchy state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_HIERARCHY;
            }

            @Override
            public String resourceId() {
                return state.id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/hierarchies/" + resourceId();
            }
        }

        /**
         * A write of a person.
         *
         * @param isCreation true for a new person, false for a change
         * @param state the person after the write
         * @param propagatedChanges the records of the person whose read the write changed
         */
        record OfPerson(boolean isCreation, PersonView state,
                List<PropagatedChange> propagatedChanges) implements Write {

            /**
             * Makes the write of a person that was created for a Keycloak user that a row named.
             *
             * @param state the new person
             */
            public OfPerson(PersonView state) {
                this(true, state, List.of());
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_PERSON;
            }

            @Override
            public String resourceId() {
                return state.person().id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/people/" + resourceId();
            }
        }

        /**
         * A write of an org unit.
         *
         * @param isCreation true for a new unit, false for a change
         * @param suffix the end of the path after the ID, for example {@code /parent}, or an empty text
         * @param state the unit after the write
         * @param propagatedChanges the units below and the assignments whose read the write changed
         */
        record OfOrgUnit(boolean isCreation, String suffix, OrgUnitState state,
                List<PropagatedChange> propagatedChanges) implements Write {

            /**
             * Makes the write of an org unit that changed no read of another resource.
             *
             * @param isCreation true for a new unit, false for a change
             * @param suffix the end of the path after the ID, for example {@code /parent}, or an empty text
             * @param state the unit after the write
             */
            public OfOrgUnit(boolean isCreation, String suffix, OrgUnitState state) {
                this(isCreation, suffix, state, List.of());
            }

            /**
             * Makes the write of a change of the details or of the parent of a stored unit.
             *
             * @param suffix the end of the path after the ID, for example {@code /parent}, or an empty text
             * @param written the unit after the write, and the reads that the write changed
             */
            public OfOrgUnit(String suffix, OrgUnitService.Written written) {
                this(false, suffix, written.state(), written.propagated());
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_ORG_UNIT;
            }

            @Override
            public String resourceId() {
                return state.unit().id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/org-units/" + resourceId() + suffix;
            }
        }

        /**
         * The link of an org unit to a Keycloak organization.
         *
         * @param orgUnitId the ID of the unit
         * @param organizationId the ID of the organization, or null for no link
         * @param version the version of the unit after the write
         */
        record OfOrganizationLink(String orgUnitId, String organizationId, long version) implements Write {

            @Override
            public boolean isCreation() {
                return false;
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_ORG_UNIT;
            }

            @Override
            public String resourceId() {
                return orgUnitId;
            }

            @Override
            public String resourcePath() {
                return "fuhito/org-units/" + orgUnitId + "/organization";
            }
        }

        /**
         * The time zone and the day start of an org unit.
         *
         * @param orgUnitId the ID of the unit
         * @param timeZone the time zone, or null for none
         * @param dayStart the day start, or null for none
         * @param version the version of the unit after the write
         */
        record OfTimeSettings(String orgUnitId, String timeZone, String dayStart, long version) implements Write {

            @Override
            public boolean isCreation() {
                return false;
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_ORG_UNIT;
            }

            @Override
            public String resourceId() {
                return orgUnitId;
            }

            @Override
            public String resourcePath() {
                return "fuhito/org-units/" + orgUnitId + "/time-settings";
            }
        }

        /**
         * The units that follow an org unit that ended.
         *
         * @param orgUnitId the ID of the unit that ended
         * @param state the units before and after the unit
         */
        record OfSuccession(String orgUnitId, OrgUnitSuccessions state) implements Write {

            @Override
            public boolean isCreation() {
                return false;
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_ORG_UNIT;
            }

            @Override
            public String resourceId() {
                return orgUnitId;
            }

            @Override
            public String resourcePath() {
                return "fuhito/org-units/" + orgUnitId + "/succession";
            }
        }

        /**
         * A write of a period of service.
         *
         * @param isCreation true for a new period of service, false for a change
         * @param suffix the end of the path after the ID, for example {@code /terms}, or an empty text
         * @param state the period of service after the write
         * @param propagatedChanges the assignments of the person whose read an end changed
         */
        record OfPeriodOfService(boolean isCreation, String suffix, PeriodOfServiceView state,
                List<PropagatedChange> propagatedChanges) implements Write {

            /**
             * Makes the write of a period of service that changed no read of another resource.
             *
             * @param isCreation true for a new period of service, false for a change
             * @param suffix the end of the path after the ID, for example {@code /terms}, or an empty text
             * @param state the period of service after the write
             */
            public OfPeriodOfService(boolean isCreation, String suffix, PeriodOfServiceView state) {
                this(isCreation, suffix, state, List.of());
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_PERIOD_OF_SERVICE;
            }

            @Override
            public String resourceId() {
                return state.periodOfService().id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/periods-of-service/" + resourceId() + suffix;
            }
        }

        /**
         * A write of an assignment.
         *
         * @param isCreation true for a new assignment, false for a change
         * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
         * @param state the assignment after the write
         * @param propagatedChanges the other assignments of the person whose read the write changed
         */
        record OfAssignment(boolean isCreation, String suffix, AssignmentView state,
                List<PropagatedChange> propagatedChanges) implements Write {

            /**
             * Makes the write of an assignment that changed no read of another resource.
             *
             * @param isCreation true for a new assignment, false for a change
             * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
             * @param state the assignment after the write
             */
            public OfAssignment(boolean isCreation, String suffix, AssignmentView state) {
                this(isCreation, suffix, state, List.of());
            }

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_ASSIGNMENT;
            }

            @Override
            public String resourceId() {
                return state.assignmentId();
            }

            @Override
            public String resourcePath() {
                return "fuhito/assignments/" + resourceId() + suffix;
            }
        }

        /**
         * A write of a reporting line.
         *
         * @param isCreation true for a new line, false for a change
         * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
         * @param state the line after the write
         */
        record OfReportingLine(boolean isCreation, String suffix, ReportingLine state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_REPORTING_LINE;
            }

            @Override
            public String resourceId() {
                return state.id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/reporting-lines/" + resourceId() + suffix;
            }
        }

        /**
         * A write of a role over an org unit.
         *
         * @param isCreation true for a new role, false for a change
         * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
         * @param state the role after the write
         */
        record OfUnitRole(boolean isCreation, String suffix, UnitRoleService.View state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_UNIT_ROLE;
            }

            @Override
            public String resourceId() {
                return state.role().id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/unit-roles/" + resourceId() + suffix;
            }
        }

        /**
         * A write of a qualification.
         *
         * @param isCreation true for a new qualification, false for a change
         * @param state the qualification after the write
         */
        record OfQualification(boolean isCreation, QualificationView state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_QUALIFICATION;
            }

            @Override
            public String resourceId() {
                return state.qualification().id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/qualifications/" + resourceId();
            }
        }

        /**
         * A write that stores, replaces, or removes an ID that another system has for a resource. The IDs are part of
         * the resource, so the write is an update of the resource.
         *
         * @param kind the kind of the resource
         * @param resourceId the ID of the resource in its path, which is the code for a kind of reference data
         * @param state the IDs of the resource after the write
         */
        record OfExternalIds(ExternalId.ResourceKind kind, String resourceId, List<ExternalIdService.View> state)
                implements Write {

            /**
             * Makes the write of an ID that a write stored, replaced, or removed, with every ID that its resource has
             * now.
             *
             * @param written the ID
             * @param externalIds the operations on the IDs of other systems of the realm
             * @param refKinds the operations on the kinds of reference data of the realm
             * @return the write
             */
            public static OfExternalIds ofWritten(ExternalIdService.View written, ExternalIdService externalIds,
                    RealmKindService refKinds) {
                List<ExternalIdService.View> state = externalIds.listOfResource(written.kind().name(),
                        written.resourceId());
                // The path of a kind of reference data names its code.
                String id = written.kind() == ExternalId.ResourceKind.REF_KIND
                        ? refKinds.codeOf(written.resourceId()).orElseThrow() : written.resourceId();
                return new OfExternalIds(written.kind(), id, state);
            }

            /**
             * Returns the first part of the path of a resource of a kind.
             *
             * @param kind the kind of the resource
             * @return the part, for example {@code org-units}
             */
            public static String collectionOf(ExternalId.ResourceKind kind) {
                return switch (kind) {
                    case ORG_UNIT -> "org-units";
                    case PERSON -> "people";
                    case PERIOD_OF_SERVICE -> "periods-of-service";
                    case ASSIGNMENT -> "assignments";
                    case QUALIFICATION -> "qualifications";
                    case REPORTING_LINE -> "reporting-lines";
                    case UNIT_ROLE -> "unit-roles";
                    case CHANGE_ORDER -> "change-orders";
                    case REF_ITEM -> "ref-items";
                    case REF_KIND -> "ref-kinds";
                    case HIERARCHY -> "hierarchies";
                    case ATTRIBUTE_DEFINITION -> "attribute-definitions";
                };
            }

            @Override
            public boolean isCreation() {
                return false;
            }

            @Override
            public ResourceType resourceType() {
                return switch (kind) {
                    case ORG_UNIT -> ResourceType.FUHITO_ORG_UNIT;
                    case PERSON -> ResourceType.FUHITO_PERSON;
                    case PERIOD_OF_SERVICE -> ResourceType.FUHITO_PERIOD_OF_SERVICE;
                    case ASSIGNMENT -> ResourceType.FUHITO_ASSIGNMENT;
                    case QUALIFICATION -> ResourceType.FUHITO_QUALIFICATION;
                    case REPORTING_LINE -> ResourceType.FUHITO_REPORTING_LINE;
                    case UNIT_ROLE -> ResourceType.FUHITO_UNIT_ROLE;
                    case CHANGE_ORDER -> ResourceType.FUHITO_CHANGE_ORDER;
                    case REF_ITEM -> ResourceType.FUHITO_REF_ITEM;
                    case REF_KIND -> ResourceType.FUHITO_REF_KIND;
                    case HIERARCHY -> ResourceType.FUHITO_HIERARCHY;
                    case ATTRIBUTE_DEFINITION -> ResourceType.FUHITO_ATTRIBUTE_DEFINITION;
                };
            }

            @Override
            public String resourcePath() {
                return "fuhito/" + collectionOf(kind) + "/" + resourceId;
            }
        }

        /**
         * A write of a change order.
         *
         * @param isCreation true for a new order, false for a change
         * @param state the order after the write
         */
        record OfChangeOrder(boolean isCreation, ChangeOrder state) implements Write {

            @Override
            public ResourceType resourceType() {
                return ResourceType.FUHITO_CHANGE_ORDER;
            }

            @Override
            public String resourceId() {
                return state.id();
            }

            @Override
            public String resourcePath() {
                return "fuhito/change-orders/" + resourceId();
            }
        }

        /**
         * The removal of a resource.
         *
         * @param resourceType the type of the removed resource, as the event log names it
         * @param resourceId the ID of the removed resource
         * @param resourcePath the path that the same removal has in its own endpoint
         * @param propagatedChanges the other resources whose read the removal changed
         */
        record Removed(ResourceType resourceType, String resourceId, String resourcePath,
                List<PropagatedChange> propagatedChanges) implements Write {

            /**
             * Makes the removal of a resource that changed no read of another resource.
             *
             * @param resourceType the type of the removed resource, as the event log names it
             * @param resourceId the ID of the removed resource
             * @param path the path that the same removal has in its own endpoint
             */
            public Removed(ResourceType resourceType, String resourceId, String path) {
                this(resourceType, resourceId, path, List.of());
            }

            @Override
            public boolean isCreation() {
                return false;
            }

            @Override
            public boolean isRemoval() {
                return true;
            }

            static Removed ofLine(String id) {
                return new Removed(ResourceType.FUHITO_REPORTING_LINE, id, "fuhito/reporting-lines/" + id);
            }

            static Removed ofAssignment(String id) {
                return ofAssignment(id, List.of());
            }

            static Removed ofAssignment(String id, List<PropagatedChange> propagated) {
                return new Removed(ResourceType.FUHITO_ASSIGNMENT, id, "fuhito/assignments/" + id, propagated);
            }

            static Removed ofPeriodOfService(String id) {
                return new Removed(ResourceType.FUHITO_PERIOD_OF_SERVICE, id, "fuhito/periods-of-service/" + id);
            }

            static Removed ofUnitRole(String id) {
                return new Removed(ResourceType.FUHITO_UNIT_ROLE, id, "fuhito/unit-roles/" + id);
            }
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

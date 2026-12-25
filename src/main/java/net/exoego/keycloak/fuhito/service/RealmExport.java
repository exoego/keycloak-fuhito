package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRowId;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitLinkId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.OrgUnitSuccessionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PersonNamePeriodId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefItemPeriodId;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Every stored row of the data of one realm, with every period, in a form that a restore loads back.
 * Rows name Keycloak users by username, because the IDs of users differ between realms.
 *
 * @param format the name and the version of the format
 * @param refKinds the kinds of reference data that the realm added
 * @param refItems the reference items
 * @param attributeDefinitions the definitions of free attributes
 * @param hierarchies the hierarchies other than the default one
 * @param orgUnits the org units with their periods, parents, and successions
 * @param people the people
 * @param periodsOfService the periods of service with their terms
 * @param assignments the assignments with their periods
 * @param reportingLines the reporting lines
 * @param unitRoles the roles over org units
 * @param qualifications the qualifications
 * @param externalIds every ID that a system has for a resource, also the one of the system that made it
 * @param changeOrders the change orders
 * @param erasures the people whose data was erased
 */
@Schema(
        name = "RealmExport",
        description = "Every stored row of a realm, with every period. `POST /restore` loads it into a realm that "
                + "has no data of the extension, or in place of the data of a realm. Each resource has its "
                + "`version`, which the restore keeps. A resource with none starts at 1. A version is from 1 to "
                + "9007199254740991, the largest whole number that a client in JavaScript reads exactly. Another "
                + "one fails with 400 and `restore.bad_value`.")
public record RealmExport(
        @Schema(description = "The name and the version of the format.", examples = {"fuhito.export.v1"})
        String format,
        List<ExportRefKind> refKinds,
        List<Item> refItems,
        List<Definition> attributeDefinitions,
        List<HierarchyRow> hierarchies,
        List<Unit> orgUnits,
        List<PersonRow> people,
        List<PeriodOfServiceRow> periodsOfService,
        List<AssignmentRows> assignments,
        List<Line> reportingLines,
        List<Role> unitRoles,
        List<QualificationRow> qualifications,
        List<ExternalIdRow> externalIds,
        List<Order> changeOrders,
        List<Erasure> erasures) {

    /** The name and the version of the format that this extension writes and reads. */
    public static final String FORMAT = "fuhito.export.v1";

    /**
     * The largest version that a restore takes. A client in JavaScript reads every version up to it exactly, and the
     * writes after a restore can count it up far beyond it.
     */
    public static final long LARGEST_VERSION = 9_007_199_254_740_991L;

    /** The names of the lists, as the paths of the export name them. */
    public static final List<String> LISTS = List.of("ref-kinds", "ref-items", "attribute-definitions",
            "hierarchies", "org-units", "people", "periods-of-service", "assignments", "reporting-lines", "unit-roles",
            "qualifications", "external-ids", "change-orders", "erasures");

    @Schema(name = "ExportRefKind")
    public record ExportRefKind(RefKindId id, Long version, String code, String primaryLanguage,
            Map<String, RefKindName> names) {
    }

    @Schema(name = "ExportRefItem", description = "A reference item with every period of its names.")
    public record Item(RefItemId id, Long version, String kind, String code, int displayOrder,
            Map<String, Object> attributes, boolean active, boolean actingHead,
            @Schema(description = "The category of the org units of a unit type. Only a unit type has it.",
                    enumeration = {"ORDINARY_UNIT", "LEGAL_ENTITY", "LATERAL_UNIT", "ROLLUP_UNIT"})
            String unitCategory,
            @Schema(description = "The names of each period, oldest first.")
            List<ItemNames> versions) {
    }

    @Schema(name = "ExportRefItemNames", description = "The names of a reference item for a period. A missing "
            + "`validFrom` means that they hold from the start.")
    public record ItemNames(RefItemPeriodId id, LocalDate validFrom, LocalDate validTo, String primaryLanguage,
            Map<String, RefItemName> names) {
    }

    @Schema(name = "ExportAttributeDefinition")
    public record Definition(AttributeDefinitionId id, Long version, String target, String name, String type,
            String refKind, boolean multiple, boolean required) {
    }

    @Schema(name = "ExportHierarchy")
    public record HierarchyRow(HierarchyId id, Long version, String code, String name) {
    }

    @Schema(name = "ExportOrgUnit", description = "An org unit. It names its Keycloak organization by alias, "
            + "because the IDs of organizations differ between servers.")
    public record Unit(OrgUnitId id, Long version, String source, String timeZone, String dayStart,
            List<Version> versions, List<Parent> parents, List<Succession> successors,
            @Schema(description = "The alias of the Keycloak organization that the unit is linked to.")
            String organizationAlias) {
    }

    @Schema(name = "ExportOrgUnitVersion")
    public record Version(OrgUnitVersionId id, LocalDate validFrom, LocalDate validTo, String code,
            String primaryLanguage, Map<String, OrgUnitName> names, RefItemId unitTypeId, RefItemId workLocationId,
            RefItemId costCenterId, int displayOrder, Map<String, Object> attributes) {
    }

    @Schema(name = "ExportOrgUnitParent", description = "A parent link. It names its hierarchy by code.")
    public record Parent(OrgUnitLinkId id, String hierarchy, OrgUnitId parentId, LocalDate validFrom,
            LocalDate validTo) {
    }

    @Schema(name = "ExportOrgUnitSuccession")
    public record Succession(OrgUnitSuccessionId id, OrgUnitId successorId, LocalDate effectiveDate) {
    }

    @Schema(name = "ExportErasure", description = "A person whose data was erased. A restore erases the person "
            + "again, also when an older export has the data.")
    public record Erasure(PersonId personId, String erasedAt) {
    }

    @Schema(name = "ExportPerson", description = "A person with every period of its names. It names its Keycloak "
            + "user by username.")
    public record PersonRow(PersonId id, Long version, String username, Map<String, Object> attributes, String source,
            @Schema(description = "The time of the mask, for a person who was masked.")
            String maskedAt,
            @Schema(description = "The names of each period, oldest first. A person with no names has none.")
            List<PersonRowNames> versions) {
    }

    @Schema(name = "ExportPersonNames", description = "The names of a person for a period. A missing `validFrom` "
            + "means that they hold from the start.")
    public record PersonRowNames(PersonNamePeriodId id, LocalDate validFrom, LocalDate validTo,
            String primaryLanguage, Map<String, PersonName> names) {
    }

    @Schema(name = "ExportPeriodOfService",
            description = "A period of service. It has `employerId` or `externalEmployerId`, never both.")
    public record PeriodOfServiceRow(PeriodOfServiceId id, Long version,
            @Schema(description = "The ID of the employment. Rows of one employment have the same person, employer, "
                    + "and staff number.")
            EmploymentId employmentId, PersonId personId, OrgUnitId employerId,
            @Schema(description = "The ID of the reference item of the external employer.")
            RefItemId externalEmployerId, LocalDate validFrom, LocalDate validTo, String staffNumber,
            RefItemId endReasonId, String source, PeriodOfServiceId continuesPeriodOfServiceId, List<Terms> terms) {
    }

    @Schema(name = "ExportPeriodOfServiceTerms")
    public record Terms(PeriodOfServiceTermsId id, LocalDate validFrom, LocalDate validTo, RefItemId employmentTypeId,
            RefItemId gradeId, String status, RefItemId leaveReasonId, BigDecimal workPercent,
            LocalDate contractEndDate, Map<String, Object> attributes) {
    }

    @Schema(name = "ExportAssignment", description = "An assignment with the rows of every period.")
    public record AssignmentRows(AssignmentId assignmentId, Long version, List<Period> periods) {
    }

    @Schema(name = "ExportAssignmentPeriod")
    public record Period(AssignmentRowId rowId, PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId,
            LocalDate validFrom, LocalDate validTo, RefItemId jobTitleId, RefItemId occupationId, RefItemId kindId,
            RefItemId workLocationId, RefItemId costCenterId, boolean head, boolean primary,
            BigDecimal allocationPercent, int displayOrder, Map<String, Object> attributes, String source) {
    }

    @Schema(name = "ExportReportingLine")
    public record Line(ReportingLineId id, Long version, AssignmentId assignmentId, PersonId managerPersonId,
            String kind, LocalDate validFrom, LocalDate validTo) {
    }

    @Schema(name = "ExportUnitRole")
    public record Role(UnitRoleId id, Long version, PeriodOfServiceId periodOfServiceId, OrgUnitId orgUnitId,
            RefItemId roleId, boolean includesDescendants, LocalDate validFrom, LocalDate validTo) {
    }

    @Schema(name = "ExportQualification")
    public record QualificationRow(QualificationId id, Long version, PersonId personId, RefItemId kindId, String number,
            LocalDate validFrom, LocalDate validTo, Map<String, Object> attributes, String source) {
    }

    @Schema(name = "ExportExternalId", description = "The ID that one system has for a resource. A resource names "
            + "only the system that made it in `source`. Its IDs are all here.")
    public record ExternalIdRow(ExternalIdRowId id, Long version, String resourceType, AnyResourceId resourceId,
            String source, String externalId) {
    }

    @Schema(name = "ExportChangeOrder", description = "A change order. It names its users by username.")
    public record Order(ChangeOrderId id, Long version, String number, String kind, String title, String note,
            LocalDate orderDate, LocalDate effectiveDate, String approver, String requester, String externalReference,
            OrgUnitId orgUnitId, String createdAt, String announcedAt, String announcedBy) {
    }
}

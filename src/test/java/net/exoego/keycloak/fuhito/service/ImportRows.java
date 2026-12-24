package net.exoego.keycloak.fuhito.service;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitName;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;

/**
 * Rows of an import for the tests, read from JSON or made with only the fields that a test needs.
 */
final class ImportRows {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());

    private ImportRows() {
    }

    /**
     * Reads a row as the JSON import reads it.
     *
     * @param <R> the type of the row
     * @param type the type of the row
     * @param json the row
     * @return the row
     */
    static <R> R readJson(Class<R> type, String json) {
        try {
            return JSON.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Gives null for some keys of a row, as a JSON row does with {@code "key": null}.
     *
     * @param <R> the type of the row
     * @param row the row, whose last component holds the keys with null
     * @param keys the keys
     * @return the row with null for the keys
     */
    @SuppressWarnings("unchecked")
    static <R extends Record> R clearingKeys(R row, String... keys) {
        RecordComponent[] components = row.getClass().getRecordComponents();
        try {
            Object[] values = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                values[i] = components[i].getAccessor().invoke(row);
            }
            Set<String> nulls = new HashSet<>((Set<String>) values[components.length - 1]);
            nulls.addAll(List.of(keys));
            values[components.length - 1] = Set.copyOf(nulls);
            return (R) row.getClass().getDeclaredConstructor(Arrays.stream(components)
                    .map(RecordComponent::getType).toArray(Class<?>[]::new)).newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new LinkageError("A row takes the values of its components", e);
        }
    }

    static ImportAssignmentRowBuilder assignmentRow() {
        return new ImportAssignmentRowBuilder(null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    static ImportAttributeDefinitionRowBuilder attributeDefinitionRow() {
        return new ImportAttributeDefinitionRowBuilder(null, null, null, null, null, null, null);
    }

    static ImportDocumentBuilder documentOn(LocalDate effectiveDate) {
        return new ImportDocumentBuilder(effectiveDate, false, null, null, null, null, null, null);
    }

    static ImportChangeOrderRow changeOrderRow(ChangeOrderId id, String source, String externalId, String number,
            String kind, String title, String note, LocalDate orderDate, LocalDate effectiveDate, String approverUserId,
            String approverUsername, String requesterUserId, String requesterUsername, String externalReference) {
        return new ImportChangeOrderRow(id, source, externalId, number, kind, title, note, orderDate, effectiveDate,
                approverUserId, approverUsername, requesterUserId, requesterUsername, externalReference,
                null, null, Set.of());
    }

    static ImportExternalIdRow externalIdRow(String resourceType, AnyResourceId resourceId, String source,
            String externalId) {
        return new ImportExternalIdRow(resourceType, resourceId, source, externalId, Set.of());
    }

    static ImportHierarchyRow hierarchyRow(HierarchyId id, String source, String externalId, String code, String name) {
        return new ImportHierarchyRow(id, source, externalId, code, name, Set.of());
    }

    static ImportOrgUnitParentRow orgUnitParentRow(String hierarchy, String source, String orgUnitExternalId,
            OrgUnitId orgUnitId, String parentExternalId, OrgUnitId parentId) {
        return new ImportOrgUnitParentRow(hierarchy, source, orgUnitExternalId, orgUnitId, parentExternalId, parentId,
                Set.of());
    }

    static ImportOrgUnitRow orgUnitRow(String source, String externalId, String code, String primaryLanguage,
            Map<String, OrgUnitName> names, String unitType, String parentExternalId, OrgUnitId parentId,
            Integer displayOrder, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo, OrgUnitId id,
            List<String> successorExternalIds, List<OrgUnitId> successorIds, String organizationAlias, String timeZone,
            String dayStart, String workLocation, String costCenter) {
        return new ImportOrgUnitRow(source, externalId, code, primaryLanguage, names, unitType, parentExternalId,
                parentId, displayOrder, attributes, validFrom, validTo, id, successorExternalIds, successorIds,
                organizationAlias, timeZone, dayStart, workLocation, costCenter, null, Set.of());
    }

    static ImportOrgUnitRow orgUnitRow(String source, String externalId, String code, String primaryLanguage,
            Map<String, OrgUnitName> names, String unitType, String parentExternalId, OrgUnitId parentId,
            Integer displayOrder, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo,
            OrgUnitId id) {
        return orgUnitRow(source, externalId, code, primaryLanguage, names, unitType, parentExternalId, parentId,
                displayOrder, attributes, validFrom, validTo, id, null, null, null, null, null, null, null);
    }

    static ImportPeriodOfServiceRow periodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, LocalDate contractEndDate, Map<String, Object> attributes, LocalDate validFrom,
            LocalDate validTo, String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id, String continuesPeriodOfServiceExternalId,
            PeriodOfServiceId continuesPeriodOfServiceId, String externalEmployer) {
        return new ImportPeriodOfServiceRow(source, externalId, username, userId, staffNumber, employmentType, grade,
                status, leaveReason, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, externalEmployer, Set.of());
    }

    static ImportPeriodOfServiceRow periodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, LocalDate contractEndDate, Map<String, Object> attributes, LocalDate validFrom,
            LocalDate validTo, String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id, String continuesPeriodOfServiceExternalId,
            PeriodOfServiceId continuesPeriodOfServiceId) {
        return periodOfServiceRow(source, externalId, username, userId, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, contractEndDate, attributes, validFrom, validTo, endReason,
                employerExternalId, personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId, null);
    }

    static ImportPeriodOfServiceRow periodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo,
            String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id, String continuesPeriodOfServiceExternalId,
            PeriodOfServiceId continuesPeriodOfServiceId) {
        return periodOfServiceRow(source, externalId, username, userId, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, null, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, continuesPeriodOfServiceExternalId,
                continuesPeriodOfServiceId);
    }

    static ImportPeriodOfServiceRow periodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, String leaveReason,
            BigDecimal workPercent, Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo,
            String endReason, String employerExternalId, String personExternalId, PersonId personId,
            OrgUnitId employerId, PeriodOfServiceId id) {
        return periodOfServiceRow(source, externalId, username, userId, staffNumber, employmentType, grade, status,
                leaveReason, workPercent, null, attributes, validFrom, validTo, endReason, employerExternalId,
                personExternalId, personId, employerId, id, null, null);
    }

    static ImportPeriodOfServiceRow periodOfServiceRow(String source, String externalId, String username, String userId,
            String staffNumber, String employmentType, String grade, String status, BigDecimal workPercent,
            Map<String, Object> attributes, LocalDate validFrom, LocalDate validTo, String endReason) {
        return periodOfServiceRow(source, externalId, username, userId, staffNumber, employmentType, grade, status,
                null, workPercent, null, attributes, validFrom, validTo, endReason, null, null, null, null, null, null,
                null);
    }

    static ImportPersonRow personRow(String source, String externalId, String username, String userId,
            String primaryLanguage, Map<String, PersonName> names, Map<String, Object> attributes, PersonId id) {
        return new ImportPersonRow(source, externalId, username, userId, primaryLanguage, names, attributes, id,
                Set.of());
    }

    static ImportQualificationRow qualificationRow(QualificationId id, String source, String externalId,
            String personExternalId, PersonId personId, String username, String kind, String number,
            LocalDate validFrom, LocalDate validTo, Map<String, Object> attributes) {
        return new ImportQualificationRow(id, source, externalId, personExternalId, personId, username, kind, number,
                validFrom, validTo, attributes, Set.of());
    }

    static ImportRefItemRow refItemRow(RefItemId id, String source, String externalId, String kind, String code,
            String primaryLanguage, Map<String, RefItemName> names, Integer displayOrder,
            Map<String, Object> attributes, Boolean active, String unitCategory, Boolean actingHead,
            LocalDate validFrom) {
        return new ImportRefItemRow(id, source, externalId, kind, code, primaryLanguage, names, displayOrder,
                attributes, active, unitCategory, actingHead, validFrom, Set.of());
    }

    static ImportRefItemRow refItemRow(String externalId, String kind, String code, String primaryLanguage,
            Map<String, RefItemName> names, Integer displayOrder, Map<String, Object> attributes, Boolean active) {
        return refItemRow(null, null, externalId, kind, code, primaryLanguage, names, displayOrder, attributes, active,
                null, null, null);
    }

    static ImportRefKindRow refKindRow(RefKindId id, String source, String externalId, String code,
            String primaryLanguage, Map<String, RefKindName> names) {
        return new ImportRefKindRow(id, source, externalId, code, primaryLanguage, names, Set.of());
    }

    static ImportReportingLineRow reportingLineRow(ReportingLineId id, String source, String externalId,
            String assignmentExternalId, AssignmentId assignmentId, String managerPersonExternalId,
            PersonId managerPersonId, String managerUsername, String kind, LocalDate validFrom, LocalDate validTo) {
        return new ImportReportingLineRow(id, source, externalId, assignmentExternalId, assignmentId,
                managerPersonExternalId, managerPersonId, managerUsername, kind, validFrom, validTo, Set.of());
    }

    static ImportUnitRoleRow unitRoleRow(UnitRoleId id, String source, String externalId,
            String periodOfServiceExternalId, PeriodOfServiceId periodOfServiceId, String orgUnitExternalId,
            OrgUnitId orgUnitId, String role, Boolean includesDescendants, LocalDate validFrom, LocalDate validTo) {
        return new ImportUnitRoleRow(id, source, externalId, periodOfServiceExternalId, periodOfServiceId,
                orgUnitExternalId, orgUnitId, role, includesDescendants, validFrom, validTo, Set.of());
    }
}

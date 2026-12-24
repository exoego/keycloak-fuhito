package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;

/** The values of an import row of an assignment that a test gives by name. */
record ImportAssignmentRowBuilder(
        String source,
        String externalId,
        String periodOfServiceExternalId,
        String orgUnitExternalId,
        String jobTitle,
        String occupation,
        String kind,
        Boolean head,
        Boolean primary,
        BigDecimal allocationPercent,
        Integer displayOrder,
        Map<String, Object> attributes,
        LocalDate validFrom,
        LocalDate validTo,
        PeriodOfServiceId periodOfServiceId,
        OrgUnitId orgUnitId,
        AssignmentId id,
        String workLocation,
        String costCenter) {

    ImportAssignmentRowBuilder withSource(String value) {
        return new ImportAssignmentRowBuilder(value, externalId, periodOfServiceExternalId, orgUnitExternalId, jobTitle,
                occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withExternalId(String value) {
        return new ImportAssignmentRowBuilder(source, value, periodOfServiceExternalId, orgUnitExternalId, jobTitle,
                occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withPeriodOfServiceExternalId(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, value, orgUnitExternalId, jobTitle, occupation, kind,
                head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo, periodOfServiceId,
                orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withOrgUnitExternalId(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, value, jobTitle,
                occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withJobTitle(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId, value,
                occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withOccupation(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, value, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withKind(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, value, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withHead(Boolean value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, value, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withPrimary(Boolean value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, value, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withAllocationPercent(BigDecimal value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, value, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withDisplayOrder(Integer value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, value, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withAttributes(Map<String, Object> value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, value, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withValidFrom(LocalDate value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, value, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withValidTo(LocalDate value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                value, periodOfServiceId, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withPeriodOfServiceId(PeriodOfServiceId value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, value, orgUnitId, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withOrgUnitId(OrgUnitId value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, value, id, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withId(AssignmentId value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, orgUnitId, value, workLocation, costCenter);
    }

    ImportAssignmentRowBuilder withWorkLocation(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, orgUnitId, id, value, costCenter);
    }

    ImportAssignmentRowBuilder withCostCenter(String value) {
        return new ImportAssignmentRowBuilder(source, externalId, periodOfServiceExternalId, orgUnitExternalId,
                jobTitle, occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom,
                validTo, periodOfServiceId, orgUnitId, id, workLocation, value);
    }

    ImportAssignmentRow toRow() {
        return new ImportAssignmentRow(source, externalId, periodOfServiceExternalId, orgUnitExternalId, jobTitle,
                occupation, kind, head, primary, allocationPercent, displayOrder, attributes, validFrom, validTo,
                periodOfServiceId, orgUnitId, id, workLocation, costCenter, Set.of());
    }
}

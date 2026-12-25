package net.exoego.keycloak.fuhito.service;

import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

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

    static ImportChangeOrderRowBuilder changeOrderRow() {
        return new ImportChangeOrderRowBuilder(null, null, null, null, null, null, null);
    }

    static ImportDocumentBuilder documentOn(LocalDate effectiveDate) {
        return new ImportDocumentBuilder(effectiveDate, false, null, null, null, null, null, null);
    }

    static ImportExternalIdRowBuilder externalIdRow() {
        return new ImportExternalIdRowBuilder(null, null, null, null);
    }

    static ImportHierarchyRowBuilder hierarchyRow() {
        return new ImportHierarchyRowBuilder(null, null, null, null);
    }

    static ImportOrgUnitParentRowBuilder orgUnitParentRow() {
        return new ImportOrgUnitParentRowBuilder(null, null, null, null, null);
    }

    static ImportOrgUnitRowBuilder orgUnitRow() {
        return new ImportOrgUnitRowBuilder(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    static ImportPeriodOfServiceRowBuilder periodOfServiceRow() {
        return new ImportPeriodOfServiceRowBuilder(null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }

    static ImportPersonRowBuilder personRow() {
        return new ImportPersonRowBuilder(null, null, null, null, null, null, null, null);
    }

    static ImportQualificationRowBuilder qualificationRow() {
        return new ImportQualificationRowBuilder(null, null, null, null, null, null, null, null, null);
    }

    static ImportRefItemRowBuilder refItemRow() {
        return new ImportRefItemRowBuilder(null, null, null, null, null, null, null, null, null, null, null);
    }

    static ImportRefKindRowBuilder refKindRow() {
        return new ImportRefKindRowBuilder(null, null, null, null, null, null);
    }

    static ImportReportingLineRowBuilder reportingLineRow() {
        return new ImportReportingLineRowBuilder(null, null, null, null, null, null, null, null, null);
    }

    static ImportUnitRoleRowBuilder unitRoleRow() {
        return new ImportUnitRoleRowBuilder(null, null, null, null, null, null, null, null, null, null);
    }
}

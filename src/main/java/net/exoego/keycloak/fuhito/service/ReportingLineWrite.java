package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a reporting line.
 *
 * @param isCreation true for a new line, false for a change
 * @param suffix the end of the path after the ID, for example {@code /end}, or an empty text
 * @param state the line after the write
 */
public record ReportingLineWrite(boolean isCreation, String suffix, ReportingLine state) implements Write {

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_REPORTING_LINE;
    }

    @Override
    public String resourceId() {
        return state.id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/reporting-lines/" + resourceId() + suffix;
    }
}

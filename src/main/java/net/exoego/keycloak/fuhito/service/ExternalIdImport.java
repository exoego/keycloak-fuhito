package net.exoego.keycloak.fuhito.service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow.ResourceKind;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.AnyResourceId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;

/**
 * The IDs that systems have for resources, of one document. A row is matched by type of resource, resource, and
 * source. Another external ID replaces the stored one, and null removes it. A row that leaves it out keeps it.
 */
final class ExternalIdImport {

    static final String EXTERNAL_IDS = "externalIds";

    private final ExternalIdService externalIds;
    private final RealmKindService refKinds;
    private final SourceSystem defaultSource;
    private final ImportReport report;
    private final Set<String> seen = new HashSet<>();
    private final Runnable rowDone;

    ExternalIdImport(ExternalIdService externalIds, RealmKindService refKinds, SourceSystem defaultSource,
            ImportReport report, Runnable rowDone) {
        this.rowDone = rowDone;
        this.externalIds = externalIds;
        this.refKinds = refKinds;
        this.defaultSource = defaultSource;
        this.report = report;
    }

    void applyRows(List<ImportExternalIdRow> rows) {
        report.startList(EXTERNAL_IDS);
        for (int i = 0; i < rows.size(); i++) {
            try {
                report.countRow(EXTERNAL_IDS, applyRow(EmptyValues.checkedRow(rows.get(i))));
            } catch (FuhitoException e) {
                report.addError(EXTERNAL_IDS, i, e);
            }
            rowDone.run();
        }
    }

    private Outcome applyRow(ImportExternalIdRow row) {
        String kind = Checks.requiredValue("resourceType", row.resourceType());
        AnyResourceId resourceId = Checks.requiredValue("resourceId", row.resourceId());
        SourceSystem source = row.source() == null ? defaultSource : SourceSystem.ofField("source", row.source());
        String value = row.externalId();
        if (!seen.add(kind + "\u0000" + resourceId + "\u0000" + source)) {
            throw FuhitoException.invalidValue("import.duplicate_row",
                    Map.of("externalId", Objects.requireNonNullElse(value, resourceId)));
        }
        ResourceKind resourceKind = ResourceKind.ofField("resourceType", kind);
        Optional<ExternalIdService.View> stored = externalIds.listOfResource(resourceKind, resourceId).stream()
                .filter(view -> view.source().equals(source))
                .findFirst();
        if (!row.givesKey("externalId", value)) {
            return Outcome.UNCHANGED;
        }
        if (value == null) {
            if (stored.isEmpty()) {
                return Outcome.UNCHANGED;
            }
            ExternalIdService.View removed = externalIds.removeExternalId(resourceKind, resourceId, source);
            report.addWrite(ExternalIdsWrite.ofWritten(removed, externalIds, refKinds));
            return Outcome.CHANGED;
        }
        if (stored.isPresent() && stored.get().externalId().value().equals(value)) {
            return Outcome.UNCHANGED;
        }
        ExternalIdService.Put put = externalIds.putExternalId(resourceKind, resourceId, source,
                ExternalId.ofField("externalId", value));
        report.addWrite(ExternalIdsWrite.ofWritten(put.view(), externalIds, refKinds));
        return put.created() ? Outcome.CREATED : Outcome.CHANGED;
    }
}

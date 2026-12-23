package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * The change orders of one document. A row is matched by source and external ID, or by ID. A row of a stored order
 * changes the values that it gives. The announcement is a fact of its own and is not part of a row.
 */
final class ChangeOrderImport {

    static final String CHANGE_ORDERS = "changeOrders";

    private final ChangeOrderService orders;
    private final UserDirectory users;
    private final ExternalIdService externalIds;
    private final LocalDate effectiveDate;
    private final SourceSystem defaultSource;
    private final ImportReport report;
    private final ImportMatch<ChangeOrderId> match;
    private final Runnable rowDone;

    ChangeOrderImport(ChangeOrderService orders, UserDirectory users, ExternalIdService externalIds,
            LocalDate effectiveDate, SourceSystem defaultSource, ImportReport report, Runnable rowDone) {
        this.rowDone = rowDone;
        this.orders = orders;
        this.users = users;
        this.externalIds = externalIds;
        this.effectiveDate = effectiveDate;
        this.defaultSource = defaultSource;
        this.report = report;
        this.match = new ImportMatch<>(externalIds, IdKind.CHANGE_ORDER);
    }

    void applyRows(List<ImportChangeOrderRow> rows) {
        report.startList(CHANGE_ORDERS);
        for (int i = 0; i < rows.size(); i++) {
            try {
                report.countRow(CHANGE_ORDERS, applyRow(EmptyValues.checkedRow(rows.get(i))));
            } catch (FuhitoException e) {
                report.addError(CHANGE_ORDERS, i, e);
            }
            rowDone.run();
        }
    }

    private Outcome applyRow(ImportChangeOrderRow row) {
        SourceSystem source = row.source() == null ? defaultSource : SourceSystem.ofField("source", row.source());
        Optional<ChangeOrder> stored = match.findStored(source, row.id(),
                ExternalId.ofOptionalField("externalId", row.externalId()),
                id -> orders.findChangeOrder(id).isPresent())
                .map(orders::getChangeOrder);
        UserId approver = userId(row.approverUserId(), row.approverUsername(), "approverUserId");
        UserId requester = userId(row.requesterUserId(), row.requesterUsername(), "requesterUserId");
        if (stored.isEmpty()) {
            ChangeOrderValues values = new ChangeOrderValues(row.number(), row.kind(), row.title(), row.note(),
                    row.orderDate(), row.effectiveDate() == null ? effectiveDate : row.effectiveDate(), approver,
                    requester, row.externalReference(), orgUnitId(row, source, null));
            report.addWrite(new ChangeOrderWrite(true,
                    match.createWithId(source, ExternalId.ofOptionalField("externalId", row.externalId()),
                    () -> orders.createChangeOrder(values), order -> order.id())));
            return Outcome.CREATED;
        }
        ChangeOrder before = stored.get();
        ImportMatch.checkSource(before.id(), null, row.source(), row.externalId(), row.orgUnitExternalId());
        // A row that leaves out both keys of a user keeps the stored user. An effective date that the row clears is
        // the one of the import, as for a new order.
        boolean keepsApprover = !row.givesKey("approverUserId", row.approverUserId())
                && !row.givesKey("approverUsername", row.approverUsername());
        boolean keepsRequester = !row.givesKey("requesterUserId", row.requesterUserId())
                && !row.givesKey("requesterUsername", row.requesterUsername());
        LocalDate date = row.givenOr("effectiveDate", row.effectiveDate(), before.effectiveDate());
        ChangeOrderValues values = new ChangeOrderValues(row.givenOr("number", row.number(), before.number()),
                row.givenOr("kind", row.kind(), before.kind()), row.givenOr("title", row.title(), before.title()),
                row.givenOr("note", row.note(), before.note()),
                row.givenOr("orderDate", row.orderDate(), before.orderDate()), date == null ? effectiveDate : date,
                keepsApprover ? before.approverUserId() : approver,
                keepsRequester ? before.requesterUserId() : requester,
                row.givenOr("externalReference", row.externalReference(), before.externalReference()),
                orgUnitId(row, source, before.orgUnitId()));
        boolean same = Objects.equals(before.number(), values.number())
                && Objects.equals(before.kind(), values.kind())
                && before.title().equals(Checks.requiredName("title", values.title()))
                && Objects.equals(before.note(), values.note())
                && Objects.equals(before.orderDate(), values.orderDate())
                && before.effectiveDate().equals(values.effectiveDate())
                && Objects.equals(before.approverUserId(), values.approverUserId())
                && Objects.equals(before.requesterUserId(), values.requesterUserId())
                && Objects.equals(before.externalReference(), values.externalReference())
                && Objects.equals(before.orgUnitId(), values.orgUnitId());
        if (same) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new ChangeOrderWrite(false, orders.updateChangeOrder(before.id(), values)));
        return Outcome.CHANGED;
    }

    // A row that leaves out both keys keeps the stored unit.
    private OrgUnitId orgUnitId(ImportChangeOrderRow row, SourceSystem source, OrgUnitId stored) {
        if (row.orgUnitExternalId() == null) {
            return row.orgUnitId() != null || row.isNull("orgUnitId") || row.isNull("orgUnitExternalId")
                    ? row.orgUnitId() : stored;
        }
        if (row.orgUnitId() != null) {
            throw FuhitoException.invalidValue("import.org_unit_twice",
                    Map.of("orgUnitExternalId", row.orgUnitExternalId(), "orgUnitId", row.orgUnitId()));
        }
        return externalIds.resourceForWrite(IdKind.ORG_UNIT, source,
                ExternalId.ofOptionalField("orgUnitExternalId", row.orgUnitExternalId()))
                .orElseThrow(() -> FuhitoException.invalidValue("import.org_unit_unknown",
                        Map.of("orgUnitExternalId", row.orgUnitExternalId())));
    }

    private UserId userId(String userId, String username, String field) {
        if (userId != null && username != null) {
            throw FuhitoException.invalidValue("import.user_twice", Map.of("field", field));
        }
        if (username == null) {
            return KeycloakId.ofText(userId, UserId::new);
        }
        return users.findIdByUsername(username).orElseThrow(() -> FuhitoException.invalidValue(
                "import.username_unknown", Map.of("username", username)));
    }
}

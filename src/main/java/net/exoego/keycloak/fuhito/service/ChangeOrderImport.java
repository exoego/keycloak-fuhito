package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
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
    private final LocalDate effectiveDate;
    private final String defaultSource;
    private final ImportReport report;
    private final ImportMatch match;
    private final Runnable rowDone;

    ChangeOrderImport(ChangeOrderService orders, UserDirectory users, ExternalIdService externalIds,
            LocalDate effectiveDate, String defaultSource, ImportReport report, Runnable rowDone) {
        this.rowDone = rowDone;
        this.orders = orders;
        this.users = users;
        this.effectiveDate = effectiveDate;
        this.defaultSource = defaultSource;
        this.report = report;
        this.match = new ImportMatch(externalIds, ExternalId.ResourceKind.CHANGE_ORDER);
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
        String source = Checks.requiredCode("source", row.source() == null ? defaultSource : row.source());
        Optional<ChangeOrder> stored = match.findStored(source, row.id(), row.externalId(),
                id -> orders.findChangeOrder(id).isPresent()).map(orders::getChangeOrder);
        String approver = userId(row.approverUserId(), row.approverUsername(), "approverUserId");
        String requester = userId(row.requesterUserId(), row.requesterUsername(), "requesterUserId");
        if (stored.isEmpty()) {
            ChangeOrderValues values = new ChangeOrderValues(row.number(), row.kind(), row.title(), row.note(),
                    Checks.optionalDate("orderDate", row.orderDate()), row.effectiveDate() == null ? effectiveDate
                            : Checks.optionalDate("effectiveDate", row.effectiveDate()),
                    approver, requester, row.externalReference());
            report.addWrite(new ChangeOrderWrite(true, match.createWithId(source, row.externalId(),
                    () -> orders.createChangeOrder(values), ChangeOrder::id)));
            return Outcome.CREATED;
        }
        ChangeOrder before = stored.get();
        ImportMatch.checkSource(before.id(), null, row.source(), row.externalId());
        // A row that leaves out both keys of a user keeps the stored user. An effective date that the row clears is
        // the one of the import, as for a new order.
        boolean keepsApprover = !row.givesKey("approverUserId", row.approverUserId())
                && !row.givesKey("approverUsername", row.approverUsername());
        boolean keepsRequester = !row.givesKey("requesterUserId", row.requesterUserId())
                && !row.givesKey("requesterUsername", row.requesterUsername());
        String date = row.givenOr("effectiveDate", row.effectiveDate(), before.effectiveDate().toString());
        ChangeOrderValues values = new ChangeOrderValues(row.givenOr("number", row.number(), before.number()),
                row.givenOr("kind", row.kind(), before.kind()), row.givenOr("title", row.title(), before.title()),
                row.givenOr("note", row.note(), before.note()),
                Checks.optionalDate("orderDate",
                        row.givenOr("orderDate", row.orderDate(), Objects.toString(before.orderDate(), null))),
                date == null ? effectiveDate : Checks.optionalDate("effectiveDate", date),
                keepsApprover ? before.approverUserId() : approver,
                keepsRequester ? before.requesterUserId() : requester,
                row.givenOr("externalReference", row.externalReference(), before.externalReference()));
        boolean same = Objects.equals(before.number(), values.number())
                && Objects.equals(before.kind(), values.kind())
                && before.title().equals(Checks.requiredName("title", values.title()))
                && Objects.equals(before.note(), values.note())
                && Objects.equals(before.orderDate(), values.orderDate())
                && before.effectiveDate().equals(values.effectiveDate())
                && Objects.equals(before.approverUserId(), values.approverUserId())
                && Objects.equals(before.requesterUserId(), values.requesterUserId())
                && Objects.equals(before.externalReference(), values.externalReference());
        if (same) {
            return Outcome.UNCHANGED;
        }
        report.addWrite(new ChangeOrderWrite(false, orders.updateChangeOrder(before.id(), values)));
        return Outcome.CHANGED;
    }

    private String userId(String userId, String username, String field) {
        if (userId != null && username != null) {
            throw FuhitoException.invalidValue("import.user_twice", Map.of("field", field));
        }
        if (username == null) {
            return userId;
        }
        return users.findIdByUsername(username).orElseThrow(() -> FuhitoException.invalidValue(
                "import.username_unknown", Map.of("username", username)));
    }
}

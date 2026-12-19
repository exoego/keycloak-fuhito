package net.exoego.keycloak.fuhito.domain;

/**
 * A link from an assignment to a manager, for a period.
 *
 * @param id the ID
 * @param assignmentId the ID of the assignment of the person who reports
 * @param managerPersonId the ID of the person who is the manager
 * @param managerUserId the ID of the Keycloak user that the manager is linked to, or null. It is read from the
 *        person.
 * @param kind solid or dotted
 * @param period the dates when the link holds
 * @param version the number that each write of the resource counts up. A new resource has 1.
 */
public record ReportingLine(ReportingLineId id, AssignmentId assignmentId, PersonId managerPersonId,
        UserId managerUserId, LineKind kind, ValidPeriod period, long version) {

    /**
     * The kind of a reporting line.
     */
    public enum LineKind {
        /** The main manager. An assignment has at most one at a time. */
        SOLID,
        /** A further manager, for example of a project. An assignment can have many. */
        DOTTED
    }

    /**
     * Returns this line with another period.
     *
     * @param newPeriod the new period
     * @return the line with the new period
     */
    public ReportingLine withPeriod(ValidPeriod newPeriod) {
        return new ReportingLine(id, assignmentId, managerPersonId, managerUserId, kind, newPeriod, version);
    }
}

package net.exoego.keycloak.fuhito.domain;

/**
 * The kinds of reference items. Each realm defines its own items for each kind.
 */
public enum RefKind {

    /**
     * The kind of an org unit, for example "hospital" or "department".
     */
    UNIT_TYPE,

    /**
     * A managerial or functional title held in an assignment, for example "director".
     */
    JOB_TITLE,

    /**
     * The profession or kind of work in an assignment, for example "physician" or "clerk".
     */
    OCCUPATION,

    /**
     * The category of a period of service contract, for example "full-time" or "temporary".
     */
    EMPLOYMENT_TYPE,

    /**
     * A rank level used for pay or seniority.
     */
    GRADE,

    /**
     * Why a period of service ended, for example "resignation".
     */
    END_REASON,

    /**
     * How an assignment is held, for example "regular", "acting", or "support".
     */
    ASSIGNMENT_KIND,

    /**
     * A kind of license or certificate, for example "physician license".
     */
    QUALIFICATION,

    /**
     * Why a person is on leave, for example "parental leave" or "sick leave".
     */
    LEAVE_REASON,

    /**
     * A role over an org unit that is not membership, for example "HR contact" or "expense approver".
     */
    UNIT_ROLE,

    /**
     * The site where a person works, for example an office, a plant, a store, or home.
     */
    WORK_LOCATION,

    /**
     * The accounting unit that bears the cost of a person.
     */
    COST_CENTER,

    /**
     * An employer outside the realm, for example a staffing agency or a contractor.
     */
    EXTERNAL_EMPLOYER;

    /**
     * Gives the code of the kind, which is its name.
     *
     * @return the code
     */
    public RefKindCode kindCode() {
        return new RefKindCode(name());
    }
}

package net.exoego.keycloak.fuhito.domain;

/**
 * The code of an item of one of the fixed kinds of reference data. The code knows its kind, so a call that takes it
 * needs no kind beside it.
 *
 * @param <T> the type of the code itself
 */
public sealed interface RefItemCode<T extends RefItemCode<T>> permits AssignmentKindCode, CostCenterCode,
        EmploymentTypeCode, EndReasonCode, ExternalEmployerCode, GradeCode, JobTitleCode, LeaveReasonCode,
        OccupationCode, QualificationKindCode, UnitRoleCode, UnitTypeCode, WorkLocationCode {

    /**
     * Gives the text of the code.
     *
     * @return the code
     */
    // sloplint-allow(custom/one-word-method): a record of a code implements it with its component
    String value();

    /**
     * Gives the kind of this code, which also makes a code of the same type from its text.
     *
     * @return the kind of this code
     */
    CodeKind<T> codeKind();

    /**
     * Gives the kind of reference data of this code.
     *
     * @return the kind of reference data
     */
    default RefKind refKind() {
        return codeKind().refKind();
    }

    /**
     * Requires the form of a code.
     *
     * @param value the text
     * @throws IllegalArgumentException when the text is not a code
     */
    static void requireForm(String value) {
        if (!Checks.isCode(value)) {
            throw new IllegalArgumentException("Not a code");
        }
    }

    /**
     * Gives the text of a code.
     *
     * @param code the code, or null
     * @return the text, or null when there is no code
     */
    static String textOf(RefItemCode<?> code) {
        return code == null ? null : code.value();
    }
}

package net.exoego.keycloak.fuhito.domain;

import java.util.function.Function;

/**
 * A fixed kind of reference data with the type of its codes. It makes a code of the type from a text, and gives the
 * code of a stored item as that type.
 *
 * @param <T> the type of the codes of the kind
 */
public final class CodeKind<T extends RefItemCode<T>> {

    public static final CodeKind<UnitTypeCode> UNIT_TYPE = new CodeKind<>(RefKind.UNIT_TYPE, UnitTypeCode::new);
    public static final CodeKind<JobTitleCode> JOB_TITLE = new CodeKind<>(RefKind.JOB_TITLE, JobTitleCode::new);
    public static final CodeKind<OccupationCode> OCCUPATION = new CodeKind<>(RefKind.OCCUPATION, OccupationCode::new);
    public static final CodeKind<EmploymentTypeCode> EMPLOYMENT_TYPE =
            new CodeKind<>(RefKind.EMPLOYMENT_TYPE, EmploymentTypeCode::new);
    public static final CodeKind<GradeCode> GRADE = new CodeKind<>(RefKind.GRADE, GradeCode::new);
    public static final CodeKind<EndReasonCode> END_REASON = new CodeKind<>(RefKind.END_REASON, EndReasonCode::new);
    public static final CodeKind<AssignmentKindCode> ASSIGNMENT_KIND =
            new CodeKind<>(RefKind.ASSIGNMENT_KIND, AssignmentKindCode::new);
    public static final CodeKind<QualificationKindCode> QUALIFICATION =
            new CodeKind<>(RefKind.QUALIFICATION, QualificationKindCode::new);
    public static final CodeKind<LeaveReasonCode> LEAVE_REASON =
            new CodeKind<>(RefKind.LEAVE_REASON, LeaveReasonCode::new);
    public static final CodeKind<UnitRoleCode> UNIT_ROLE = new CodeKind<>(RefKind.UNIT_ROLE, UnitRoleCode::new);
    public static final CodeKind<WorkLocationCode> WORK_LOCATION =
            new CodeKind<>(RefKind.WORK_LOCATION, WorkLocationCode::new);
    public static final CodeKind<CostCenterCode> COST_CENTER = new CodeKind<>(RefKind.COST_CENTER, CostCenterCode::new);
    public static final CodeKind<ExternalEmployerCode> EXTERNAL_EMPLOYER =
            new CodeKind<>(RefKind.EXTERNAL_EMPLOYER, ExternalEmployerCode::new);

    private final RefKind refKind;
    private final Function<String, T> type;

    private CodeKind(RefKind refKind, Function<String, T> type) {
        this.refKind = refKind;
        this.type = type;
    }

    /**
     * Gives the kind of reference data.
     *
     * @return the kind of reference data
     */
    public RefKind refKind() {
        return refKind;
    }

    /**
     * Makes a code from the text of a field of a request.
     *
     * @param field the name of the field, for the error
     * @param text the text
     * @return the code
     * @throws FuhitoException when the text is missing or is not a code
     */
    public T ofField(String field, String text) {
        return type.apply(Checks.requiredCode(field, text));
    }

    /**
     * Makes a code from the text of a field of a request that may have none.
     *
     * @param field the name of the field, for the error
     * @param text the text, or null
     * @return the code, or null when there is no text
     * @throws FuhitoException when the text is not a code
     */
    public T ofOptionalField(String field, String text) {
        return text == null ? null : ofField(field, text);
    }

    /**
     * Gives the code of a stored item of this kind.
     *
     * @param item the item, or null
     * @return the code, or null when there is no item
     * @throws IllegalArgumentException when the item is of another kind
     */
    public T codeOf(RefItem item) {
        return item == null ? null : codeOf(item.kind(), item.code());
    }

    /**
     * Gives the code of a stored item of this kind, from its kind and its code.
     *
     * @param kind the stored kind of the item
     * @param code the stored code of the item
     * @return the code
     * @throws IllegalArgumentException when the item is of another kind
     */
    public T codeOf(RefKindCode kind, AnyRefItemCode code) {
        if (!kind.isCodeOf(refKind)) {
            throw new IllegalArgumentException("An item of " + kind + " is not one of " + refKind);
        }
        return type.apply(code.value());
    }
}

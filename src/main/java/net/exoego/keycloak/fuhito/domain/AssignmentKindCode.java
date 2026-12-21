package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The code of a kind of assignment, an item of reference data.
 *
 * @param value the code
 */
public record AssignmentKindCode(String value) implements RefItemCode<AssignmentKindCode> {

    /**
     * Takes the text of a code.
     *
     * @param value the code
     * @throws IllegalArgumentException when the text is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public AssignmentKindCode {
        RefItemCode.requireForm(value);
    }

    @Override
    @JsonValue
    public String value() {
        return value;
    }

    // A message or a log line joins the code as its text.
    @Override
    public String toString() {
        return value;
    }

    @Override
    public CodeKind<AssignmentKindCode> codeKind() {
        return CodeKind.ASSIGNMENT_KIND;
    }
}

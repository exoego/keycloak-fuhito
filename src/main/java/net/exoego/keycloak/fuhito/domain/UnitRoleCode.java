package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The code of a role over an org unit, an item of reference data.
 *
 * @param value the code
 */
public record UnitRoleCode(String value) implements RefItemCode<UnitRoleCode> {

    /**
     * Takes the text of a code.
     *
     * @param value the code
     * @throws IllegalArgumentException when the text is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public UnitRoleCode {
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
    public CodeKind<UnitRoleCode> codeKind() {
        return CodeKind.UNIT_ROLE;
    }
}

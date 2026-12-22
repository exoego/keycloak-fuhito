package net.exoego.keycloak.fuhito.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The code of a cost center, an item of reference data.
 *
 * @param value the code
 */
@Schema(type = SchemaType.STRING, maxLength = 64, pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
public record CostCenterCode(String value) implements RefItemCode<CostCenterCode> {

    /**
     * Takes the text of a code.
     *
     * @param value the code
     * @throws IllegalArgumentException when the text is not a code
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public CostCenterCode {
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
    public CodeKind<CostCenterCode> codeKind() {
        return CodeKind.COST_CENTER;
    }
}

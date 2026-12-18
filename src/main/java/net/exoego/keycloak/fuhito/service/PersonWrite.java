package net.exoego.keycloak.fuhito.service;

import java.util.List;

import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;

/**
 * A write of a person.
 *
 * @param isCreation true for a new person, false for a change
 * @param state the person after the write
 * @param propagatedChanges the records of the person whose read the write changed
 */
public record PersonWrite(boolean isCreation, PersonView state,
        List<PropagatedChange> propagatedChanges) implements Write {

    /**
     * Makes the write of a person that was created for a Keycloak user that a row named.
     *
     * @param state the new person
     */
    public PersonWrite(PersonView state) {
        this(true, state, List.of());
    }

    @Override
    public ResourceType resourceType() {
        return ResourceType.FUHITO_PERSON;
    }

    @Override
    public String resourceId() {
        return state.person().id().value();
    }

    @Override
    public String resourcePath() {
        return "fuhito/people/" + resourceId();
    }
}

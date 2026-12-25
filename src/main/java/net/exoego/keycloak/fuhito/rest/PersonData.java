package net.exoego.keycloak.fuhito.rest;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.rest.UsersResource.MaskRepresentation;
import net.exoego.keycloak.fuhito.service.OrgUnitAccess;
import net.exoego.keycloak.fuhito.service.PersonService;
import net.exoego.keycloak.fuhito.service.PersonMaskingService;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import net.exoego.keycloak.fuhito.store.WriteScopes;

/**
 * Masks and erases the personal data of one person, and records it.
 */
final class PersonData {

    private static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_PERSON_DATA;

    private final RequestContext context;
    private final PersonMaskingService masking;
    private final UserDirectory users;
    private final Consumer<PersonId> erase;
    private final PersonService people;
    private final WriteScopes scopes;
    private final OrgUnitAccess access;

    // sloplint-allow(custom/too-many-params): each parameter is a collaborator of its own type, so no two can swap
    PersonData(RequestContext context, PersonMaskingService masking, UserDirectory users, Consumer<PersonId> erase,
            PersonService people, WriteScopes scopes, OrgUnitAccess access) {
        this.access = access;
        this.scopes = scopes;
        this.context = context;
        this.masking = masking;
        this.users = users;
        this.erase = erase;
        this.people = people;
    }

    UserId userOf(PersonId personId) {
        return scopes.userOfPerson(personId).orElse(null);
    }

    MaskRepresentation maskPerson(Person person, boolean clearKeycloakName, UserId lockedUserId) {
        // The user was read before the locks. A restore keeps the versions of its export, so it can link the person
        // to another user since then and keep the version.
        if (clearKeycloakName && !Objects.equals(person.userId(), lockedUserId)) {
            throw FuhitoException.dataConflict("version.conflict", Map.of());
        }
        if (clearKeycloakName && person.userId() != null) {
            context.requireManageUser(person.userId());
        }
        PersonId id = person.id();
        access.requireResource(id);
        String maskedAt = masking.maskPerson(id).toString();
        boolean cleared = clearKeycloakName && person.userId() != null && users.clearName(person.userId());
        var mask = new MaskRepresentation(id.value(), people.getPerson(id).person().version(),
                KeycloakId.textOf(person.userId()),
                maskedAt, cleared);
        context.recordChange(Change.UPDATE, RESOURCE_TYPE, id.value(), "fuhito/people/" + id + "/mask", mask);
        return mask;
    }

    // The entry is an update, as the one of a mask is. A delete tells of an erase.
    MaskRepresentation unmaskPerson(PersonId personId) {
        access.requireResource(personId);
        masking.unmaskPerson(personId);
        Person person = people.getPerson(personId).person();
        var mask = new MaskRepresentation(personId.value(), person.version(), KeycloakId.textOf(person.userId()),
                null, false);
        context.recordChange(Change.UPDATE, RESOURCE_TYPE, personId.value(),
                "fuhito/people/" + personId + "/mask", mask);
        return mask;
    }

    void erasePerson(PersonId personId) {
        access.requireResource(personId);
        erase.accept(personId);
        // The entry says that data was erased and by whom. It has nothing about the person but the ID.
        context.recordChange(Change.DELETE, RESOURCE_TYPE, personId.value(),
                "fuhito/people/" + personId + "/data", null);
    }

    // sloplint-allow(slop/passthrough-wrapper): the callers would get mask writes that skip the change record
    Optional<Instant> maskedAt(PersonId personId) {
        return masking.maskedAt(personId);
    }
}

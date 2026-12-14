package net.exoego.keycloak.fuhito.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The masked people of a test, and the records that belong to them. */
final class MaskedOnly implements MaskedPeople {

    private final Set<String> people;
    private final Map<String, String> records = new HashMap<>();

    MaskedOnly(String... people) {
        this.people = Set.of(people);
    }

    MaskedOnly withRecord(ExternalId.ResourceKind kind, String resourceId, String personId) {
        records.put(kind + " " + resourceId, personId);
        return this;
    }

    /** The checks of a caller that may write for every system. */
    Guards toGuards() {
        return new Guards(SourceAccess.ANY, this, RemovedIds.NONE, ErasedUsers.NONE);
    }

    @Override
    public boolean isMasked(String personId) {
        return people.contains(personId);
    }

    @Override
    public Optional<String> ownerOf(ExternalId.ResourceKind kind, String resourceId) {
        return (kind == ExternalId.ResourceKind.PERSON ? Optional.of(resourceId)
                : Optional.ofNullable(records.get(kind + " " + resourceId))).filter(people::contains);
    }

    /** The person and the field of a write that a mask refuses. */
    static String refusedField(Runnable write) {
        FuhitoException refused = assertThrows(FuhitoException.class, write::run);
        assertEquals("person.masked", refused.errorCode());
        assertEquals(FuhitoException.Reason.CONFLICT, refused.failureReason());
        return refused.messageParams().get("id") + " " + refused.messageParams().get("field");
    }
}

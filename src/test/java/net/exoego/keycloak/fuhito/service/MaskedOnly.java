package net.exoego.keycloak.fuhito.service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.ResourceId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The masked people of a test, and the records that belong to them. */
final class MaskedOnly implements MaskedPeople {

    private final Set<PersonId> people;
    private final Map<ResourceId<?>, PersonId> records = new HashMap<>();

    MaskedOnly(String... people) {
        this(Arrays.stream(people).map(TestIds::personId).toArray(PersonId[]::new));
    }

    MaskedOnly(PersonId... people) {
        this.people = Set.of(people);
    }

    MaskedOnly withRecord(ResourceId<?> resourceId, String person) {
        records.put(resourceId, TestIds.personId(person));
        return this;
    }

    /** The checks of a caller that may write for every system. */
    Guards toGuards() {
        return new Guards(SourceAccess.ANY, OrgUnitAccess.ANY, this, RemovedIds.NONE, ErasedUsers.NONE);
    }

    @Override
    public boolean isMasked(PersonId personId) {
        return people.contains(personId);
    }

    @Override
    public Optional<PersonId> ownerOf(ResourceId<?> resourceId) {
        return (resourceId instanceof PersonId personId ? Optional.of(personId)
                : Optional.ofNullable(records.get(resourceId))).filter(people::contains);
    }

    /** The person and the field of a write that a mask refuses. */
    static String refusedField(Runnable write) {
        FuhitoException refused = assertThrows(FuhitoException.class, write::run);
        assertEquals("person.masked", refused.errorCode());
        assertEquals(FuhitoException.Reason.CONFLICT, refused.failureReason());
        return TestIds.personName(refused.messageParams().get("id")) + " " + refused.messageParams().get("field");
    }
}

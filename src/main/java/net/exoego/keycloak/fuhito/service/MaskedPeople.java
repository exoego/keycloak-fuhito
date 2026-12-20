package net.exoego.keycloak.fuhito.service;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.PersonId;

/**
 * Tells whose data is masked. A masked person takes no value that a mask clears, and neither does a record of the
 * person. So a person with the time of a mask holds none of them, until the mask is taken away.
 */
public interface MaskedPeople {

    /**
     * Knows no masked person.
     */
    MaskedPeople NONE = new MaskedPeople() {
        @Override
        public boolean isMasked(PersonId personId) {
            return false;
        }

        @Override
        public Optional<PersonId> ownerOf(ExternalIdRow.ResourceKind kind, String resourceId) {
            return Optional.empty();
        }
    };

    /**
     * Tells whether the data of a person is masked.
     *
     * @param personId the ID of the person
     * @return whether it is masked
     */
    boolean isMasked(PersonId personId);

    /**
     * Finds the masked person that a record belongs to. A period of service, an assignment, a qualification, and a role
     * over an org unit belong to one person. A reporting line belongs to the person who reports and to the manager.
     *
     * @param kind the kind of the record
     * @param resourceId the ID of the record
     * @return the ID of the masked person, or empty when the record belongs to none
     */
    Optional<PersonId> ownerOf(ExternalIdRow.ResourceKind kind, String resourceId);

    /**
     * Requires that a write gives a person no value that a mask clears, unless the data of the person is not
     * masked.
     *
     * @param personId the ID of the person
     * @param field the name of the field of the request
     * @param value the value that the write gives, or null, an empty map, or an empty collection for none
     * @throws FuhitoException when the write gives a value and the data of the person is masked
     */
    default void requireNone(PersonId personId, String field, Object value) {
        if (!hasNoValue(value) && isMasked(personId)) {
            throw refusedError(personId, field);
        }
    }

    /**
     * Requires that a write gives a stored record no value that a mask clears, unless the record belongs to no
     * masked person.
     *
     * @param kind the kind of the record
     * @param resourceId the ID of the record
     * @param field the name of the field of the request
     * @param value the value that the write gives, or null, an empty map, or an empty collection for none
     * @throws FuhitoException when the write gives a value and the record belongs to a masked person
     */
    default void requireNone(ExternalIdRow.ResourceKind kind, String resourceId, String field, Object value) {
        if (!hasNoValue(value)) {
            ownerOf(kind, resourceId).ifPresent(personId -> {
                throw refusedError(personId, field);
            });
        }
    }

    private static boolean hasNoValue(Object value) {
        return value == null || (value instanceof Map<?, ?> map && map.isEmpty())
                || (value instanceof Collection<?> collection && collection.isEmpty());
    }

    private static FuhitoException refusedError(PersonId personId, String field) {
        return FuhitoException.dataConflict("person.masked", Map.of("id", personId, "field", field));
    }
}

package net.exoego.keycloak.fuhito.jpa;

import com.google.errorprone.annotations.CompileTimeConstant;
import java.time.Instant;
import java.util.Map;
import java.util.stream.IntStream;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.RealmId;

/**
 * The people whose record has no names. The read of such a person gives the first name and the last name of its
 * Keycloak user, joined in the order of the realm. This reads the users from the tables of Keycloak, which do not
 * hold a user that only a user storage provider has.
 */
public final class PeopleNamedByUsers {

    // The characters that String.strip() takes off both ends of a part of the name.
    private static final String SPACES = IntStream.rangeClosed(0, Character.MAX_CODE_POINT)
            .filter(Character::isWhitespace)
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString();

    // A read with one part, or with the same part twice, stays the same in either order.
    private static final QueryText REORDERED = QueryText.ofTemplate("""
            select p.id as id from PersonEntity p, UserEntity u
            where u.id = p.userId and p.realmId = :realmId and u.realmId = :realmId
            and not exists (select 1 from PersonNameEntity n where n.personId = p.id)
            and %1$s <> '' and %2$s <> '' and %1$s <> %2$s""",
                    strippedText("u.firstName"), strippedText("u.lastName"));

    private PeopleNamedByUsers() {
    }

    /**
     * Counts up the version of each person whose read changes when the order of the first name and the last name
     * changes, and adds a propagated change of each. A few statements do it for the whole realm. The caller locked
     * the realm alone.
     *
     * @param em the entity manager of the transaction
     * @param realmId the ID of the realm
     * @param recordedAt when the order changed
     * @param cause what changed the order
     * @return the number of people
     */
    public static int propagateNameOrder(EntityManager em, RealmId realmId, Instant recordedAt,
            ChangeLogEntry.Cause cause) {
        // The session must not keep a copy of a row that the statements change.
        JpaLongWrite.flushAndDetach(em, PersonEntity.class::isInstance);
        long last = new JpaChangeLogStore(em, realmId).appendPropagated(recordedAt, DerivedValue.PERSON_NAME, cause,
                REORDERED, Map.of("spaces", SPACES));
        // The count-up takes the people from the new entries. So both have the same people, also when Keycloak
        // changed the name of a user in between.
        return em.createQuery("""
                        update PersonEntity p set p.version = p.version + 1
                        where p.realmId = :realmId and p.id in (select l.resourceId from ChangeLogEntity l
                        where l.realmId = :realmId and l.sequence > :last)""")
                .setParameter("realmId", realmId.value())
                .setParameter("last", last)
                .executeUpdate();
    }

    // JPQL trims one character only.
    private static QueryText strippedText(@CompileTimeConstant final String path) {
        return QueryText.ofTemplate("cast(sql('btrim(?, ?)', %s, :spaces) as String)", QueryText.ofConstant(path));
    }
}

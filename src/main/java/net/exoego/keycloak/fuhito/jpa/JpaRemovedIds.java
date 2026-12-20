package net.exoego.keycloak.fuhito.jpa;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ErasedUsers;
import net.exoego.keycloak.fuhito.service.RemovedIdHash;
import net.exoego.keycloak.fuhito.service.RemovedIdService;
import net.exoego.keycloak.fuhito.service.RemovedIds;

/**
 * Keeps the IDs that a mask or an erase removed, and the users whose person was erased, as hashes, for one request.
 * The first question takes one read of that hash. The second one reads every hash of the realm, so a list of writes
 * takes no read for each row. A realm with no key has no hash, and answers with the read of the key alone.
 */
public class JpaRemovedIds implements RemovedIds, ErasedUsers, RemovedIdService.Store {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EntityManager em;
    private final RealmId realmId;
    private Optional<byte[]> key;
    private final Map<String, Boolean> asked = new HashMap<>();
    private Set<String> all;

    /**
     * Creates the list of one realm.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaRemovedIds(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public boolean isRemoved(SourceSystem source, ExternalId externalId) {
        return isKnown(secret -> RemovedIdHash.ofPerson(secret, source, externalId));
    }

    @Override
    public boolean isErased(UserId userId) {
        return isKnown(secret -> RemovedIdHash.ofUser(secret, userId));
    }

    @Override
    public Optional<String> forgetId(SourceSystem source, ExternalId externalId) {
        return forgetHash(secret -> RemovedIdHash.ofPerson(secret, source, externalId));
    }

    @Override
    public Optional<String> forgetUser(UserId userId) {
        return forgetHash(secret -> RemovedIdHash.ofUser(secret, userId));
    }

    // A mask calls this before it removes the IDs that systems have for the person.
    void rememberIdsOf(PersonId personId) {
        rememberHashes(idsOf(personId));
    }

    // An erase calls this before it removes the person. A masked person stays the person of its user, so only an
    // erase remembers the user.
    void rememberErased(PersonId personId) {
        List<Function<byte[], String>> hashes = new ArrayList<>(idsOf(personId));
        em.createQuery("select p.userId from PersonEntity p where p.id = :id and p.realmId = :realmId", String.class)
                .setParameter("id", personId.value())
                .setParameter("realmId", realmId.value())
                .getResultList().stream()
                .filter(userId -> userId != null)
                .map(UserId::new)
                .forEach(userId -> hashes.add(secret -> RemovedIdHash.ofUser(secret, userId)));
        rememberHashes(hashes);
    }

    private List<Function<byte[], String>> idsOf(PersonId personId) {
        return em.createQuery("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = 'PERSON'
                        and x.resourceId = :personId""", ExternalIdEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("personId", personId.value())
                .getResultList().stream()
                .<Function<byte[], String>>map(row -> secret -> RemovedIdHash.ofPerson(secret,
                        SourceSystem.ofStored(row.source), ExternalId.ofStored(row.externalId)))
                .toList();
    }

    private void rememberHashes(List<Function<byte[], String>> hashes) {
        if (hashes.isEmpty()) {
            return;
        }
        byte[] secret = storedKey().orElseGet(this::newKey);
        for (Function<byte[], String> hash : hashes) {
            em.createQuery("""
                            insert into RemovedIdEntity (id, realmId, hash) values (:id, :realmId, :hash)
                            on conflict (realmId, hash) do nothing""")
                    .setParameter("id", UUID.randomUUID().toString())
                    .setParameter("realmId", realmId.value())
                    .setParameter("hash", hash.apply(secret))
                    .executeUpdate();
        }
        forgetAnswers();
    }

    private boolean isKnown(Function<byte[], String> hashed) {
        if (storedKey().isEmpty()) {
            return false;
        }
        String hash = hashed.apply(key.get());
        if (all == null && (asked.isEmpty() || asked.containsKey(hash))) {
            return asked.computeIfAbsent(hash, one -> findByHash(one).isPresent());
        }
        if (all == null) {
            all = new HashSet<>(em.createQuery("select r.hash from RemovedIdEntity r where r.realmId = :realmId",
                    String.class).setParameter("realmId", realmId.value()).getResultList());
        }
        return all.contains(hash);
    }

    private Optional<String> forgetHash(Function<byte[], String> hashed) {
        Optional<String> id = storedKey().flatMap(secret -> findByHash(hashed.apply(secret)));
        id.ifPresent(found -> em.createQuery("delete from RemovedIdEntity r where r.id = :id")
                .setParameter("id", found)
                .executeUpdate());
        forgetAnswers();
        return id;
    }

    private void forgetAnswers() {
        asked.clear();
        all = null;
    }

    private Optional<String> findByHash(String hash) {
        return em.createQuery("select r.id from RemovedIdEntity r where r.realmId = :realmId and r.hash = :hash",
                        String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("hash", hash)
                .getResultList().stream()
                .findFirst();
    }

    private Optional<byte[]> storedKey() {
        if (key == null) {
            key = em.createQuery("select k.secret from RemovedIdKeyEntity k where k.realmId = :realmId", String.class)
                    .setParameter("realmId", realmId.value())
                    .getResultList().stream()
                    .findFirst()
                    .map(Base64.getDecoder()::decode);
        }
        return key;
    }

    // Two requests can make the first key of a realm at the same time. The second one waits and takes the first.
    private byte[] newKey() {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        em.createQuery("""
                        insert into RemovedIdKeyEntity (realmId, secret) values (:realmId, :secret)
                        on conflict (realmId) do nothing""")
                .setParameter("realmId", realmId.value())
                .setParameter("secret", Base64.getEncoder().encodeToString(secret))
                .executeUpdate();
        key = null;
        return storedKey().orElseThrow();
    }
}

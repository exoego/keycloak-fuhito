package net.exoego.keycloak.fuhito.service;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * The hash that stands for an ID that a mask or an erase removed, or for a user whose person was erased. It is
 * HMAC-SHA256 with the key of the realm.
 * The hash is a pseudonym and no more. Who has the key and knows the form of the IDs can try each ID.
 */
public final class RemovedIdHash {

    private static final String ALGORITHM = "HmacSHA256";

    private RemovedIdHash() {
    }

    /**
     * Hashes the ID that a system has for a person.
     *
     * @param key the key of the realm
     * @param source the name of the system
     * @param externalId the ID in that system
     * @return the hash as 64 hex digits
     */
    public static String ofPerson(byte[] key, SourceSystem source, ExternalId externalId) {
        // No name of a system has a line break, so two pairs never give the same text.
        return hashOf(key, "person\n" + source.value() + "\n" + externalId);
    }

    /**
     * Hashes the ID of a Keycloak user.
     *
     * @param key the key of the realm
     * @param userId the ID of the user
     * @return the hash as 64 hex digits
     */
    public static String ofUser(byte[] key, UserId userId) {
        return hashOf(key, "user\n" + userId);
    }

    private static String hashOf(byte[] key, String text) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }
}

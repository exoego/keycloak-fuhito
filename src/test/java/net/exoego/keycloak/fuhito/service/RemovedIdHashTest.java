package net.exoego.keycloak.fuhito.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class RemovedIdHashTest {

    private static byte[] keyWith(int first) {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (first + i);
        }
        return key;
    }

    @Test
    void theHashIsHmacSha256OfTheSystemAndTheId() {
        // The value of HMAC-SHA256 with the bytes 0 to 31 as the key, over "person", "hr", and "P-1" on three lines.
        assertEquals("7606464487d7a305a76e670617ee0b3c533071cccf0ec58303be5fa6799e005e",
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("P-1")));
    }

    @Test
    void theHashOfAUserIsHmacSha256OfItsId() {
        // The value of HMAC-SHA256 with the bytes 0 to 31 as the key, over "user" and "u-1" on two lines.
        assertEquals("a861e177b798a33f753b321cf8ad85967ab2633ec7cf9482fee4a4870a91e7d0",
                RemovedIdHash.ofUser(keyWith(0), userId("u-1")));
        assertNotEquals(RemovedIdHash.ofUser(keyWith(0), userId("u-1")),
                RemovedIdHash.ofUser(keyWith(1), userId("u-1")));
        assertNotEquals(RemovedIdHash.ofUser(keyWith(0), userId("u-1")),
                RemovedIdHash.ofUser(keyWith(0), userId("u-2")));
        // A user is no ID of a system named "user".
        assertNotEquals(RemovedIdHash.ofUser(keyWith(0), userId("u-1")),
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("user"), externalId("u-1")));
    }

    @Test
    void anotherKeyAnotherSystemAndAnotherIdGiveAnotherHash() {
        Set<String> hashes = new HashSet<>(List.of(
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("P-1")),
                RemovedIdHash.ofPerson(keyWith(1), sourceSystem("hr"), externalId("P-1")),
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("payroll"), externalId("P-1")),
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("P-2")),
                // The same letters, cut at another place.
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("h"), externalId("rP-1")),
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("P-11")),
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("p-1"))));

        assertEquals(7, hashes.size());
        assertEquals(RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("P-1")),
                RemovedIdHash.ofPerson(keyWith(0), sourceSystem("hr"), externalId("P-1")));
    }
}

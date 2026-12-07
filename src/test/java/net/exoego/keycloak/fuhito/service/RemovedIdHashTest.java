package net.exoego.keycloak.fuhito.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RemovedIdHashTest {

    private static byte[] key(int first) {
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
                RemovedIdHash.ofPerson(key(0), "hr", "P-1"));
    }

    @Test
    void anotherKeyAnotherSystemAndAnotherIdGiveAnotherHash() {
        Set<String> hashes = new HashSet<>(List.of(
                RemovedIdHash.ofPerson(key(0), "hr", "P-1"),
                RemovedIdHash.ofPerson(key(1), "hr", "P-1"),
                RemovedIdHash.ofPerson(key(0), "payroll", "P-1"),
                RemovedIdHash.ofPerson(key(0), "hr", "P-2"),
                // The same letters, cut at another place.
                RemovedIdHash.ofPerson(key(0), "h", "rP-1"),
                RemovedIdHash.ofPerson(key(0), "hr", "P-1\nx"),
                RemovedIdHash.ofPerson(key(0), "hr", "p-1")));

        assertEquals(7, hashes.size());
        assertEquals(RemovedIdHash.ofPerson(key(0), "hr", "P-1"), RemovedIdHash.ofPerson(key(0), "hr", "P-1"));
    }
}

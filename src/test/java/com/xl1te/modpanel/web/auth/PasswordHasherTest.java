package com.xl1te.modpanel.web.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    @Test
    void hashVerifiesTheOriginalPassword() {
        String hash = PasswordHasher.hash("correct horse battery staple");

        assertTrue(PasswordHasher.verify("correct horse battery staple", hash));
    }

    @Test
    void wrongPasswordIsRejected() {
        String hash = PasswordHasher.hash("s3cret");

        assertFalse(PasswordHasher.verify("s3cret ", hash));
        assertFalse(PasswordHasher.verify("S3CRET", hash));
        assertFalse(PasswordHasher.verify("", hash));
    }

    @Test
    void hashDoesNotExposeThePassword() {
        String hash = PasswordHasher.hash("s3cret");

        assertNotEquals("s3cret", hash);
        assertTrue(hash.startsWith("$2"));
        assertFalse(hash.contains("s3cret"));
    }

    @Test
    void samePasswordProducesDifferentHashes() {
        String first = PasswordHasher.hash("s3cret");
        String second = PasswordHasher.hash("s3cret");

        assertNotEquals(first, second);
        assertTrue(PasswordHasher.verify("s3cret", first));
        assertTrue(PasswordHasher.verify("s3cret", second));
    }

    @Test
    void dummyHashOnlyMatchesItsOwnDummyPassword() {
        assertTrue(PasswordHasher.verify("modpanel.invalid.login.dummy", PasswordHasher.DUMMY_HASH));
        assertFalse(PasswordHasher.verify("admin123", PasswordHasher.DUMMY_HASH));
    }
}

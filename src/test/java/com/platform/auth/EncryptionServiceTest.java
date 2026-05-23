package com.platform.auth;

import com.platform.common.encryption.EncryptionService;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class EncryptionServiceTest {

    // 32-byte test key
    private final EncryptionService service = new EncryptionService(
            Base64.getEncoder().encodeToString("test-key-test-key-test-key-test!".getBytes())
    );

    @Test
    void encryptDecrypt_roundTrip() {
        String original = "user@example.com";
        byte[] ciphertext = service.encrypt(original);
        assertThat(service.decrypt(ciphertext)).isEqualTo(original);
    }

    @Test
    void encrypt_producesUniqueCiphertextsForSamePlaintext() {
        String text = "test@example.com";
        byte[] c1 = service.encrypt(text);
        byte[] c2 = service.encrypt(text);
        // IV is random — ciphertexts must differ
        assertThat(c1).isNotEqualTo(c2);
    }

    @Test
    void encrypt_nullReturnsNull() {
        assertThat(service.encrypt(null)).isNull();
        assertThat(service.decrypt(null)).isNull();
    }
}

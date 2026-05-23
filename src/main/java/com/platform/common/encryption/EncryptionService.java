package com.platform.common.encryption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM encryption for PII fields and chat messages.
 * Format: [12-byte IV][ciphertext+16-byte auth tag]
 */
@Service
public class EncryptionService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH = 128;
    private static final int AES_KEY_BYTES = 32;

    private final SecretKey masterKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public EncryptionService(@Value("${encryption.master-key}") String base64MasterKey) {
        byte[] keyBytes = Base64.getDecoder().decode(base64MasterKey);
        if (keyBytes.length != AES_KEY_BYTES) {
            throw new IllegalArgumentException("Master key must be 256 bits (32 bytes base64-encoded)");
        }
        this.masterKey = new SecretKeySpec(keyBytes, "AES");
    }

    public byte[] encrypt(String plaintext) {
        if (plaintext == null) return null;
        return encryptWithKey(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8), masterKey);
    }

    public String decrypt(byte[] ciphertext) {
        if (ciphertext == null) return null;
        byte[] plainBytes = decryptWithKey(ciphertext, masterKey);
        return new String(plainBytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Generates a new random AES-256 key for per-connection chat encryption. */
    public SecretKey generateConnectionKey() {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");
            keyGen.init(256, secureRandom);
            return keyGen.generateKey();
        } catch (Exception e) {
            throw new EncryptionException("Failed to generate connection key", e);
        }
    }

    /** Encrypts a connection key with the master key for storage. */
    public byte[] encryptConnectionKey(SecretKey connectionKey) {
        return encryptWithKey(connectionKey.getEncoded(), masterKey);
    }

    /** Decrypts a stored connection key. */
    public SecretKey decryptConnectionKey(byte[] encryptedKey) {
        byte[] keyBytes = decryptWithKey(encryptedKey, masterKey);
        return new SecretKeySpec(keyBytes, "AES");
    }

    public byte[] encryptWithConnectionKey(String plaintext, SecretKey key) {
        if (plaintext == null) return null;
        return encryptWithKey(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8), key);
    }

    public String decryptWithConnectionKey(byte[] ciphertext, SecretKey key) {
        if (ciphertext == null) return null;
        byte[] plainBytes = decryptWithKey(ciphertext, key);
        return new String(plainBytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    private byte[] encryptWithKey(byte[] plaintext, SecretKey key) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);

            return ByteBuffer.allocate(iv.length + ciphertext.length)
                    .put(iv)
                    .put(ciphertext)
                    .array();
        } catch (Exception e) {
            throw new EncryptionException("Encryption failed", e);
        }
    }

    private byte[] decryptWithKey(byte[] ivAndCiphertext, SecretKey key) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(ivAndCiphertext);
            byte[] iv = new byte[GCM_IV_LENGTH];
            buffer.get(iv);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            return cipher.doFinal(ciphertext);
        } catch (Exception e) {
            throw new EncryptionException("Decryption failed", e);
        }
    }
}

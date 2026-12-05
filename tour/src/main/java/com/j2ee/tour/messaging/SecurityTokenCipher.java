package com.j2ee.tour.messaging;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Encrypts transient delivery secrets, binding each ciphertext to its event ID. */
public final class SecurityTokenCipher {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int NONCE_LENGTH = 12;
    private final SecretKeySpec key;

    public SecurityTokenCipher(String encodedKey) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encodedKey);
        } catch (RuntimeException ignored) {
            throw new IllegalArgumentException("Security email encryption key must be base64-encoded 32 bytes");
        }
        if (bytes.length != 32) {
            throw new IllegalArgumentException("Security email encryption key must be base64-encoded 32 bytes");
        }
        this.key = new SecretKeySpec(bytes, "AES");
        java.util.Arrays.fill(bytes, (byte) 0);
    }

    public byte[] encrypt(UUID eventId, String token) {
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            RANDOM.nextBytes(nonce);
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, eventId, nonce);
            byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
        } catch (Exception ignored) {
            throw new IllegalStateException("Security email encryption failed");
        }
    }

    public String decrypt(UUID eventId, byte[] payload) {
        try {
            if (payload.length < NONCE_LENGTH + 16) throw new IllegalArgumentException();
            byte[] nonce = java.util.Arrays.copyOfRange(payload, 0, NONCE_LENGTH);
            byte[] encrypted = java.util.Arrays.copyOfRange(payload, NONCE_LENGTH, payload.length);
            return new String(cipher(Cipher.DECRYPT_MODE, eventId, nonce).doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            throw new IllegalStateException("Security email decryption failed");
        }
    }

    private Cipher cipher(int mode, UUID eventId, byte[] nonce) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(ByteBuffer.allocate(16).putLong(eventId.getMostSignificantBits())
                .putLong(eventId.getLeastSignificantBits()).array());
        return cipher;
    }
}

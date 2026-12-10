package com.j2ee.tour.messaging;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SecurityTokenCipherTest {
    private final String key = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptsWithUniqueNonceAndAuthenticatesEventIdentity() {
        var cipher = new SecurityTokenCipher(key);
        UUID id = UUID.randomUUID();
        byte[] first = cipher.encrypt(id, "synthetic-secret");
        byte[] second = cipher.encrypt(id, "synthetic-secret");
        assertThat(first).isNotEqualTo(second);
        assertThat(new String(first, StandardCharsets.ISO_8859_1)).doesNotContain("synthetic-secret");
        assertThat(cipher.decrypt(id, first)).isEqualTo("synthetic-secret");
        assertThatThrownBy(() -> cipher.decrypt(UUID.randomUUID(), first))
                .isInstanceOf(IllegalStateException.class).hasNoCause();
        first[first.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(id, first)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsMissingAndIncorrectLengthKeysWithoutExposingInput() {
        for (String invalid : Arrays.asList("", "not-base64!", Base64.getEncoder().encodeToString(new byte[16]))) {
            assertThatThrownBy(() -> new SecurityTokenCipher(invalid))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Security email encryption key must be base64-encoded 32 bytes")
                    .hasNoCause();
        }
    }
}

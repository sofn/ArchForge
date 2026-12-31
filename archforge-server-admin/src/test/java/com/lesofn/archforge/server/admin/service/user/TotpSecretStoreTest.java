package com.lesofn.archforge.server.admin.service.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.util.Base64;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

@Tag("P0")
class TotpSecretStoreTest {
    @Test
    void enabledFeatureRequiresValidMasterKeyButDisabledFeatureDoesNot() {
        ArchForgeProperties properties = new ArchForgeProperties();
        TotpSecretStore store = new TotpSecretStore(mock(JdbcTemplate.class), properties);
        store.initializeKey();
        properties.getTotp().setEnabled(true);
        assertThrows(IllegalStateException.class, store::initializeKey);
        properties.getTotp().setMasterKey("invalid");
        assertThrows(IllegalStateException.class, store::initializeKey);
    }

    @Test
    void encryptionUsesRandomNonceAndRejectsTamperingAndAnotherAccount() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getTotp().setEnabled(true);
        properties.getTotp().setMasterKey(Base64.getEncoder().encodeToString(new byte[32]));
        TotpSecretStore store = new TotpSecretStore(mock(JdbcTemplate.class), properties);
        store.initializeKey();
        String encrypted = store.encrypt(7L, "fixture-totp-secret");
        assertNotEquals(encrypted, store.encrypt(7L, "fixture-totp-secret"));
        assertEquals("fixture-totp-secret", store.decrypt(7L, encrypted));
        assertThrows(IllegalStateException.class, () -> store.decrypt(8L, encrypted));
        byte[] tampered = Base64.getDecoder().decode(encrypted);
        tampered[tampered.length - 1] ^= 1;
        assertThrows(IllegalStateException.class,
                () -> store.decrypt(7L, Base64.getEncoder().encodeToString(tampered)));
    }
}

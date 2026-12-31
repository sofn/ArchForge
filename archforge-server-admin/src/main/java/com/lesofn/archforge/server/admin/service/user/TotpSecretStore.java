package com.lesofn.archforge.server.admin.service.user;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import jakarta.annotation.PostConstruct;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Private Admin persistence. Secrets are encrypted with a separate environment master key. */
@Service
@RequiredArgsConstructor
public class TotpSecretStore {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final ArchForgeProperties properties;
    private @Nullable SecretKey masterKey;

    @PostConstruct
    void initializeKey() {
        if (!properties.getTotp().isEnabled()) {
            return;
        }
        String configured = properties.getTotp().getMasterKey();
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(configured == null ? "" : configured);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("TOTP_MASTER_KEY must be a base64-encoded 256-bit key");
        }
        if (bytes.length != 32) {
            throw new IllegalStateException("TOTP_MASTER_KEY must be a base64-encoded 256-bit key");
        }
        masterKey = new SecretKeySpec(bytes, "AES");
    }

    public record State(String encryptedSecret, String securityVersion, long lastAcceptedStep) {
    }

    public Optional<State> find(Long userId) {
        return jdbc.query("SELECT encrypted_secret, security_version, last_accepted_step FROM sys_user_totp WHERE user_id = ?",
                (row, index) -> new State(row.getString(1), row.getString(2), row.getLong(3)), userId).stream().findFirst();
    }

    public String encrypt(Long userId, String secret) {
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, userId, nonce);
            byte[] ciphertext = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + ciphertext.length)
                    .put(nonce).put(ciphertext).array());
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot encrypt TOTP secret", failure);
        }
    }

    public String decrypt(Long userId, String encrypted) {
        try {
            ByteBuffer payload = ByteBuffer.wrap(Base64.getDecoder().decode(encrypted));
            byte[] nonce = new byte[12];
            payload.get(nonce);
            byte[] ciphertext = new byte[payload.remaining()];
            payload.get(ciphertext);
            return new String(cipher(Cipher.DECRYPT_MODE, userId, nonce).doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException | java.nio.BufferUnderflowException failure) {
            throw new IllegalStateException("Cannot decrypt TOTP secret", failure);
        }
    }

    private Cipher cipher(int mode, Long userId, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, Objects.requireNonNull(masterKey, "TOTP master key is unavailable"),
                new GCMParameterSpec(128, nonce));
        cipher.updateAAD(String.valueOf(userId).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    public boolean claimStep(Long userId, String version, long step) {
        return jdbc.update(
                "UPDATE sys_user_totp SET last_accepted_step = ? WHERE user_id = ? AND security_version = ? AND last_accepted_step < ?",
                step, userId, version, step) == 1;
    }

    public boolean consumeRecoveryCode(Long userId, String hash) {
        return jdbc.update("DELETE FROM sys_user_totp_recovery WHERE user_id = ? AND code_hash = ?", userId, hash) == 1;
    }

    public int recoveryCount(Long userId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_totp_recovery WHERE user_id = ?", Integer.class,
                userId);
        return count == null ? 0 : count;
    }

    @Transactional
    public void enable(Long userId, State state, List<String> hashes) {
        jdbc.update(
                "INSERT INTO sys_user_totp (user_id, encrypted_secret, security_version, last_accepted_step) VALUES (?, ?, ?, ?)",
                userId, state.encryptedSecret(), state.securityVersion(), state.lastAcceptedStep());
        replaceRecoveryCodes(userId, hashes);
    }

    @Transactional
    public void rotate(Long userId, String version, List<String> hashes) {
        jdbc.update("UPDATE sys_user_totp SET security_version = ? WHERE user_id = ?", version, userId);
        replaceRecoveryCodes(userId, hashes);
    }

    private void replaceRecoveryCodes(Long userId, List<String> hashes) {
        jdbc.update("DELETE FROM sys_user_totp_recovery WHERE user_id = ?", userId);
        for (String hash : hashes) {
            jdbc.update("INSERT INTO sys_user_totp_recovery (user_id, code_hash) VALUES (?, ?)", userId, hash);
        }
    }

    public void disable(Long userId) {
        jdbc.update("DELETE FROM sys_user_totp WHERE user_id = ?", userId);
    }
}

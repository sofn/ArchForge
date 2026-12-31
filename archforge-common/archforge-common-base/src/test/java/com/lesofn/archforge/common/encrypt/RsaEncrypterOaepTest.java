package com.lesofn.archforge.common.encrypt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import org.junit.jupiter.api.Test;

/** Verifies WebCrypto's RSA-OAEP wire format without committing a private key. */
class RsaEncrypterOaepTest {

    @Test
    void decryptsWhatTheBrowserEncrypts() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        // WebCrypto binds both the digest and MGF1 to SHA-256, unlike JCE's default MGF1.
        Cipher browserFormat = Cipher.getInstance("RSA/ECB/OAEPPadding");
        browserFormat.init(Cipher.ENCRYPT_MODE,
                KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(
                        Objects.requireNonNull(keys.get("publicKey"))))),
                new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        String ciphertext = Base64.getEncoder().encodeToString(browserFormat.doFinal("admin123".getBytes(
                StandardCharsets.UTF_8)));
        assertEquals("admin123", RsaEncrypter.decrypt(ciphertext, Objects.requireNonNull(keys.get("privateKey"))));
    }

    @Test
    void roundTripsWithOaep() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        String cipher = RsaEncrypter.encrypt("s3cr3t!", Objects.requireNonNull(keys.get("publicKey")));
        assertEquals("s3cr3t!", RsaEncrypter.decrypt(cipher, Objects.requireNonNull(keys.get("privateKey"))));
    }

    @Test
    void derivesThePublicKeyFromThePrivateKey() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        assertEquals(keys.get("publicKey"), RsaEncrypter.publicKeyOf(Objects.requireNonNull(keys.get("privateKey"))));
    }

    @Test
    void rejectsLegacyPkcs1Ciphertexts() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        String ciphertext = legacyCiphertext(Objects.requireNonNull(keys.get("publicKey")), "admin123");
        assertThrows(Exception.class, () -> RsaEncrypter.decrypt(ciphertext, Objects.requireNonNull(keys.get("privateKey"))));
    }

    /** Builds a legacy negative-input fixture without enabling an insecure cipher implementation. */
    static String legacyCiphertext(String encodedPublicKey, String message) throws Exception {
        RSAPublicKey key = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(encodedPublicKey)));
        int length = (key.getModulus().bitLength() + 7) / 8;
        byte[] plaintext = message.getBytes(StandardCharsets.UTF_8);
        byte[] block = new byte[length];
        block[1] = 2;
        SecureRandom random = new SecureRandom();
        int separator = length - plaintext.length - 1;
        for (int index = 2; index < separator; index++) {
            block[index] = (byte) (random.nextInt(255) + 1);
        }
        System.arraycopy(plaintext, 0, block, separator + 1, plaintext.length);
        byte[] raw = new BigInteger(1, block).modPow(key.getPublicExponent(), key.getModulus()).toByteArray();
        byte[] ciphertext = new byte[length];
        int copied = Math.min(raw.length, length);
        System.arraycopy(raw, raw.length - copied, ciphertext, length - copied, copied);
        return Base64.getEncoder().encodeToString(ciphertext);
    }

    @Test
    void rejectsGarbage() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        assertThrows(Exception.class, () -> RsaEncrypter.decrypt("bm90LWEtY2lwaGVydGV4dA==", Objects.requireNonNull(keys.get(
                "privateKey"))));
    }
}

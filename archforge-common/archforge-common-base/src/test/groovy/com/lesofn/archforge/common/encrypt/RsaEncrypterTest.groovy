package com.lesofn.archforge.common.encrypt

import spock.lang.Specification
import spock.lang.Unroll

import java.security.PrivateKey
import java.security.PublicKey

/**
 * RsaKeyPairGenerator单元测试
 *
 * @author sofn
 */
class RsaEncrypterTest extends Specification {

    def "should generate RSA key pair with default key size"() {
        when:
        def keyPair = RsaEncrypter.generateKeyPair()

        then:
        keyPair != null
        keyPair.containsKey("publicKey")
        keyPair.containsKey("privateKey")
        keyPair.get("publicKey") != null
        keyPair.get("privateKey") != null
        !keyPair.get("publicKey").isEmpty()
        !keyPair.get("privateKey").isEmpty()
    }

    def "should generate RSA key pair with specified key size"() {
        given:
        def keySize = 1024

        when:
        def keyPair = RsaEncrypter.generateKeyPair(keySize)

        then:
        keyPair != null
        keyPair.containsKey("publicKey")
        keyPair.containsKey("privateKey")
        keyPair.get("publicKey") != null
        keyPair.get("privateKey") != null
        !keyPair.get("publicKey").isEmpty()
        !keyPair.get("privateKey").isEmpty()
    }

    @Unroll
    def "should generate RSA key pair with different key sizes: #keySize"() {
        when:
        def keyPair = RsaEncrypter.generateKeyPair(keySize)

        then:
        keyPair != null
        keyPair.containsKey("publicKey")
        keyPair.containsKey("privateKey")

        where:
        keySize << [512, 1024, 2048]
    }

    def "should get PublicKey from Base64 string"() {
        given:
        def keyPair = RsaEncrypter.generateKeyPair()
        def publicKeyStr = keyPair.get("publicKey")

        when:
        PublicKey publicKey = RsaEncrypter.getPublicKey(publicKeyStr)

        then:
        publicKey != null
        publicKey.getEncoded() != null
    }

    def "should get PrivateKey from Base64 string"() {
        given:
        def keyPair = RsaEncrypter.generateKeyPair()
        def privateKeyStr = keyPair.get("privateKey")

        when:
        PrivateKey privateKey = RsaEncrypter.getPrivateKey(privateKeyStr)

        then:
        privateKey != null
        privateKey.getEncoded() != null
    }

    def "should encrypt and decrypt data correctly"() {
        given:
        def keyPair = RsaEncrypter.generateKeyPair()
        def publicKeyStr = keyPair.get("publicKey")
        def privateKeyStr = keyPair.get("privateKey")
        def originalData = "Hello, RSA Encryption!"

        when:
        def encryptedData = RsaEncrypter.encrypt(originalData, publicKeyStr)
        def decryptedData = RsaEncrypter.decrypt(encryptedData, privateKeyStr)

        then:
        encryptedData != null
        !encryptedData.isEmpty()
        encryptedData != originalData
        decryptedData == originalData
    }

    def "should encrypt and decrypt Chinese data correctly"() {
        given:
        def keyPair = RsaEncrypter.generateKeyPair()
        def publicKeyStr = keyPair.get("publicKey")
        def privateKeyStr = keyPair.get("privateKey")
        def originalData = "你好，RSA加密！"

        when:
        def encryptedData = RsaEncrypter.encrypt(originalData, publicKeyStr)
        def decryptedData = RsaEncrypter.decrypt(encryptedData, privateKeyStr)

        then:
        encryptedData != null
        !encryptedData.isEmpty()
        encryptedData != originalData
        decryptedData == originalData
    }

    def "should throw exception when decrypting with wrong private key"() {
        given:
        def keyPair1 = RsaEncrypter.generateKeyPair()
        def keyPair2 = RsaEncrypter.generateKeyPair()
        def publicKeyStr = keyPair1.get("publicKey")
        def wrongPrivateKeyStr = keyPair2.get("privateKey")
        def originalData = "Hello, RSA Encryption!"
        def encryptedData = RsaEncrypter.encrypt(originalData, publicKeyStr)

        when:
        RsaEncrypter.decrypt(encryptedData, wrongPrivateKeyStr)

        then:
        thrown(Exception)
    }

    def "should throw exception when getting public key with invalid string"() {
        given:
        def invalidPublicKeyStr = "invalid_public_key_string"

        when:
        RsaEncrypter.getPublicKey(invalidPublicKeyStr)

        then:
        thrown(Exception)
    }

    def "should throw exception when getting private key with invalid string"() {
        given:
        def invalidPrivateKeyStr = "invalid_private_key_string"

        when:
        RsaEncrypter.getPrivateKey(invalidPrivateKeyStr)

        then:
        thrown(Exception)
    }

    def "round-trips with a fixed key and no longer accepts a PKCS#1 v1.5 ciphertext"() {
        given:
        Map<String, String> freshKeys = RsaEncrypter.generateKeyPair()
        String publicKeyStr = freshKeys.get("publicKey")
        String privateKeyStr = freshKeys.get("privateKey")
        String originalData = "admin123"
        javax.crypto.Cipher legacyCipher = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
        legacyCipher.init(javax.crypto.Cipher.ENCRYPT_MODE, RsaEncrypter.getPublicKey(publicKeyStr))
        String encryptedData1 = java.util.Base64.encoder.encodeToString(legacyCipher.doFinal(
                originalData.getBytes(java.nio.charset.StandardCharsets.UTF_8)))

        when:
        def encryptedData = RsaEncrypter.encrypt(originalData, publicKeyStr)

        def decryptedData = RsaEncrypter.decrypt(encryptedData, privateKeyStr)

        then:
        encryptedData != null
        !encryptedData.isEmpty()
        encryptedData != originalData
        decryptedData == originalData

        when: "a ciphertext of the old PKCS#1 v1.5 scheme (encryptedData1) — the login now uses RSA-OAEP"
        RsaEncrypter.decrypt(encryptedData1, privateKeyStr)

        then:
        thrown(javax.crypto.BadPaddingException)
    }
}
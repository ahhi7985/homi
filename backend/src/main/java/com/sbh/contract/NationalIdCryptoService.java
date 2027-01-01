package com.sbh.contract;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Dịch vụ mã hóa số CCCD/CMND bằng chuẩn AES-256-GCM (P1-13).
 * Luôn sinh IV ngẫu nhiên 12 byte cho mỗi lần mã hóa và lưu kèm keyVersion để hỗ trợ xoay vòng khóa.
 */
@Component
public class NationalIdCryptoService {

    public static final String ALG_VERSION = "AES-256-GCM";
    public static final short CURRENT_KEY_VERSION = 1;
    public static final short CURRENT_FORMAT_VERSION = 1;
    private static final int IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final SecretKeySpec secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public NationalIdCryptoService(
            @Value("${sbh.security.pii-key:dev-only-sbh-pii-aes256-master-key-change-in-prod}") String rawKey) {
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(rawKey.getBytes(StandardCharsets.UTF_8));
            this.secretKey = new SecretKeySpec(keyBytes, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to initialize AES-256-GCM key", ex);
        }
    }

    public EncryptedEnvelope encrypt(String plainNationalId) {
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plainNationalId.trim().getBytes(StandardCharsets.UTF_8));
            return new EncryptedEnvelope(ciphertext, iv, CURRENT_KEY_VERSION, ALG_VERSION, CURRENT_FORMAT_VERSION);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt national ID", ex);
        }
    }

    public String decrypt(byte[] ciphertext, byte[] iv) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to decrypt national ID", ex);
        }
    }

    public record EncryptedEnvelope(
            byte[] ciphertext,
            byte[] iv,
            short keyVersion,
            String algVersion,
            short formatVersion) {
    }
}

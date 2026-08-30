package com.nxin.chatbot.llm.openclaw.util;

import com.nxin.chatbot.common.constants.ConstantConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Component
@Slf4j
public class OpenClawCryptoUtil {
    private static final String AES_ALGORITHM = "AES/CBC/PKCS5Padding";

    public static void main(String[] args) {
        if (args == null || args.length == 0) {
            log.info("Usage: OpenClawCryptoUtil <plainApiKey> [--aes-key=<hex>] [--aes-iv=<hex>]");
            return;
        }

        String plainApiKey = args[0];
        String aesKey = null;
        String aesIv = null;
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--aes-key=")) {
                aesKey = arg.substring("--aes-key=".length());
            } else if (arg.startsWith("--aes-iv=")) {
                aesIv = arg.substring("--aes-iv=".length());
            }
        }

        if (aesKey != null && !aesKey.isBlank()) {
            ConstantConfig.AES_KEY = aesKey.trim();
        }
        if (aesIv != null && !aesIv.isBlank()) {
            ConstantConfig.AES_IV = aesIv.trim();
        }

        if (ConstantConfig.AES_KEY == null || ConstantConfig.AES_KEY.isBlank()
                || ConstantConfig.AES_IV == null || ConstantConfig.AES_IV.isBlank()) {
            throw new IllegalStateException("AES_KEY/AES_IV 为空，请检查 Apollo aes.key/aes.iv 或通过参数传入。");
        }

        OpenClawCryptoUtil cryptoUtil = new OpenClawCryptoUtil();
        String apiKeyEnc = cryptoUtil.encrypt(plainApiKey);
        log.info("api_key_enc={}", apiKeyEnc);
    }

    public String encrypt(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        try {
            Cipher cipher = buildCipher(Cipher.ENCRYPT_MODE);
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new RuntimeException("openclaw apiKey 加密失败", e);
        }
    }

    public String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return cipherText;
        }
        try {
            Cipher cipher = buildCipher(Cipher.DECRYPT_MODE);
            byte[] decoded = Base64.getDecoder().decode(cipherText);
            return new String(cipher.doFinal(decoded), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("openclaw apiKey 解密失败", e);
        }
    }

    public String digest(String plainText) {
        if (plainText == null) {
            return null;
        }
        return DigestUtils.sha256Hex(plainText);
    }

    private Cipher buildCipher(int mode) throws Exception {
        SecretKeySpec secretKey = new SecretKeySpec(hexStringToBytes(ConstantConfig.AES_KEY), "AES");
        IvParameterSpec iv = new IvParameterSpec(hexStringToBytes(ConstantConfig.AES_IV));
        Cipher cipher = Cipher.getInstance(AES_ALGORITHM);
        cipher.init(mode, secretKey, iv);
        return cipher;
    }

    private static byte[] hexStringToBytes(String hex) {
        if (hex == null || hex.length() % 2 != 0) {
            throw new IllegalArgumentException("AES key/iv 配置非法");
        }
        int len = hex.length();
        byte[] bytes = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            bytes[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i + 1), 16));
        }
        return bytes;
    }
}

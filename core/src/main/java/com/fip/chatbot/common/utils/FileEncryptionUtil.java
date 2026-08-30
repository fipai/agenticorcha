package com.nxin.chatbot.common.utils;

import com.nxin.chatbot.common.constants.ConstantConfig;

import javax.crypto.*;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * @Description: 文件加解密工具类
 * @Author: wenyongyuan
 * @Date: 2026/1/20
 **/
public class FileEncryptionUtil {

    private static final String AES_ALGORITHM = "AES/CBC/PKCS5Padding";

    /**
     * 16进制字符串转字节数组（核心：适配32位16进制key/iv）
     */
    private static byte[] hexStringToBytes(String hex) {
        int len = hex.length();
        byte[] bytes = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            bytes[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i + 1), 16));
        }
        return bytes;
    }

    /**
     * 获取加密Cipher对象
     */
    private static Cipher getEncryptCipher() throws Exception {
        byte[] keyBytes = hexStringToBytes(ConstantConfig.AES_KEY);
        byte[] ivBytes = hexStringToBytes(ConstantConfig.AES_IV);
        SecretKeySpec secretKey = new SecretKeySpec(keyBytes, "AES");
        IvParameterSpec iv = new IvParameterSpec(ivBytes);
        Cipher cipher = Cipher.getInstance(AES_ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, iv);
        return cipher;
    }

    /**
     * 获取解密Cipher对象
     */
    private static Cipher getDecryptCipher() throws Exception {
        byte[] keyBytes = hexStringToBytes(ConstantConfig.AES_KEY);
        byte[] ivBytes = hexStringToBytes(ConstantConfig.AES_IV);
        SecretKeySpec secretKey = new SecretKeySpec(keyBytes, "AES");
        IvParameterSpec iv = new IvParameterSpec(ivBytes);
        Cipher cipher = Cipher.getInstance(AES_ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, secretKey, iv);
        return cipher;
    }

    // ==================== 适配上传：字节数组加密（核心） ====================

    /**
     * 加密字节数组（适配uploadFile.getBytes()）
     *
     * @param originalBytes 原始文件字节数组（MultipartFile.getBytes()）
     * @return 加密后的字节数组（直接传给OSS上传）
     * @throws Exception 加密异常
     */
    public static byte[] encryptBytes(byte[] originalBytes) throws Exception {
        Cipher cipher = getEncryptCipher();
        // 直接加密字节数组
        return cipher.doFinal(originalBytes);
    }

    // ==================== 适配下载：流式解密（核心） ====================

    /**
     * 解密OSS下载的加密字节数组，返回原始字节数组
     *
     * @param encryptedBytes OSS下载的加密字节数组
     * @return 原始文件字节数组
     * @throws Exception 解密异常
     */
    public byte[] decryptBytes(byte[] encryptedBytes) throws Exception {
        Cipher cipher = getDecryptCipher();
        // 直接解密字节数组
        return cipher.doFinal(encryptedBytes);
    }

    /**
     * 解密输入流并写入输出流（下载时直接返回前端，无需落地）
     *
     * @param encryptedIn  OSS下载的加密输入流
     * @param outputStream 响应输出流
     * @throws Exception 解密异常
     */
    public static void decryptFileStream(InputStream encryptedIn, OutputStream outputStream) throws Exception {
        try (encryptedIn; CipherOutputStream cipherOut = new CipherOutputStream(outputStream, getDecryptCipher())) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = encryptedIn.read(buffer)) != -1) {
                cipherOut.write(buffer, 0, len);
            }
        }
    }

    // 重载：加密输入流（备用）
    public InputStream encryptFileStream(InputStream originalIn) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (CipherOutputStream cipherOut = new CipherOutputStream(bos, getEncryptCipher())) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = originalIn.read(buffer)) != -1) {
                cipherOut.write(buffer, 0, len);
            }
        }
        return new ByteArrayInputStream(bos.toByteArray());
    }

    /**
     * 通过URL获取文件输入流
     * @param fileUrl OSS文件访问URL
     * @return 文件输入流
     * @throws Exception 网络/连接异常
     */
    public static InputStream getInputStreamFromUrl(String fileUrl) throws Exception {
        URL url = new URL(fileUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        // 设置连接参数
        conn.setConnectTimeout(5000); // 连接超时5秒
        conn.setReadTimeout(10000);    // 读取超时10秒
        conn.setRequestMethod("GET");
        conn.setDoInput(true);
        // 校验响应码
        if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
            throw new RuntimeException("获取文件失败，响应码：" + conn.getResponseCode());
        }
        return conn.getInputStream();
    }

}

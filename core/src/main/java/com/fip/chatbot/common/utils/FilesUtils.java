package com.nxin.chatbot.common.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 文件工具类
 *
 * @author slj
 * @date 2022/08/11 13:31
 **/
public class FilesUtils {
    private static final Logger logger = LoggerFactory.getLogger(FilesUtils.class);

    /**
     * MultipartFile 转 File
     *
     * @param multipartFile multipartFile
     * @throws Exception
     */
    public static File multipartFileToFile(MultipartFile multipartFile) {

        File file = null;
        //判断是否为null
        if (multipartFile.equals("") || multipartFile.getSize() <= 0) {
            return file;
        }
        //MultipartFile转换为File
        InputStream ins = null;
        OutputStream os = null;
        try {
            ins = multipartFile.getInputStream();
            // 获取原始文件名
            String originalFilename = multipartFile.getOriginalFilename();
            if (originalFilename == null) {
                originalFilename = "unknown_file";
            }
            // 获取当前日期并格式化为 年_月_日
            LocalDate currentDate = LocalDate.now();
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy_MM_dd");
            String datePath = currentDate.format(formatter);
            // 生成随机串
            String randomString = UUID.randomUUID().toString();
            // 构建新的文件路径
            String newFilePath = datePath + "/" + randomString + "_" + originalFilename;
            file = new File(newFilePath);
            // 创建目录
            file.getParentFile().mkdirs();
            os = new FileOutputStream(file);
            int bytesRead = 0;
            byte[] buffer = new byte[8192];
            while ((bytesRead = ins.read(buffer, 0, 8192)) != -1) {
                os.write(buffer, 0, bytesRead);
            }
        } catch (IOException e) {
            logger.error("MultipartFile 转 File 异常", e);
        } finally {
            if (os != null) {
                try {
                    os.close();
                } catch (IOException e) {
                    logger.error("关闭 OutputStream 异常", e);
                }
            }
            if (ins != null) {
                try {
                    ins.close();
                } catch (IOException e) {
                    logger.error("关闭 InputStream 异常", e);
                }
            }
        }
        return file;
    }

    /**
     * 删除指定路径的本地文件
     *
     * @param filePath 文件的路径
     * @return 如果文件删除成功返回 true，否则返回 false
     */
    public static boolean deleteLocalFile(String filePath) {
        if (filePath == null || filePath.isEmpty()) {
            return false;
        }
        File file = new File(filePath);
        if (file.exists() && file.isFile()) {
            return file.delete();
        }
        return false;
    }

    public static boolean isPdf(MultipartFile file) {
        String contentType = file.getContentType();
        String fileName = file.getOriginalFilename();
        // 同时校验文件类型和文件后缀
        return "application/pdf".equals(contentType) && fileName != null && fileName.toLowerCase().endsWith(".pdf");
    }

    public static boolean isDoc(MultipartFile file) {
        String contentType = file.getContentType();
        String fileName = file.getOriginalFilename();
        // 同时校验文件类型和文件后缀
        return ("application/msword".equals(contentType) ||
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(contentType))
                && fileName != null && (fileName.toLowerCase().endsWith(".doc") || fileName.toLowerCase().endsWith(".docx"));
    }

    public static boolean isImage(MultipartFile file) {
        String contentType = file.getContentType();
        String fileName = file.getOriginalFilename();
        // 同时校验文件类型和文件后缀
        return contentType != null && contentType.startsWith("image/")
                && fileName != null && (fileName.toLowerCase().endsWith(".png") ||
                fileName.toLowerCase().endsWith(".jpg") ||
                fileName.toLowerCase().endsWith(".jpeg") ||
                fileName.toLowerCase().endsWith(".gif") ||
                fileName.toLowerCase().endsWith(".bmp"));
    }


}

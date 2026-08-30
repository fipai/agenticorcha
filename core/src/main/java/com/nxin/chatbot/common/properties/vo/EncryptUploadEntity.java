package com.nxin.chatbot.common.properties.vo;

import java.io.Serial;
import java.io.Serializable;

/**
 * 农信文件服务返回data
 *
 * @author slj
 * @date 2023/12/13 17:12
 **/
public class EncryptUploadEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 3677424286880564097L;
    /**
     * 文件hash值
     */
    public String hash;
    /**
     * 文件名
     */
    public String key;
    /**
     * 文件名
     */
    private String fileName;
    /**
     * 图标
     */
    private String fileIcon;
    /**
     * 文件类型
     */
    private String fileType;
    /**
     * 下载地址
     */
    private String downUrl;
    /**
     * 文件地址
     */
    private String url;
    /**
     * 同：fileName 方便vue解构
     */
    private String name;

    /**
     * 图片宽
     */
    private String imageWidth;
    /**
     * 图片高
     */
    private String imageHeight;
    /**
     * 加密上传：回传预览token
     */
    private String token;

    public EncryptUploadEntity() {
    }

    public String getHash() {
        return hash;
    }

    public void setHash(String hash) {
        this.hash = hash;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFileIcon() {
        return fileIcon;
    }

    public void setFileIcon(String fileIcon) {
        this.fileIcon = fileIcon;
    }

    public String getFileType() {
        return fileType;
    }

    public void setFileType(String fileType) {
        this.fileType = fileType;
    }

    public String getDownUrl() {
        return downUrl;
    }

    public void setDownUrl(String downUrl) {
        this.downUrl = downUrl;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getImageWidth() {
        return imageWidth;
    }

    public void setImageWidth(String imageWidth) {
        this.imageWidth = imageWidth;
    }

    public String getImageHeight() {
        return imageHeight;
    }

    public void setImageHeight(String imageHeight) {
        this.imageHeight = imageHeight;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}

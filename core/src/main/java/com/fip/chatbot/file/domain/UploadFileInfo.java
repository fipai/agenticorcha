package com.nxin.chatbot.file.domain;

import java.io.Serial;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 上传文件
 * upload_file_info
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class UploadFileInfo extends PageInfo {
    private Long id;

    /**
     * 文件名称
     */
    private String fileName;

    /**
     * 文件大小
     */
    private String fileSize;

    /**
     * 上传者
     */
    private Long boId;

    /**
     * 文件类型
     */
    private String type;


    /**
     * 业务类型 1:敏感词
     */
    private Integer businessType;

    /**
     * 加密类型 1:加密
     */
    private Integer encryptionType;

    /**
     * 文件地址
     */
    private String fileUrl;

    /**
     * 预览图
     */
    private String previewUrl;

    /**
     * 宽度 像素
     */
    private Integer width;

    /**
     * 高度 像素
     */
    private Integer height;

    private Boolean status;

    /**
     * 上传时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 5982369919616705025L;
}
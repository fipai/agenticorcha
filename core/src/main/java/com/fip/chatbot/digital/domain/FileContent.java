package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * file_content
 * @author slj
 */
@Data
public class FileContent implements Serializable {
    /**
     * 文件ID
     */
    private Long fileId;

    /**
     * 内容-文档内容
     */
    private String content;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 更新人ID
     */
    private Long updateBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1L;
}
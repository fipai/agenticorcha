package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * knowledge_base_file
 * @author slj
 */
@Data
public class KnowledgeBaseFile implements Serializable {
    /**
     * 文件ID
     */
    private Long fileId;

    /**
     * 知识库ID
     */
    private Long knowledgeId;

    /**
     * 标题/文档名/网址
     */
    private String title;

    /**
     * 文件类型：0-编写文档, 1-上传文档，2-输入网址
     */
    private Boolean type;

    /**
     * 资源地址/网址
     */
    private String fileUrl;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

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
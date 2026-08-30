package com.nxin.chatbot.digital.domain;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * knowledge_base
 * @author 
 */
@Data
@ToString(callSuper = true)
public class KnowledgeBaseDTO implements Serializable {
    /**
     * 类型
     */
    private Integer knowledgeType;

    /**
     * 知识库名称列表
     */
    private List<String> nameList;

    /**
     * ragflow类型数据列表{name:xx, id:xx}
      */
    private List<JSONObject> ragflowList;

    @Serial
    private static final long serialVersionUID = 1698917589000L;
}
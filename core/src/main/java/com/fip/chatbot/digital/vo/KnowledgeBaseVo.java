package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.KnowledgeBase;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * knowledge_base_vo
 * @author 
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class KnowledgeBaseVo extends KnowledgeBase implements Serializable {

    /**
     * 绑定的数字人名称
     */
    private String humanNameStr;

    @Serial
    private static final long serialVersionUID = 1698917589000L;
}
package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.ExpertMindsetDetail;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * expert_mindset_detail
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class ExpertMindsetDetailVo extends ExpertMindsetDetail implements Serializable {
    /**
     * 分类名称
     */
    private String mindsetTypeName;


    @Serial
    private static final long serialVersionUID = 1714288105000L;
}
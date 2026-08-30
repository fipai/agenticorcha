package com.nxin.chatbot.label.vo;

import com.nxin.chatbot.label.domain.LabelCategory;
import com.nxin.chatbot.label.domain.LabelFeedback;
import com.nxin.chatbot.label.domain.UserFeedback;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 标签详情
 * @Author: wenyongyuan
 * @Date: 2023/8/11
 **/

@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class LabelDetailVo extends LabelFeedback implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691744698000L;


    private Long  firstCategoryId;
    /**
     * 分类名称（一级）
     */
    private String firstCategoryName;


    private Long secondCategoryId;

    /**
     * 类别名称(二级)
     */
    private String secondCategoryName;




}

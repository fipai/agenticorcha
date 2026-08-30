package com.nxin.chatbot.label.vo;

import com.nxin.chatbot.label.domain.LabelCategory;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 类别详情
 * @Author: wenyongyuan
 * @Date: 2023/8/11
 **/

@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class CategoryDetailVo extends LabelCategory implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691744698000L;

    /**
     * 分类名称（一级）
     */
    private String firstCategoryName;

    /**
     * 类id（一级）
     */
    private Long firstCategoryId;



}

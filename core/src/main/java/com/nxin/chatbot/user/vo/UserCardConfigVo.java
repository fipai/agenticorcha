package com.nxin.chatbot.user.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2025/5/7
 **/
@Data
public class UserCardConfigVo implements Serializable {

    private String humanCode;

    private Long userId;

    /**
     * 名称
     */
    private String name;
    /**
     * 渲染类型
     */
    private Integer rendererType;
    /**
     * 字体颜色
     */
    private String fontsColor;
    /**
     * 背景颜色
     */
    private String backgroundColor;
    /**
     * 卡片数据
     */
    private List<?> data;
    /**
     * 排序
     */
    private Integer sort;
    /**
     * 选中状态
     */
    private Boolean userSelected;
    /**
     * 描述
     */
    private String description;
    /**
     * 卡片类型 1:指令 2：附属数字人 3:常用问题
     */
    private Integer cardType;

    /**
     * 数字人id或者指令分类id
     */
    private Long businessId;

    /**
     * 图标
     */
    private String iconUrl;
}

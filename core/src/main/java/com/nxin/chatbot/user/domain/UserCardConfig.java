package com.nxin.chatbot.user.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 用户卡片设置表
 * user_card_config
 */
@Data
public class UserCardConfig implements Serializable {
    private Long id;

    /**
     * 人员id
     */
    private Long userId;

    /**
     * 数字人id或者指令分类
     */
    private Long businessId;


    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 数字人code
     */
    private String humanCode;

    /**
     * 0:未选中 1:已选中
     */
    private Boolean userSelected;

    /**
     * 排序小的在最前面
     */
    private Integer sort;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 是否有效
     */
    private Boolean status;

    @Serial
    private static final long serialVersionUID = -2329794117134676887L;
}
package com.nxin.chatbot.user.domain.param;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * @Description: 用户卡片设置
 * @Author: wenyongyuan
 * @Date: 2025/5/7
 **/
@Data
public class UserCardConfigParam  implements Serializable {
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
     * 1:数字人 2:指令
     */
    private Integer businessType;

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


    /**
     * 是否返回数字人信息
     */
    private boolean returnHumanInfo;
}

package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 首页功能分类扩展绑定表 homepage_function_binding
 */
@Data
public class HomepageFunctionBinding implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键id
     */
    private Long id;

    /**
     * 首页功能分类id
     */
    private Long homepageFunctionId;

    /**
     * 绑定类型
     */
    private Integer bindType;

    /**
     * 绑定目标编码
     */
    private String bindValue;

    /**
     * 同类型下排序
     */
    private Integer sort;

    /**
     * 创建者boId
     */
    private Long createBoId;

    /**
     * 更新者boId
     */
    private Long updateBoId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;
}

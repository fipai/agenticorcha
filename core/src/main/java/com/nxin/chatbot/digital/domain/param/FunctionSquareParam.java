package com.nxin.chatbot.digital.domain.param;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * function square 请求参数
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class FunctionSquareParam extends PageInfo {

    /**
     * 场级筛选：{@code true} 时联表/SQL 只查场级技能；{@code false} 与未传等价，不按场级过滤（全量）。
     */
    private Boolean isFarm;

    /**
     * 企业id
     */
    private Long enterpriseId;

    /**
     * 业务分类编码
     */
    private String businessTypeCode;

    /**
     * 名称
     */
    private String name;

    /**
     * 类型 1：功能 2：技能 3:首页功能分类
     */
    private Integer type;

    /**
     * 爱思首页功能id
     */
    private Long homepageFunctionId;
}

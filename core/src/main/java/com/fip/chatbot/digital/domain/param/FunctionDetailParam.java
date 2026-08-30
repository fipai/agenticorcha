package com.nxin.chatbot.digital.domain.param;

import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @Description: function detail 请求参数
 * @Author: wenyongyuan
 * @Date: 2023/12/08 17:00:06
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class FunctionDetailParam extends FunctionDetail implements Serializable {


    /**
     * 列表排序方向：true 倒序，false 正序。
     */
    private boolean sortDesc;

    /**
     * 列表排序字段：仅管理端 {@code selectPageList} 使用；{@code updateTime} 按更新时间，未传或非 updateTime 时仍按 {@code order}。
     * 门户 {@code selectPageListByCategory} 不受此字段影响。
     */
    private String orderByColumn;


    /**
     * 分类
     */
    private List<String> categoryList;

    /**
     * 分类code
     */
    private String categoryCode;

    /**
     * 猪场id
     */
    private String pigFarmId;


    /**
     * 状态list
     */
    private List<Integer> stateList;

    /**
     * 技能创建状态 list，对应 {@code function_detail.create_state}
     */
    private List<Integer> createStateList;

    /**
     * 权限中心（UniSphere）功能 external_id 精确查询，对应 {@code function_external_binding} 且 binding_type=2。
     */
    private String uniSphereExternalId;

    /**
     * 属性
     */
    private FunctionPropertyParam functionPropertyParam;


    /**
     * 首页功能分类id
     */
    private List<Long>  homepageFunctionRelationIdList;

    /**
     * 技能广场业务分类（{@code function_property.business_type_code}），列表筛选用。
     */
    private String businessTypeCode;


    @Serial
    private static final long serialVersionUID = 1697010538000L;

}



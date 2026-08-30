package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

/**
 * digital_function
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class FunctionDetailVo extends FunctionDetail implements Serializable {
    /**
     * 已选择
     */
    private boolean selected;


    private List<String> categoryList;

    /**
     * 分类集合
     */
    private String categoryNameStr;


    /**
     * 首页功能分类名称；多绑定时与 {@link #homepageFunctionId} 为同一条 {@code homepage_function}。
     */
    private String homepageFunctionNameStr;

    /**
     * 首页功能分类主键（{@code homepage_function.id}）；多绑定时取 order、更新时间靠前的一条。
     */
    private Long homepageFunctionId;

    /**
     * 首页功能分类编码（{@code homepage_function.code}）；多绑定时与 {@link #homepageFunctionId} 同一条记录。
     */
    private String homepageFunctionCode;

    /**
     * 首页功能分类排序（{@code homepage_function.order}）；多绑定时取 order、更新时间靠前的一条。
     */
    private Integer homepageFunctionOrder;


    /**
     * 首页功能分类更新时间（{@code homepage_function.update_time}）；多绑定时取 order、更新时间靠前的一条。
     */
    private Date homepageFunctionUpdateTime;

    /**
     * 数字人名称
     */
    private String humanName;


    /**
     * 属性
     */
    private FunctionPropertyParam functionPropertyParam;



    /**
     * 1：功能 2：技能
     */
    private int type;


    /**
     * 分类名称
     */
    private String businessTypeCode;


    /**
     * 分类名称
     */
    private String businessTypeName;


    /**
     * 数据权限名称
     */
    private String dataPermissionName;


    /**
     * 数据权限描述
     */
    private String dataPermissionDescription;


    /**
     * 绑定的数字人名称
     */
    private String boundDigitalHumanNameStr;

    /**
     * 可开通的数字人
     */
    private List<DigitalHuman> availableDigitalHumanList;

    /**
     * 关联类型 1：爱思首页功能
     */
    private Integer relationType;

    /**
     * 关联的爱思首页功能id列表
     */
    private List<Long> homepageFunctionRelationIdList;

    /**
     * 是否免费使用
     */
    private Boolean freeUse;

    /**
     * UniSphere 注册后写入 {@code function_external_binding.external_id}（binding_type=2）；未绑定为 null。
     */
    private String uniSphereExternalId;

    /**
     * UniSphere 绑定在本地表 {@code function_external_binding.id}（binding_type=2）；未绑定为 null。
     */
    private Long uniSphereBindingId;

    /**
     * 管理端列表：是否存在有效数据集外部绑定（{@code function_external_binding.binding_type=1}）。
     * 思路生成且为 {@code false} 时，视为管理端「工具创建」，可展示「技能详情」。
     */
    private Boolean datasetBound;

    /**
     * 管理端列表：当前登录用户是否可操作（个人技能仅创建人可操作；系统级默认可操作）。
     */
    private Boolean canOperate = Boolean.TRUE;

    @Serial
    private static final long serialVersionUID = 1719458850000L;
}
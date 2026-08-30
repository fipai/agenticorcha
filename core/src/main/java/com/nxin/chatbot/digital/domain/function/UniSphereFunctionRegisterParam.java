 package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * UniSphere「新增功能注册」请求体，对应 POST {@code /api/function-register} 的 JSON Body。
 * <p>
 * 功能注册是权限系统核心数据：定义功能菜单及其操作项（权限位）；一个功能可关联多个业务域与多个功能分类。
 * </p>
 */
@Data
public class UniSphereFunctionRegisterParam implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 功能名称（必填）。
     */
    private String name;
    /**
     * 功能编码；为空时由 UniSphere 自动生成，形如 {@code FUNC_{id}}。
     */
    private String code;
    /**
     * 功能别名；默认空串。
     */
    private String alias;
    /**
     * 功能来源；默认空串。
     */
    private String source;
    /**
     * 功能级别；默认空串。
     */
    private String level;
    /**
     * 显示排序；默认 0。
     */
    private Integer displayOrder;
    /**
     * 是否必选：1 是，0 否；默认 0。
     */
    private Integer mandatory;
    /**
     * 打开方式（可选，无默认值时由下游处理）。
     */
    private Integer openModel;
    /**
     * PC 端路径；默认空串。
     */
    private String pcPath;
    /**
     * PC 端图标；默认空串。
     */
    private String pcIcon;
    /**
     * 移动端路径；默认空串。
     */
    private String mobilePath;
    /**
     * 移动端图标；默认空串。
     */
    private String mobileIcon;
    /**
     * 验证资源标识；为空时 UniSphere 可自动设为 ID。
     */
    private String checkResource;
    /**
     * 项目标签；默认空串。
     */
    private String projectTags;
    /**
     * 行业标签；默认空串。
     */
    private String industryTags;
    /**
     * 开发者；默认空串。
     */
    private String developer;
    /**
     * 开发者组标签；默认空串。
     */
    private String developerGroupTags;
    /**
     * 操作项列表；默认空列表。每项的 {@code positionalValue} 与 PermEdge STS、PDP 返回的 {@code permissions} 字段位值一一对应（按位与判断是否具备该操作）。
     */
    private List<RegisterOperationItemParam> operationItems;
    /**
     * 关联业务域 ID，多个以英文逗号分隔，如 {@code "101,102"}。
     */
    private String businessDomainRels;
    /**
     * 关联功能分类 ID，多个以英文逗号分隔，如 {@code "201,202"}。
     */
    private String functionCategoryRels;
}

package com.nxin.chatbot.digital.dto;

import java.util.List;

/**
 * 功能详情查询实体。
 *
 * @param startIndex           分页起始索引
 * @param pageSize             分页大小
 * @param categoryCode         技能分类编码，对应 {@code function_category.category_code}
 * @param homepageCategoryCode 首页分类编码，对应 {@code homepage_function.code}（经 function_relation）
 * @param stateList            功能状态列表
 * @param nameLike             按 {@code function_detail.name} 模糊匹配，{@code null} 或空表示不限制
 * @param keywordsLike         按 {@code name} 或 {@code description} 模糊匹配（同一关键词），{@code null} 或空表示不限制
 * @param isFarmFunction       门户场级入口视角（与实体字段「是否场级技能」同名不同义）：{@code true} 不按场级剔数据（全量）；
 *                             {@code false} 非场视角，SQL 排除 {@code is_farm_function = 1}。建议始终传 {@code Boolean} 非 null。
 * @param ownerType                     数据归属类型：{@code 1} 系统级、{@code 2} 用户级；{@code null} 不按归属过滤。
 * @param excludeDeletedState           非 null 时排除该 state（如 {@code -1} 已删除），与 {@code stateList} 可同时使用。
 * @param requirePermissionCenterBinding 为 {@code true} 时要求存在 binding_type=2（权限中心）、status=1 且 external_id 非空的外部绑定。
 * @author wenyongyuan
 */
public record FunctionDetailRecord(
        int startIndex,
        int pageSize,
        String categoryCode,
        String homepageCategoryCode,
        List<Integer> stateList,
        String nameLike,
        String keywordsLike,
        Boolean isFarmFunction,
        Integer ownerType,
        Integer excludeDeletedState,
        Boolean requirePermissionCenterBinding
) {

}

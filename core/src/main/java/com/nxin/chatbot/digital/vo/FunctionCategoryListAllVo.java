package com.nxin.chatbot.digital.vo;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 门户 {@code /function/category/list-all} 响应：按首页分类 {@code homepage_function} 分组的树；
 * 节点与 function 上仍使用 {@code businessTypeCode}/{@code businessTypeName}/{@code dictSort} 等历史字段名以兼容前端，
 * 其中 businessType* 表示首页分类的 code/name，{@code dictSort} 对应首页分类的 {@code order}。
 */
@Data
public class FunctionCategoryListAllVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 首页分类（语义）→ 该分类下 function 列表；JSON 字段名仍为 tree / businessType*。
     */
    private List<BusinessTypeTreeNode> tree = new ArrayList<>();

    /**
     * 单层树节点：一个首页分类及其下的 function 列表（字段名历史原因仍为 businessType*）。
     */
    @Data
    public static class BusinessTypeTreeNode implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 语义为 {@code homepage_function.code}；无绑定或 code 为空时为合成占位，见
         * {@link com.nxin.chatbot.common.constants.ConstantsSystem#PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE}。
         */
        private String businessTypeCode;

        /**
         * 语义为 {@code homepage_function.name}（无名称时由服务端用 code 等填充）。
         */
        private String businessTypeName;

        /**
         * 语义为首页分类 {@code homepage_function.order}，便于前端稳定排序（与历史 dict_sort 字段名兼容）。
         */
        private Integer dictSort;

        private List<FunctionBriefWithBusinessTypeVo> functions = new ArrayList<>();
    }
}

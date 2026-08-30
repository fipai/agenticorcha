package com.nxin.chatbot.digital.vo;

import java.io.Serial;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 在 {@link FunctionIdBriefInfoVo} 基础上增加分组展示字段 {@code businessTypeCode}/{@code businessTypeName}。
 * 门户 {@code /function/category/list-all} 中二者表示 {@code homepage_function} 的 code/name（字段名历史兼容）；
 * 其它场景若仍联字典 {@code function_business_type}，语义以调用方为准。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class FunctionBriefWithBusinessTypeVo extends FunctionIdBriefInfoVo {

    @Serial
    private static final long serialVersionUID = 1L;

    private String businessTypeCode;

    private String businessTypeName;

    /**
     * 组装树时用于排序：门户场景为首页分类 {@code order}；若仍走字典联表则为 {@code sys_dict_data.dict_sort}。
     * 服务端组装树后清空，不落库、不依赖序列化。
     */
    private Integer typeDictSort;

    /**
     * 由仅含 id/code/name 的查询行构造，避免手写三字段拷贝。
     */
    public static FunctionBriefWithBusinessTypeVo fromIdBrief(FunctionIdBriefInfoVo src) {
        if (src == null) {
            return null;
        }
        FunctionBriefWithBusinessTypeVo vo = new FunctionBriefWithBusinessTypeVo();
        vo.setId(src.getId());
        vo.setCode(src.getCode());
        vo.setName(src.getName());
        return vo;
    }
}

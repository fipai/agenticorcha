package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo;

/**
 * @Description: 功能分类
 * @Author: wenyongyuan
 * @Date: 2024/7/22
 **/
public interface FunctionCategoryService {


    /**
     * 更新分类
     * @param param
     */
    void  updateCategory(FunctionDetailParam param, Long boId);

    /**
     * 按 {@code function_category.category_code} 查询 function 并组装树：响应里仍使用
     * {@code businessTypeCode}、{@code businessTypeName} 字段名，语义为 {@code homepage_function} 的 code、name，
     * 数据口径与 {@link com.nxin.chatbot.digital.service.function.HomepageFunctionService#getFunctionHomepageFunctionMap(java.util.List)} 一致（非字典
     * {@code function_business_type}）。结果带 Redis 缓存。
     *
     * @param categoryCode     分类编码，空则返回空壳对象
     * @param isFarmFunction   与门户 {@code isFarm} 同义：{@code true} 场级视角全量；{@code false}/{@code null} 非场视角排除场级功能
     */
    FunctionCategoryListAllVo listFunctionCategoryHomepageFunctionTreeWithCache(String categoryCode, Boolean isFarmFunction);
}

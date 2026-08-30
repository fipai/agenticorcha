package com.nxin.chatbot.digital.controller.function;

import com.nxin.chatbot.digital.domain.param.FunctionCategoryQueryParam;
import com.nxin.chatbot.digital.service.function.FunctionCategoryService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门户：按技能分类查询 function（按首页分类 {@code homepage_function} 分组树；响应字段名仍为 businessType* 以兼容前端）。
 */
@RestController
@RequestMapping("/api/portal/v1/function/category")
public class FunctionCategoryPortalController {
    private static final Logger logger = LoggerFactory.getLogger(FunctionCategoryPortalController.class);

    @Resource
    private FunctionCategoryService functionCategoryService;

    /**
     * 按 {@code function_category.category_code} 返回 function 列表：分组树节点上的 {@code businessTypeCode}、
     * {@code businessTypeName} 与每项 function 上同名字段，语义为 {@code homepage_function.code}、
     * {@code homepage_function.name}（与 {@link com.nxin.chatbot.digital.service.function.HomepageFunctionService#getFunctionHomepageFunctionMap} 一致），
     * 非「字典 function_business_type」；未绑定首页分类的技能归入合成「未分类」节点。字段名未改，便于已对接前端。
     * 走 Service 内 Redis 缓存（独立 key，与历史「纯平铺 id/code/name」缓存区分）。
     *
     * @param param {@code categoryCode} 必填；{@code isFarm} 与 {@link com.nxin.chatbot.digital.dto.FunctionDetailRecord#isFarmFunction()} 同义：
     *              {@code true} 场级全量；{@code false}/未传为非场（不返回场级功能）
     */
    @PostMapping("/list-all")
    public SysResult<?> listAllByCategory(@RequestBody FunctionCategoryQueryParam param) {
        if (param == null || StringUtils.isBlank(param.getCategoryCode())) {
            return SysResult.fail("分类编码不能为空");
        }
        logger.info("listAllByCategory() param:[{}]", param);
        return SysResult.success(
            functionCategoryService.listFunctionCategoryHomepageFunctionTreeWithCache(param.getCategoryCode().trim(),
                param.getIsFarm()));
    }
}

package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.function.SkillAIBrainV2Service;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 大脑门户 v2 技能列表（分页版）。
 * <p>路径前缀：{@code /api/portal/v2/skill/ai-brain}；分页接口统一以 {@code /page/} 段标识，与 v1
 * {@code /page/my}、{@code /page/homepage/category} 约定一致。</p>
 */
@RestController
@RequestMapping("/api/portal/v2/skill/ai-brain")
public class SkillAIBrainPortalV2Controller extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(SkillAIBrainPortalV2Controller.class);

    @Resource
    private SkillAIBrainV2Service skillAIBrainV2Service;

    /**
     * 「我创建的」：当前用户自建技能，分页；对应 v1 非分页 {@code /function/list/my-options}。
     * <p>未传 {@code versionType} 时默认 {@code 2}（标准版）；传 {@code 1}/{@code 2} 可显式指定版本过滤。</p>
     *
     * @param param 分页参数；须传 {@code groupId}；可选 {@code search}、{@code versionType}
     * @return {@code total}、{@code list}
     */
    @PostMapping("/page/function/list/my-options")
    public SysResult<?> pageMyCreatedFunctionOptions(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (loginUserBoId == null) {
            return SysResult.fail("用户未登录");
        }
        if (param == null || param.getGroupId() == null) {
            logger.warn("pageMyCreatedFunctionOptions() groupId为空");
            return SysResult.fail("集团id不能为空");
        }
        if (param.getVersionType() == null) {
            param.setVersionType(FunctionVersionTypeEnum.STANDARD.getCode());
        }
        param.setBoId(loginUserBoId);
        logger.info("pageMyCreatedFunctionOptions() param:[{}]", param);
        JSONObject page = skillAIBrainV2Service.pageMyCreatedFunctionOptions(param, loginUserBoId);
        return SysResult.success(page);
    }

    /**
     * 「企业技能」一级分类 Tab（全量，不分页）。
     * <p>与 {@linkplain #pageEnterpriseFunctionList} 一致，仅含标准版（{@code version_type=2}）可展示技能所在分类。</p>
     *
     * @param param 须传 {@code groupId}、{@code enterpriseId}；可选 {@code search}（名称/描述模糊搜索，仅返回有匹配技能的分类 Tab）
     * @return 分类节点数组
     */
    @PostMapping("/home/enterprise/category/all")
    public SysResult<?> listEnterpriseFunctionCategories(@RequestBody FunctionAIBrainParam param) {
        SysResult<?> validated = validateEnterpriseContext(param, "listEnterpriseFunctionCategories");
        if (validated != null) {
            return validated;
        }
        Long loginUserBoId = getLoginUserBoId();
        param.setBoId(loginUserBoId);
        logger.info("listEnterpriseFunctionCategories() param:[{}]", param);
        List<JSONObject> categories = skillAIBrainV2Service.listEnterpriseFunctionCategories(
            param, FunctionVersionTypeEnum.STANDARD.getCode());
        return SysResult.success(categories);
    }

    /**
     * 「企业技能」列表：企业功能树展平后的 privilege 叶子，附带订阅态，分页。
     * <p>本接口固定仅返回标准版（{@code version_type=2}）。</p>
     *
     * @param param 须传 {@code groupId}、{@code enterpriseId}；可选 {@code categoryId}、{@code subscribed}、{@code search}（名称/描述模糊搜索）
     * @return {@code total}、{@code list}
     */
    @PostMapping("/page/home/enterprise/skill/list")
    public SysResult<?> pageEnterpriseFunctionList(@RequestBody FunctionAIBrainParam param) {
        SysResult<?> validated = validateEnterpriseContext(param, "pageEnterpriseFunctionList");
        if (validated != null) {
            return validated;
        }
        Long loginUserBoId = getLoginUserBoId();
        param.setBoId(loginUserBoId);
        logger.info("pageEnterpriseFunctionList() param:[{}]", param);
        JSONObject page = skillAIBrainV2Service.pageEnterpriseFunctionList(
            param, loginUserBoId, FunctionVersionTypeEnum.STANDARD.getCode());
        return SysResult.success(page);
    }

    private SysResult<?> validateEnterpriseContext(FunctionAIBrainParam param, String logContext) {
        Long loginUserBoId = getLoginUserBoId();
        if (loginUserBoId == null) {
            return SysResult.fail("用户未登录");
        }
        if (param == null || param.getGroupId() == null) {
            logger.warn("{}() groupId为空", logContext);
            return SysResult.fail("集团id不能为空");
        }
        if (param.getEnterpriseId() == null) {
            logger.warn("{}() enterpriseId为空", logContext);
            return SysResult.fail("企业id不能为空");
        }
        return null;
    }

    /**
     * 「推荐技能」：与 v1 非分页 {@code /list/recommended} 同条件，支持分页。
     *
     * @param param 分页参数（{@code pageNum}、{@code pageSize}）
     * @return {@code total}、{@code list}
     */
    @PostMapping("/page/list/recommended")
    public SysResult<?> pageRecommendedSkillBriefs(@RequestBody(required = false) FunctionAIBrainParam param) {
        if (param == null) {
            param = new FunctionAIBrainParam();
        }
        logger.info("pageRecommendedSkillBriefs() param:[{}]", param);
        JSONObject page = skillAIBrainV2Service.pageRecommendedSkillBriefs(param);
        return SysResult.success(page);
    }
}

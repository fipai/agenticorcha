package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.vo.AIBrainPortalFunctionDetailVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.chatbot.digital.vo.HomeFunctionOptionGroupVo;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/api/portal/v1/skill/ai-brain")
public class FunctionAIBrainPortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(FunctionAIBrainPortalController.class);


    @Resource
    private FunctionAIBrainService functionAIBrainService;

    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;

    /**
     * Apollo {@code ai.brain.use-enterprise-skill=true} 时走企业功能树 + 订阅剪枝（须传 {@code enterpriseId}）。
     */
    @Value("${ai.brain.use-enterprise-skill:false}")
    private boolean useEnterpriseSkill;

    /**
     * 查询技能所有分类（技能商店）
     *
     * @param search   可选，模糊匹配技能名称或描述，仅返回有匹配技能的分类 Tab
     * @param name     可选，兼容旧参（等同参与搜索，匹配名称或描述）
     * @param keywords 可选，兼容旧参（匹配名称或描述）
     * @return 分类字典列表
     */
    @GetMapping("/homepage/category/all")
    public SysResult<?> getAIBrainAllHomepageCategory(
        @RequestParam(value = "search", required = false) String search,
        @RequestParam(value = "name", required = false) String name,
        @RequestParam(value = "keywords", required = false) String keywords) {
        FunctionAIBrainParam param = new FunctionAIBrainParam();
        param.setSearch(search);
        param.setName(name);
        param.setKeywords(keywords);
        List<SysDictData> list = functionAIBrainService.selectAIBrainAllTypeList(param);
        return SysResult.success(list);
    }

    /**
     * 根据首页技能分类分页查询技能列表（技能商店）
     *
     * @param param 分页与首页分类条件；技能商店固定为系统级且须已绑定权限中心功能 id
     * @return total、list
     */
    @PostMapping("/page/homepage/category")
    public SysResult<?> getFunctionPageInfoByCategory(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getFunctionPageInfoByCategory() param:[{}]", param);
        // 默认查所有
        Boolean isFarm = param.getIsFarm();
        if (null == isFarm) {
            param.setIsFarm(true);
        }
        // 限定技能商店：系统级，且已绑定权限中心功能 id（binding_type=2、status=1、external_id 非空）
        param.setOwnerType(1);
        param.setRequirePermissionCenterBinding(true);
        JSONObject functionSquarePageInfo = functionAIBrainService.getFunctionPageInfoByHomepageCategory(param);
        return SysResult.success(functionSquarePageInfo);
    }

    /**
     * 查询当前用户已开通的技能列表
     *
     * @param param 查询条件
     * @return total、list
     */
    @PostMapping("/page/my")
    public SysResult<?> getMyFunctionPageInfoByCategory(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getMyFunctionPageInfoByCategory() param:[{}]", param);
        JSONObject functionSquarePageInfo =
            functionAIBrainService.getMyFunctionPageInfoByHomepageCategory(param, loginUserBoId);
        return SysResult.success(functionSquarePageInfo);
    }

    /**
     * AI 大脑首页可 @ 的技能列表（按 {@code homepageFunctionNameStr} 分组）
     *
     * @param param 查询条件
     * @return 分组列表，每组含 {@code homepageFunctionNameStr} 与 {@code list}
     */
    @PostMapping("/home/options")
    public SysResult<?> getHomeFunctionOptions(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getHomeFunctionOptions() param:[{}]", param);
        Boolean filterBoundSkill = param.getFilterBoundSkill();
        if (filterBoundSkill != null && filterBoundSkill && param.getHumanId() == null) {
            logger.warn("getHomeFunctionOptions() filterBoundSkill为true时,humanId不能为空");
            return SysResult.fail("数字人id不能为空");
        }
        List<HomeFunctionOptionGroupVo> groups = functionAIBrainService.getHomeFunctionOptions(param, loginUserBoId);
        return SysResult.success(groups);
    }

    /**
     * 我的技能：先用户个人（ownerType=2），再系统级（ownerType=1 且 create_bo_id=当前用户），最后技能商店（有权限的）；
     * 与「我的技能」按 code 冲突时保留靠前的「我的技能」。每个 item 的 functionTypeName 承载标签。
     *
     * @param param 查询条件
     * @return 平铺列表
     */
    @PostMapping("/function/list/my-options")
    public SysResult<?> getMyFunctionOptions(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (null == param.getGroupId()) {
            logger.warn("getMyFunctionOptions() groupId为空");
            return SysResult.fail("集团id不能为空");
        }
        param.setBoId(loginUserBoId);
        logger.info("getMyFunctionOptions() param:[{}]", param);
        Boolean filterBoundSkill = param.getFilterBoundSkill();
        if (filterBoundSkill != null && filterBoundSkill && param.getHumanId() == null) {
            logger.warn("getMyFunctionOptions() filterBoundSkill为true时,humanId不能为空");
            return SysResult.fail("数字人id不能为空");
        }
        List<FunctionSimpleDetailVo> list = functionAIBrainService.getMyFunctionOptions(param, loginUserBoId);
        return SysResult.success(list);
    }

    /**
     * 首页可 @ 的技能列表（权限树：叶子为权限节点且存在绑定；不按 AI 大脑/首页分类 SQL 过滤，叶子带 {@code function_id}）
     *
     * @param param 查询条件；须传 {@code groupId}；Apollo {@code ai.brain.use-enterprise-skill=true} 时须传
     *              {@code enterpriseId}；本接口固定仅返回标准版（{@code version_type=2}）；
     *              {@code ai.brain.use-enterprise-skill.auto-subscribe-from-permission=true} 时无订阅用户自动按权限中心首订
     */
    @PostMapping("/home/options-tree")
    public SysResult<?> getHomeFunctionOptionsTree(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getHomeFunctionOptionsTree() param:[{}]", param);
        Boolean filterBoundSkill = param.getFilterBoundSkill();
        if (filterBoundSkill != null && filterBoundSkill && param.getHumanId() == null) {
            logger.warn("getHomeFunctionOptionsTree() filterBoundSkill为true时,humanId不能为空");
            return SysResult.fail("数字人id不能为空");
        }
        Long groupId = param.getGroupId();
        if (null == groupId) {
            logger.warn("getHomeFunctionOptionsTree() groupId为空");
            return SysResult.fail("集团id不能为空");
        }
        if (useEnterpriseSkill && param.getEnterpriseId() == null) {
            logger.warn("getHomeFunctionOptionsTree() enterpriseId为空");
            return SysResult.fail("企业id不能为空");
        }
        List<JSONObject> tree = functionAIBrainService.getHomeFunctionOptionsTree(
            param, loginUserBoId, FunctionVersionTypeEnum.STANDARD.getCode());
        return SysResult.success(tree);
    }

    /**
     * 按技能分类返回当前用户可 @ 技能树（须登录）。详见
     * {@link com.nxin.chatbot.digital.service.function.FunctionAIBrainService#listAuthorizedCategoryHomepageFunctionTreeWithCache}。
     */
    @PostMapping("/home/category/list")
    public SysResult<?> listAuthorizedCategoryHomepageFunctionTree(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (StringUtils.isBlank(param.getFunctionCategory())) {
            return SysResult.fail("分类编码不能为空");
        }
        if (param.getGroupId() == null) {
            return SysResult.fail("集团id不能为空");
        }
        Boolean filterBoundSkill = param.getFilterBoundSkill();
        if (filterBoundSkill != null && filterBoundSkill && param.getHumanId() == null) {
            logger.warn("listAuthorizedCategoryHomepageFunctionTree() filterBoundSkill为true时,humanId不能为空");
            return SysResult.fail("数字人id不能为空");
        }
        logger.info("listAuthorizedCategoryHomepageFunctionTree() loginUserBoId:[{}], param:[{}]", loginUserBoId, param);
        FunctionCategoryListAllVo tree =
            functionAIBrainService.listAuthorizedCategoryHomepageFunctionTreeWithCache(param, loginUserBoId);
        return SysResult.success(tree);
    }

    /**
     * AI 大脑首页可 @ 接口集列表
     *
     * @param param 查询条件
     */
    @PostMapping("/home/dataset/options")
    public SysResult<?> getHomeDatasetOptions(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            logger.warn("getHomeDatasetOptions() 用户未登录");
            return SysResult.fail("用户未登录");
        }
        Long groupId = param.getGroupId();
        if (null == groupId) {
            logger.warn("getHomeDatasetOptions() groupId为空");
            return SysResult.fail("集团id不能为空");
        }
        List<JSONObject> groups = architecturePrivilegesService.treeUserDatasetOfFlatten(loginUserBoId, groupId);
        return SysResult.success(groups);
    }
    /**
     * AI 大脑首页可 @ 接口集列表（树形结构）
     *
     * @param param 查询条件
     */
    @PostMapping("/home/dataset/options-tree")
    public SysResult<?> getHomeDatasetOptionsTree(HttpServletRequest request, @RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            logger.warn("getHomeDatasetOptions() 用户未登录");
            return SysResult.fail("用户未登录");
        }
        Long groupId = param.getGroupId();
        if (null == groupId) {
            logger.warn("getHomeDatasetOptions() groupId为空");
            return SysResult.fail("集团id不能为空");
        }
        List<JSONObject> groups = architecturePrivilegesService.treeUserDataset(loginUserBoId, groupId,
            param.getCheckMockData(), getCookie(request), param.getEnterpriseId(), param.getDatasetFetchMode());
        return SysResult.success(groups);
    }

    /**
     * AI 大脑首页可 @ 工具列表（树形结构）
     */
    @PostMapping("/home/tool/options-tree")
    public SysResult<?> getHomeToolOptionsTree(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            logger.warn("getHomeToolOptionsTree() 用户未登录");
            return SysResult.fail("用户未登录");
        }
        Long groupId = param.getGroupId();
        if (null == groupId) {
            logger.warn("getHomeToolOptionsTree() groupId为空");
            return SysResult.fail("集团id不能为空");
        }
        List<JSONObject> groups = architecturePrivilegesService.treeUserTool(loginUserBoId, groupId);
        return SysResult.success(groups);
    }


    /**
     * 按功能 id 查询详情（精简字段）：{@code selectVoDetail} + 首页分类服务补全后映射为 {@link AIBrainPortalFunctionDetailVo}。
     *
     * @param param 须包含 {@code functionId}
     * @return {@link AIBrainPortalFunctionDetailVo}，无记录时 {@code data} 可能为 null
     */
    @PostMapping("/detail")
    public SysResult<?> getFunctionDetail(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (param == null || param.getFunctionId() == null) {
            return SysResult.fail("功能id不能为空");
        }
        Long functionId = param.getFunctionId();
        logger.info("getFunctionDetail() loginUserBoId:[{}],functionId:[{}],param:[{}]", loginUserBoId, functionId, param);
        AIBrainPortalFunctionDetailVo detail = functionAIBrainService.getFunctionDetail(functionId);
        return SysResult.success(detail);
    }

    /**
     * 按技能分类编码查询技能简报列表（不分页；与登录、权限无关；对应 {@code function_category.category_code}）。
     * <p>路径 {@code /list/by-homepage-category} 为历史别名，语义以「技能分类」为准，请勿传 {@code homepageTypeCategory} 代替
     * {@code functionCategory}。</p>
     *
     * @param param 须含 {@code functionCategory}；可选 {@code name}、{@code keywords}（有非空任一则不走 Redis 缓存，且参与 SQL 模糊过滤）
     * @return {@link FunctionDetailVo} 列表；仅无名称/关键词时按分类短 TTL 缓存
     */
    @PostMapping({"/list/by-function-category"})
    public SysResult<?> listSkillBriefsByFunctionCategory(@RequestBody FunctionAIBrainParam param) {
        if (param == null) {
            return SysResult.fail("请求体不能为空");
        }
        if (StringUtils.isBlank(param.getFunctionCategory())) {
            return SysResult.fail("功能分类编码不能为空");
        }
        logger.info("listSkillBriefsByFunctionCategory() param:[{}]", param);
        List<FunctionDetailVo> list = functionAIBrainService.listSkillBriefsByFunctionCategory(param);
        return SysResult.success(list);
    }

    /**
     * 根据技能分类查询当前用户可见的技能简报列表（须登录、须集团维度）。
     * <p>Apollo {@code ai.brain.use-enterprise-skill=false}：按权限中心已开通技能过滤。</p>
     * <p>Apollo {@code ai.brain.use-enterprise-skill=true}：企业功能树候选，不查
     * {@code functionCategory}、不校验订阅；{@code functionCategory} 仍必填作接口开关；须 {@code enterpriseId}。</p>
     * <p>本接口固定仅返回标准版（{@code version_type=2}）。</p>
     * <p>可选 {@code isFarm}：{@code true} 场级全量；{@code false} 或未传为非场（不返回场级技能）。</p>
     *
     * @param param 须含 {@code functionCategory}、{@code groupId}；Apollo {@code ai.brain.use-enterprise-skill=true} 时须传
     *              {@code enterpriseId}；可选 {@code name}、{@code keywords}、{@code isFarm}、
     *              {@code filterBoundSkill}+{@code humanId}
     */
    @PostMapping({"/architecture/list/by-function-category"})
    public SysResult<?> listArchitectureSkillBriefsByFunctionCategory(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (param == null) {
            return SysResult.fail("请求体不能为空");
        }
        if (StringUtils.isBlank(param.getFunctionCategory())) {
            return SysResult.fail("功能分类编码不能为空");
        }
        if (param.getGroupId() == null) {
            return SysResult.fail("集团id不能为空");
        }
        if (useEnterpriseSkill && param.getEnterpriseId() == null) {
            logger.warn("listArchitectureSkillBriefsByFunctionCategory() enterpriseId为空");
            return SysResult.fail("企业id不能为空");
        }
        Boolean filterBoundSkill = param.getFilterBoundSkill();
        if (filterBoundSkill != null && filterBoundSkill && param.getHumanId() == null) {
            logger.warn("listArchitectureSkillBriefsByFunctionCategory() filterBoundSkill为true时,humanId不能为空");
            return SysResult.fail("数字人id不能为空");
        }
        param.setBoId(loginUserBoId);
        logger.info("listArchitectureSkillBriefsByFunctionCategory() loginUserBoId:[{}], param:[{}]", loginUserBoId, param);
        List<FunctionDetailVo> list = functionAIBrainService.listArchitectureSkillBriefsByFunctionCategory(
            param, loginUserBoId, FunctionVersionTypeEnum.STANDARD.getCode());
        return SysResult.success(list);
    }

    /**
     * 全量推荐技能简报列表（不按技能分类；与 {@link #listSkillBriefsByFunctionCategory} 独立）。
     * <p>条件：{@code function_property.is_recommended=1}、{@code function_detail.state=1}、系统级且已绑定权限中心功能 id；排序：{@code recommend_update_time} 倒序。</p>
     * <p>无需登录、无请求体；短 TTL Redis 缓存，失效策略与按分类全量列表一致。</p>
     *
     * @return {@link FunctionDetailVo} 列表
     */
    @PostMapping("/list/recommended")
    public SysResult<?> listRecommendedSkillBriefs() {
        logger.info("listRecommendedSkillBriefs()");
        List<FunctionDetailVo> list = functionAIBrainService.listRecommendedSkillBriefs();
        return SysResult.success(list);
    }


}

package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.common.utils.business.FunctionEnglishNameUtils;
import com.nxin.chatbot.digital.support.FunctionEnglishNameGenerateComponent;
import com.nxin.chatbot.digital.vo.AIBrainPortalFunctionDetailVo;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;


@RestController
@RequestMapping("/api/portal/v1/skill/create")
public class FunctionCreatePortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(FunctionCreatePortalController.class);

    @Resource
    private FunctionAIBrainService functionAIBrainService;

    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;

    @Resource
    private FunctionPortalCreateService functionPortalSaveService;

    @Resource
    private FunctionEnglishNameGenerateComponent functionEnglishNameGenerateComponent;

    /**
     * 查询技能所有分类
     *
     * @param search   可选，模糊匹配技能名称或描述
     * @param name     可选，兼容旧参
     * @param keywords 可选，兼容旧参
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
     */
    @PostMapping("/page/homepage/category")
    public SysResult<?> getFunctionPageInfoByCategory(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getFunctionPageInfoByCategory() param:[{}]", param);
        Boolean isFarm = param.getIsFarm();
        if (null == isFarm) {
            param.setIsFarm(true);
        }
        JSONObject functionSquarePageInfo = functionAIBrainService.getFunctionPageInfoByHomepageCategory(param);
        return SysResult.success(functionSquarePageInfo);
    }

    /**
     * 查询当前用户已开通的技能列表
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
     * 首页可 @ 的技能列表（权限树）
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
        List<JSONObject> tree = functionAIBrainService.getHomeFunctionOptionsTree(param, loginUserBoId, FunctionVersionTypeEnum.STANDARD.getCode());
        return SysResult.success(tree);
    }

    /**
     * AI 大脑首页可 @ 接口集列表（树形结构）
     */
    @PostMapping("/home/dataset/options-tree")
    public SysResult<?> getHomeDatasetOptionsTree(@RequestBody FunctionAIBrainParam param) {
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
        List<JSONObject> groups = architecturePrivilegesService.treeUserDataset(loginUserBoId, groupId, false, null,
            null, param.getDatasetFetchMode());
        return SysResult.success(groups);
    }

    /**
     * 按功能 id 查询详情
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
        logger.info("getFunctionDetail() loginUserBoId:[{}],functionId:[{}]", loginUserBoId, functionId);
        AIBrainPortalFunctionDetailVo detail = functionAIBrainService.getFunctionDetail(functionId);
        return SysResult.success(detail);
    }

    // ==================== 新增接口 ====================

    /**
     * 查询当前用户是否具备注册系统级、个人级技能的新增权限。
     * <p>功能点 id 分别取自 Apollo {@code ai.brain.architecture.privileges.config} →
     * {@code skillConfig.registerFunctionFunctionId}、{@code skillConfig.registerPersonSkillFunctionId}。</p>
     */
    @PostMapping("/register-permissions")
    public SysResult<?> queryRegisterSkillPermissions(HttpServletRequest request, @RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId(request);
        if (null == loginUserBoId) {
            logger.warn("queryRegisterSkillPermissions() 用户未登录");
            return SysResult.fail("用户未登录");
        }
        logger.info("queryRegisterSkillPermissions() boId={}, param:{}", loginUserBoId, param);
        return SysResult.success(architecturePrivilegesService.queryRegisterSkillPermissions(getCookie(request), param));
    }

    /**
     * 根据技能名称与描述生成 englishName 建议值（snake_case）；保存时仍须通过归属内唯一校验。
     */
    @PostMapping("/suggest-english-name")
    public SysResult<?> suggestEnglishName(@RequestBody JSONObject param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (param == null || StringUtils.isBlank(param.getString("name"))) {
            return SysResult.fail("技能名称不能为空");
        }
        String name = StringUtils.trim(param.getString("name"));
        Optional<String> nameErr = FunctionEnglishNameUtils.validateSkillName(name);
        if (nameErr.isPresent()) {
            return SysResult.fail(nameErr.get());
        }
        String description = StringUtils.trimToEmpty(param.getString("description"));
        logger.info("suggestEnglishName() boId={}, name={}", loginUserBoId, name);
        Optional<String> englishName = functionEnglishNameGenerateComponent.suggest(name, description);
        if (englishName.isEmpty()) {
            return SysResult.fail("生成失败，请手动填写英文名称");
        }
        JSONObject data = new JSONObject();
        data.put("englishName", englishName.get());
        return SysResult.success(data);
    }

    /**
     * 按系统 code 查询技能明细（门户创建/编辑页，字段与保存接口对齐；不返回 processDesc 正文，
     * 仅返回 {@code processDescEmpty} 与 {@code processSummary}）。
     */
    @GetMapping("/detail/{code}")
    public SysResult<?> getSkillDetailByCode(@PathVariable String code) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (StringUtils.isBlank(code)) {
            return SysResult.fail("code不能为空");
        }
        logger.info("getSkillDetailByCode() boId={}, code={}", loginUserBoId, code);
        SkillSaveRequest detail = functionPortalSaveService.getDetailByCode(StringUtils.trim(code));
        if (detail == null) {
            return SysResult.fail("技能不存在");
        }
        detail.setCreateSkillSkillId(functionPortalSaveService.resolveCreateSkillSkillId(detail.getDatasetFetchMode()));
        return SysResult.success(detail);
    }

    /**
     * 保存或更新技能：code 为空新建，非空编辑；新建时 state=3、createState=0；编辑已发布技能不修改 state。
     */
    @PostMapping("/saveAndUpdate")
    public SysResult<?> saveOrUpdate(@RequestBody SkillSaveRequest request, HttpServletRequest httpServletRequest) {
        Long loginUserBoId = getLoginUserBoId(httpServletRequest);
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        logger.info("saveOrUpdate() boId={}, request={}", loginUserBoId, request);
        if (request == null || StringUtils.isBlank(request.getName())) {
            return SysResult.fail("技能名称不能为空");
        }
        Optional<String> nameErr = FunctionEnglishNameUtils.validateSkillName(request.getName());
        if (nameErr.isPresent()) {
            return SysResult.fail(nameErr.get());
        }
        if (StringUtils.isBlank(request.getDescription())) {
            return SysResult.fail("技能描述不能为空");
        }
        if (StringUtils.isBlank(request.getInstruction())) {
            return SysResult.fail("技能说明不能为空");
        }
        return functionPortalSaveService.saveOrUpdate(
            request, loginUserBoId, getCookie(httpServletRequest));
    }

    /**
     * 发布技能：createState=2 校验通过后写入沙箱 tar，state→1、createState→5。
     */
    @PostMapping("/publish")
    public SysResult<?> publishSkill(@RequestBody JSONObject param, HttpServletRequest request) {
        Long loginUserBoId = getLoginUserBoId(request);
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        String code = param == null ? null : StringUtils.trimToNull(param.getString("code"));
        return functionPortalSaveService.publishSkill(code, loginUserBoId, param);
    }

    /**
     * 删除技能：系统级物理删，个人级逻辑删（state=-1）。
     */
    @PostMapping("/delete")
    public SysResult<?> deleteSkill(@RequestBody JSONObject param, HttpServletRequest request) {
        Long loginUserBoId = getLoginUserBoId(request);
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        String code = param == null ? null : StringUtils.trimToNull(param.getString("code"));
        if (code == null) {
            return SysResult.fail("code不能为空");
        }
        logger.info("deleteSkill() boId={}, code={}", loginUserBoId, code);
        return functionPortalSaveService.deleteSkill(code, loginUserBoId);
    }
}

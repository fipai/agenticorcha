package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.PublicAccountParam;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.service.*;
import com.nxin.chatbot.digital.service.impl.DigitalHumanServiceImpl;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.common.utils.LanguageUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

import java.text.ParseException;
import java.util.List;
import java.util.Locale;

/**
 * 前台: 数字人接口
 *
 * @author slj
 * @date 2023/08/08 16:32
 **/
@RestController
@RequestMapping("/api/portal/v1/digital/")
public class DigitalHumanPortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanPortalController.class);

    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;

    @Resource
    private DigitalFunctionService digitalFunctionService;

    @Resource
    private FunctionDetailService functionDetailService;
    @Resource
    private MetabaseSkillService metabaseSkillService;
    @Resource
    private DigitalHumanChannelService digitalHumanChannelService;

    /**
     * 1、前台: 列表查询接口
     *
     * @param request      request
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @PostMapping("human/list")
    public SysResult<?> getPortalDigitalHumanList(HttpServletRequest request, @RequestBody DigitalHuman digitalHuman) {
        Long boId = getLoginUserBoId(request);
        if (null == boId) {
            return SysResult.fail("用户信息为空！");
        }
        digitalHuman.getParams().put("userId", boId);
        logger.info("查询数字人列表， params:[{}]", digitalHuman);
        return digitalHumanService.getPortalDigitalHumanList(digitalHuman);
    }

    /**
     * 2、前台: 新增接口
     *
     * @param digitalHuman 数字人参数
     * @return 数字人
     */
    @PostMapping("human/add")
    public SysResult<?> addPortalDigitalHuman(@RequestBody @Valid DigitalHuman digitalHuman) {
        UserVo userVo = getCasLoginUser();
        digitalHuman.getParams().put("userId", userVo.getBoId());
        digitalHuman.getParams().put("userName", userVo.getShowName());
        try {
            return digitalHumanService.addPortalDigitalHuman(digitalHuman);
        } catch (RuntimeException e) {
            logger.error("新增数字人异常：{}", e.getMessage());
            return SysResult.fail("新增数字人异常");
        }
    }

    /**
     * 3、前台: 编辑接口
     *
     * @param digitalHuman 数字人参数
     * @return 数字人
     */
    @PostMapping("human/update")
    public SysResult<?> updatePortalDigitalHuman(@RequestBody DigitalHuman digitalHuman) {
        UserVo userVo = getCasLoginUser();
        digitalHuman.getParams().put("userId", userVo.getBoId());
        digitalHuman.getParams().put("userName", userVo.getShowName());
        try {
            return digitalHumanService.updatePortalDigitalHuman(digitalHuman);
        } catch (RuntimeException e) {
            logger.error("编辑数字人异常：{}", e.getMessage());
            return SysResult.fail("编辑数字人异常");
        }
    }

    /**
     * 4、前台: 删除接口
     *
     * @param request request
     * @param ids     数字人id 列表
     * @return 数字人
     */
    @PostMapping("human/delete")
    public SysResult<?> deletePortalDigitalHuman(HttpServletRequest request, @RequestBody List<Long> ids) {
        UserVo userVo = getCasLoginUser();
        Long boId = getLoginUserBoId(request);
        String userName = userVo.getShowName();

        try {
            return digitalHumanService.deletePortalDigitalHuman(ids, boId, userName);
        } catch (RuntimeException e) {
            logger.error("删除数字人异常：{}", e.getMessage());
            return SysResult.fail("删除数字人异常");
        }
    }

    /**
     * 5、前台：详情询接口
     *
     * @param request request
     * @param id      数字人id
     * @return 详情
     */
    @GetMapping("human/{id}/info")
    public SysResult<?> getPortalDigitalHuman(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询数字人 id={}", boId, id);
        DigitalHuman human = digitalHumanService.getPortalHumanCache(id);
        if (null == human) {
            return SysResult.fail("不存在此数字人");
        }
        return SysResult.success(human);
    }

    /**
     * 前台：数字人绑定通道列表（供选路展示，不含 host/appKey）
     */
    @GetMapping("human/{id}/channel/list")
    public SysResult<?> getPortalHumanChannelList(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询数字人通道列表 id={}", boId, id);
        return SysResult.success(digitalHumanChannelService.listPortalByHumanId(id));
    }

    /**
     * 6、前台：通过code获取数字人详情询接口（支持多语言）
     *
     * @param request request
     * @param code    数字人code
     * @param lang    语言代码（可选，默认从 Accept-Language 头获取）
     * @return 详情
     */
    @GetMapping("human/code/{code}/info")
    public SysResult<?> getPortalDigitalHumanByCode(
            HttpServletRequest request, 
            @PathVariable String code,
            @RequestParam(required = false) String lang) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询数字人 code={}, lang={}", boId, code, lang);
        
        // 获取语言代码
        String languageCode;
        if (StringUtils.isNotBlank(lang)) {
            languageCode = LanguageUtils.normalizeLanguageCode(lang);
        } else {
            languageCode = LanguageUtils.getLanguageCode(request);
        }
        
        DigitalHuman human = ((DigitalHumanServiceImpl) digitalHumanService).getPortalDigitalHumanByCode(code, languageCode);
        if (null == human) {
            return SysResult.fail("不存在此数字人");
        }
        
        return SysResult.success(human);
    }

    /**
     * 7、前台：简单详情询接口通过公众号
     *
     * @param request request
     * @param id      数字人id
     * @return 详情
     */
    @GetMapping("human/account/{id}/info")
    public SysResult<?> getDigitalHumanByAccountId(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询数字人; 公众号id={}", boId, id);
        DigitalHuman human = digitalHumanService.getPortalDigitalHumanByAccountId(id);
        if (null == human) {
            return SysResult.fail("不存在此数字人");
        }
        return SysResult.success(human);
    }


    /**
     * 8,数据中台：删除所有数字人绑定的metabase信息
     *
     * @return 成功
     */
    @GetMapping("human/skills/delAllCache")
    public SysResult<?> deleteAllSillsCache() throws ParseException {
        metabaseSkillService.deleteMetabaseSkillsApiAllCache();
        return SysResult.success();
    }


    /**
     * 9,数据中台：删除所有数字人绑定的知识库信息
     *
     * @return 成功
     */
    @GetMapping("human/knowledge/delAllCache")
    public SysResult<?> deleteAllKnowledgeCache() {
        digitalHumanKnowledgeService.deleteKnowledgeAllCache();
        return SysResult.success();
    }


    /**
     * 10、前台: 分类列表
     *
     * @param request request
     */
    @GetMapping("businessType/allList")
    public SysResult<?> getPortalDigitalHumanAllBusinessType(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        return digitalHumanService.getPortalDigitalHumanAllBusinessType(boId);
    }

    /**
     * 11、数字人所有code
     *
     * @return 数字人所有code
     */
    @GetMapping("human/allCodeList")
    public SysResult<?> getPortalDigitalHumanAllCodeList() {
        return digitalHumanService.getPortalDigitalHumanAllCodeList();
    }

    /**
     * 12、通过传入的公众号id 匹配数字人 并校验企联网权限
     *
     * @param publicAccountParam  publicAccountParam
     * @return SysResult
     */
    @PostMapping("human/auth/account/list")
    public SysResult<?> getAuthorizedAccountList(@RequestBody @Valid PublicAccountParam publicAccountParam) {
        logger.info("校验数字人绑定的公众号的权限， params:[{}]", publicAccountParam);
        Long boId = publicAccountParam.getBoId();
        if (null == boId) {
            return SysResult.fail("boId不能为空！");
        }
        Long enterpriseId = publicAccountParam.getEnterpriseId();
        if (null == enterpriseId) {
            return SysResult.fail("企业id不能为空!");
        }
        return digitalHumanService.getAuthorizedAccountList(publicAccountParam);
    }


    /**
     * 13、数字人绑定的functionList
     *
     * @return SysResult
     */
    @GetMapping("human/{humanId}/functionList")
    public SysResult<?> getPortalDigitalHumanFunctionList(@PathVariable("humanId") Long humanId) {
        return SysResult.success(digitalFunctionService.getFunctionCacheListByHumanId(humanId));
    }

    /**
     * 14、查找 轮次功能状态
     *
     * @param code    数字人code
     * @param roundId 轮次id
     * @return 轮次状态
     */
    @GetMapping("human/{code}/round/state")
    public SysResult<?> getHumanRoundFunctionState(@PathVariable("code") String code, String roundId) {
        return digitalHumanService.getHumanRoundFunctionState(code, roundId);
    }

    /**
     * 15 功能分类选项
     * @return 分类选项列表
     */
    @RequestMapping("human/function/category/options")
    public SysResult<?> getFunctionCategoryOptions(){
        return SysResult.success(FunctionCategoryEnum.getList());
    }

    /**
     * 16、前台: 附属数字人列表
     *
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @PostMapping("human/affiliate/list")
    public SysResult<?> getPortalDigitalHumanAffiliateList(@RequestBody DigitalHuman digitalHuman) {
//        Long boId = getLoginUserBoId(request);
//        if (null == boId) {
//            return SysResult.fail("用户信息为空！");
//        }
//        digitalHuman.getParams().put("userId", boId);
        logger.info("查询数字人列表， params:[{}]", digitalHuman);
        return digitalHumanService.getPortalDigitalHumanAffiliateList(digitalHuman);
    }

    /**
     * 16、前台: 附属数字人列表(带主数字人)
     *
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @PostMapping("human/affiliate/list/v2")
    public SysResult<?> getPortalDigitalHumanAffiliateListV2(@RequestBody DigitalHuman digitalHuman) {
//        Long boId = getLoginUserBoId(request);
//        if (null == boId) {
//            return SysResult.fail("用户信息为空！");
//        }
//        digitalHuman.getParams().put("userId", boId);
        logger.info("查询数字人列表， params:[{}]", digitalHuman);
        return digitalHumanService.getPortalDigitalHumanAffiliateListV2(digitalHuman);
    }

    /**
     * 17 管理：通过分类分页查询绑定的功能
     * @param request request
     * @return 绑定的功能
     */
    @PostMapping("human/function/pageList/byCategory")
    public SysResult<?> getFunctionPageListByCategory(HttpServletRequest request, @RequestBody FunctionDetailParam functionDetailParam) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 function  category list, functionDetailParam:{}", boId, functionDetailParam);
        return functionDetailService.getPortalFunctionDetailPageListByCategory(functionDetailParam);
    }


    /**
     * 18 前台: 主数字人附属分类列表
     *
     * @param request request
     */
    @GetMapping("affiliate/businessType")
    public SysResult<?> getPortalAffiliateDigitalHumanBusinessType(HttpServletRequest request, @RequestParam("humanCode")String humanCode) {
        Long boId = getLoginUserBoId(request);
        return digitalHumanService.getPortalAffiliateDigitalHumanBusinessType(boId, humanCode);
    }

    /**
     * 19 前台: 主数字人头像名字列表
     *
     * @param request request
     */
    @GetMapping("figure")
    public SysResult<?> getPortalDigitalHumanFigureMap(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        return digitalHumanService.getPortalDigitalHumanFigureMap(boId);
    }

    /**
     * 20、前台: 按系统获取数字人列表
     *
     * @param request      request
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    @PostMapping("human/system/list")
    public SysResult<?> getPortalDigitalHumanListBySystemId(HttpServletRequest request, @RequestBody DigitalHuman digitalHuman) {
        Long boId = getLoginUserBoId(request);
        if (null == boId) {
            return SysResult.fail("用户信息为空！");
        }
        digitalHuman.getParams().put("userId", boId);
        logger.info("查询数字人列表， params:[{}]", digitalHuman);
        return digitalHumanService.getPortalDigitalHumanListBySystemId(digitalHuman);
    }

    @RequestMapping("language")
    public SysResult<?> getLanguage(HttpServletRequest request){
        // 1. 获取原生 Accept-Language 头
        String acceptLanguage = request.getHeader("Accept-Language");
        logger.info("Accept-Language: {}", acceptLanguage);
        // 2. Spring 封装的 Locale 获取（自动解析 Accept-Language）
        Locale locale = request.getLocale();
        logger.info("Language: {}", locale.getLanguage());
        logger.info("Country: {}", locale.getCountry());
        logger.info("Locale: {}", locale);
        return SysResult.success(locale);
    }

    /**
     * 附属数字人列表（仅保留当前用户在「数字人挂载」架构树 privilege 下，与 {@code human_external_binding} 中
     * UniSphere {@code external_id} 能对上的附属人；结构与门户 {@code human/affiliate/list} 的 countTotal+list 一致，list 项多 {@code externalId}）。
     *
     * @param param 须含 {@code humanCode}、{@code groupId}；可选 {@code businessType}、{@code listShow}；**不分页**
     */
    @PostMapping("/human/affiliate/list/by-architecture-permission")
    public SysResult<?> getPortalAffiliateHumanListByArchitecturePermission(@RequestBody FunctionAIBrainParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        if (param == null) {
            return SysResult.fail("请求体不能为空");
        }
        if (org.apache.commons.lang3.StringUtils.isBlank(param.getCode())) {
            return SysResult.fail("主数字人code不能为空");
        }
        if (param.getGroupId() == null) {
            return SysResult.fail("集团id不能为空");
        }
        logger.info("getPortalAffiliateHumanListByArchitecturePermission() loginUserBoId:[{}], param:[{}]",
                loginUserBoId, param);
        return digitalHumanService.getPortalDigitalHumanAffiliateListByArchitecturePermission(param, loginUserBoId,
                param.getGroupId());
    }
}

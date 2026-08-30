package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalKnowledge;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.param.ZskKnowledgeImportParam;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 数字人知识库管理
 *
 * @author wenyongyuan
 * @date 2023/11/02 17:11:53
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/knowledge/")
public class KnowledgeManageController extends BaseController {
    private static Logger logger = LoggerFactory.getLogger(KnowledgeManageController.class);

    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;


    /**
     * 1、管理：knowledge-api 缓存清理
     *
     * @param request request
     * @param humanId 数字人id
     * @return 删除缓存
     */
    @DeleteMapping("human/{humanId}")
    public SysResult<?> deleteHumanKnowledgeCache(HttpServletRequest request, @PathVariable("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        digitalHumanKnowledgeService.deleteKnowledgeApiCache(humanId);
        return SysResult.success(boId);
    }


    /**
     * 管理：获取数字人的绑定的知识库详情
     *
     * @param request
     * @param humanId
     * @return
     */
    @GetMapping("human/info")
    public SysResult<?> getHumanKnowledgeInfo(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询human metabaseInfo, humanId:{}", boId, humanId);
        return digitalHumanKnowledgeService.getKnowledgeBaseInfo(humanId);
    }

    /**
     * 管理：删除数字人知识库缓存
     *
     * @param request
     * @param humanId
     * @return
     */
    @DeleteMapping("human/cache/del")
    public SysResult<?> delHumanKnowledgeCache(HttpServletRequest request, @RequestParam("humanId") Long humanId) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 删除human knowledge cache, humanId:{}", boId, humanId);
        if (null == humanId) {
            return SysResult.fail("数字人id为空！");
        }
        digitalHumanKnowledgeService.deleteKnowledgeApiCache(humanId);
        return SysResult.success("删除缓存成功！");
    }

    /**
     * 给数字人添加知识库
     *
     * @param request
     * @param digitalKnowledge
     * @return
     */
    @PostMapping("human/{humanId}/add")
    public SysResult<?> addHumanMetabase(HttpServletRequest request, @PathVariable("humanId") long humanId,
                                         @RequestBody DigitalKnowledge digitalKnowledge) {
        Long boId = getLoginUserBoId(request);
        digitalKnowledge.setHumanId(humanId);
        digitalKnowledge.setCreateBy(boId);
        digitalKnowledge.setUpdateBy(boId);
        logger.info("用户 {} 添加 digitalKnowledge, digitalKnowledge:{}", boId, digitalKnowledge);
        return digitalHumanKnowledgeService.addHumanKnowledge(digitalKnowledge);
    }

    /**
     * 删除数字人知识库
     *
     * @param request
     * @param humanId
     * @param knowledgeBase
     * @return
     */
    @DeleteMapping("human/{humanId}/del")
    public SysResult<?> deleteHumanKnowledge(HttpServletRequest request, @PathVariable("humanId") long humanId,
                                             @RequestBody KnowledgeBase knowledgeBase) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 删除human  knowledge  category list, knowledgeBase:{}", boId, knowledgeBase);
        return digitalHumanKnowledgeService.deleteHumanKnowledge(knowledgeBase, humanId);

    }

    /**
     * 管理：分页查询所有知识库(基本内容)
     *
     * @param request
     * @return
     */
    @PostMapping("base/pageList")
    public SysResult<?> getPageList(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询knowledge  list , knowledgeBase:{}", boId, knowledgeBase);
        return digitalHumanKnowledgeService.getKnowledgePageList(knowledgeBase);
    }


    // =======================================  数字人知识库结束  =========================================================


    /**
     * 管理：新增知识库
     *
     * @param request
     * @param knowledgeBase
     * @return
     */
    @PostMapping("base/add")
    public SysResult<?> addKnowledgeBase(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        Integer baseType = knowledgeBase.getBaseType();
        if (null == baseType){
            return SysResult.fail("baseType 不能为空！");
        }
        UserVo casLoginUser = getCasLoginUser();
        Long boId = Long.valueOf(casLoginUser.getBoId());
        String userName = getName();
        knowledgeBase.setCreateBy(Long.valueOf(casLoginUser.getBoId()));
        knowledgeBase.setUpdateBy(Long.valueOf(casLoginUser.getBoId()));
        knowledgeBase.setCreateName(userName);
        knowledgeBase.setUpdateName(userName);
        logger.info("用户 {} add  knowledge, knowledgeBase:{}", boId, knowledgeBase);
        return digitalHumanKnowledgeService.addKnowledgeBase(knowledgeBase);
    }

    /**
     * 管理：更新知识库
     *
     * @param request
     * @param knowledgeBase
     * @return
     */
    @PutMapping("base/edit")
    public SysResult<?> updateKnowledgeBase(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        Long boId = getLoginUserBoId(request);
        knowledgeBase.setUpdateBy(boId);
        knowledgeBase.setUpdateName(getName());
        logger.info("用户 {} edit  knowledge, knowledgeBase:{}", boId, knowledgeBase);
        return digitalHumanKnowledgeService.updateKnowledgeBase(knowledgeBase);
    }

    /**
     * 管理：删除知识库
     *
     * @param request
     * @param knowledgeBase
     * @return
     */
    @DeleteMapping("base/del")
    public SysResult<?> deleteKnowledgeBase(HttpServletRequest request, @RequestBody KnowledgeBase knowledgeBase) {
        Long boId = getLoginUserBoId(request);
        knowledgeBase.setUpdateBy(boId);
        knowledgeBase.setUpdateName(getName());
        logger.info("用户 {} edit  knowledge, knowledgeBase:{}", boId, knowledgeBase);
        return digitalHumanKnowledgeService.deleteKnowledgeBase(boId, knowledgeBase);
    }

    /**
     * 管理：上传知识
     *
     * @param request
     * @return
     */
    @RequestMapping("base/import")
    public SysResult<?> importKnowledge(HttpServletRequest request, String collectionName, MultipartFile file) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} importKnowledge, collectionName:{}", boId, collectionName);
        return digitalHumanKnowledgeService.importKnowledge(collectionName, file);
    }

    /**
     * 管理：查询 ZSK 候选知识库（CAS Cookie 代理，已废弃，保留 fallback）
     *
     * @deprecated 请改由管理端前端直连 ZSK 列表接口
     */
    @Deprecated
    @GetMapping("zsk/candidates")
    public SysResult<?> listZskCandidates(HttpServletRequest request,
                                          @RequestParam(value = "include_shared", required = false) Boolean includeShared) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 ZSK candidates, includeShared:{}", boId, includeShared);
        String cookie = getCookie(request);
        return digitalHumanKnowledgeService.listZskCandidates(cookie, includeShared);
    }

    /**
     * 管理：查询本地已登记 ZSK 知识库 id（供前端合并 alreadyImported）
     */
    @GetMapping("zsk/imported-ids")
    public SysResult<?> listZskImportedIds(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 ZSK imported ids", boId);
        return digitalHumanKnowledgeService.listZskImportedIds();
    }

    /**
     * 管理：批量导入 ZSK 知识库
     */
    @PostMapping("zsk/import")
    public SysResult<?> importZskKnowledge(HttpServletRequest request, @RequestBody ZskKnowledgeImportParam param) {
        UserVo casLoginUser = getCasLoginUser();
        Long boId = Long.valueOf(casLoginUser.getBoId());
        String userName = getName();
        logger.info("用户 {} 导入 ZSK knowledge, size:{}", boId, param == null || param.getItems() == null ? 0 : param.getItems().size());
        return digitalHumanKnowledgeService.importZskKnowledgeBases(param, boId, userName);
    }


}

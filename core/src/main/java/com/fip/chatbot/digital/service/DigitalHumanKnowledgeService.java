package com.nxin.chatbot.digital.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalKnowledge;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.domain.KnowledgeBaseDTO;
import com.nxin.chatbot.digital.param.ZskKnowledgeImportParam;
import com.nxin.common.entity.SysResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 管理：数字人 knowledge
 */
public interface DigitalHumanKnowledgeService {

    KnowledgeBaseDTO getKnowledgeCacheInfoByHumanId(Long humanId);

    /**
     * 新的版本 {type, id, name}
     * @param humanId
     * @return
     */
    List<JSONObject> getKnowledgeCacheInfoByHumanIdV3(Long humanId);
    /**
     * 查询human的知识库信息
     * @param humanId
     * @return
     */
    KnowledgeBaseDTO getKnowledgeInfoByHumanId(Long humanId);


    void deleteKnowledgeApiCache(Long humanId);

    /**
     * 删除所有数字人绑定的knowledge
     */
    void deleteKnowledgeAllCache();

    /**
     * 管理：分页查询所有知识库
     *
     * @return 列表
     */
    SysResult<?> getKnowledgePageList(KnowledgeBase knowledgeBase);

    /**
     * 管理：查询数字人已经选择的知识库
     * @param humanId
     * @return
     */
    SysResult<?> getKnowledgeBaseInfo(long humanId);


    /**
     * 管理：给数字人添加知识库
     * @param digitalKnowledge
     * @return
     */
    SysResult<?> addHumanKnowledge(DigitalKnowledge digitalKnowledge);


    /**
     * 管理：删除数字人绑定的知识库
     * @param knowledgeBase
     * @param humanId
     * @return
     */
    SysResult<?> deleteHumanKnowledge(KnowledgeBase knowledgeBase, long humanId);


    /**
     * 新增知识库
     * @param knowledgeBase
     * @return
     */
    SysResult<?> addKnowledgeBase(KnowledgeBase knowledgeBase);

    /**
     * 编辑知识库
     * @param knowledgeBase
     * @return
     */
    SysResult<?> updateKnowledgeBase(KnowledgeBase knowledgeBase);

    /**
     * 删除知识库
     * @param knowledgeBase
     * @return
     */
    SysResult<?> deleteKnowledgeBase(Long boId, KnowledgeBase knowledgeBase);


    /**
     * 上传知识
     *
     * @param collectionName
     * @param file
     * @return
     */
    SysResult<?> importKnowledge(String collectionName, MultipartFile file);

    /**
     * 代理拉取 ZSK 候选知识库（CAS Cookie 转发）。
     *
     * @deprecated 管理端列表改由前端直连 ZSK；保留作 fallback。
     */
    @Deprecated
    SysResult<?> listZskCandidates(String cookie, Boolean includeShared);

    /**
     * 查询本地已登记的 ZSK business_id 列表（供前端合并 alreadyImported）。
     */
    SysResult<?> listZskImportedIds();

    /**
     * 批量导入 ZSK 知识库到本地池。
     */
    SysResult<?> importZskKnowledgeBases(ZskKnowledgeImportParam param, Long createBy, String createName);

    JSONObject mergeBoundZskIntoMsgInput(Long humanId, JSONObject msgInput);

    /**
     * 合并绑定库后按有效企业裁剪 knowledge_base_ids。
     */
    JSONObject mergeBoundZskIntoMsgInput(DigitalHuman digitalHuman, Long sessionEnterpriseId, JSONObject msgInput);

    /**
     * 将数字人绑定的 ZSK 库 id 合并进 msgInput JSON 字符串。
     */
    String mergeBoundZskIntoMsgInputString(Long humanId, String msgInput);

    /**
     * 合并绑定库后按有效企业裁剪，返回 JSON 字符串。
     */
    String mergeBoundZskIntoMsgInputString(DigitalHuman digitalHuman, Long sessionEnterpriseId, String msgInput);

    /**
     * V3 知识库列表按有效企业裁剪（含 enterpriseId 字段）。
     */
    List<JSONObject> getKnowledgeCacheInfoByHumanIdV3(DigitalHuman digitalHuman, Long sessionEnterpriseId);

}
